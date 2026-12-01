package com.creepycode.chat.service;

import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import com.creepycode.auth.entity.User;
import com.creepycode.auth.repository.UserRepository;
import com.creepycode.chat.dto.ChatAttachment;
import com.creepycode.chat.dto.ChatFileDownload;
import com.creepycode.chat.dto.ChatMessageRow;
import com.creepycode.chat.dto.ChatScreen;
import com.creepycode.chat.dto.PlannerChatScreen;
import com.creepycode.chat.entity.ChatFile;
import com.creepycode.chat.entity.Message;
import com.creepycode.chat.repository.ChatFileRepository;
import com.creepycode.chat.repository.MessageRepository;
import com.creepycode.common.storage.FileStorageService;
import com.creepycode.common.storage.StoredFile;
import com.creepycode.common.storage.StoredFileType;
import com.creepycode.plan.entity.Plan;
import com.creepycode.plan.repository.PlanRepository;

/**
 * チャット（P-14 顧客・P-17 プランナー）のメッセージと添付ファイルの一覧・送信・ダウンロード。権限の確認もここで行う。
 *
 * 権限の決まり：
 * - 顧客は、自分の一番新しいプランのチャットだけ。プランを指定する引数は持たない（他人のプランを指定できないため）。
 * - プランナーは、担当プラン（PLANS.PLANNER_ID が自分）だけ。担当外・存在しないプランは同じ例外（404）にする。
 * - 担当未定のプランへの送信は拒む（一覧は見られる）。
 * - 添付のダウンロードも、同じ権限の確認を行う。プランに属さない・担当外・存在しない添付は 404。
 *
 * 送信の順番：メッセージを保存 → 添付ファイルを保存先に書く → FILES に書く。
 * 途中で失敗して取り消されたら（@Transactional の巻き戻し）、書いたファイルも消す。
 */
@Service
public class ChatService {

    /** メッセージ本文の上限（文字数）。 */
    public static final int MAX_CONTENT_LENGTH = 2000;

    /** 添付のファイル名の上限（FILES.FILE_NAME の長さ）。 */
    private static final int MAX_FILE_NAME_LENGTH = 255;

    private static final String UNKNOWN_SENDER_NAME = "（不明）";
    private static final String EMPTY_CONTENT_MESSAGE = "メッセージを入力してください";

    private final PlanRepository planRepository;
    private final MessageRepository messageRepository;
    private final UserRepository userRepository;
    private final ChatFileRepository chatFileRepository;
    private final FileStorageService fileStorageService;

    public ChatService(PlanRepository planRepository, MessageRepository messageRepository,
            UserRepository userRepository, ChatFileRepository chatFileRepository,
            FileStorageService fileStorageService) {
        this.planRepository = planRepository;
        this.messageRepository = messageRepository;
        this.userRepository = userRepository;
        this.chatFileRepository = chatFileRepository;
        this.fileStorageService = fileStorageService;
    }

    /**
     * 顧客が、自分の一番新しいプランのメッセージを古い順に見る。プランが無いときは ChatPlanNotFoundException。
     */
    @Transactional(readOnly = true)
    public List<ChatMessageRow> findMessagesForCustomer(Long userId) {
        Plan plan = findCustomerPlan(userId);
        return toRows(plan.getPlanId(), userId);
    }

    /**
     * 顧客のチャット画面の中身を作る（担当プランナーが決まっているか・メッセージ一覧）。
     * プランが無いときは ChatPlanNotFoundException（画面では説明に変える）。担当未定でも一覧は返す。
     */
    @Transactional(readOnly = true)
    public ChatScreen findScreenForCustomer(Long userId) {
        Plan plan = findCustomerPlan(userId);
        return new ChatScreen(plan.getPlannerId() != null, toRows(plan.getPlanId(), userId));
    }

    /**
     * 顧客が、自分の一番新しいプランにメッセージを送る。担当プランナーが未定なら ChatPlannerNotAssignedException。
     * 添付は null（なし）か1件。本文が空でも添付があれば送れる。
     */
    @Transactional
    public void sendByCustomer(Long userId, String content, ChatAttachment attachment) {
        Plan plan = findCustomerPlan(userId);
        if (plan.getPlannerId() == null) {
            throw new ChatPlannerNotAssignedException();
        }
        save(plan, userId, content, attachment);
    }

    /**
     * 担当プランナーが、担当プランのメッセージを古い順に見る。担当外・存在しないプランは ChatPlanNotFoundException。
     */
    @Transactional(readOnly = true)
    public List<ChatMessageRow> findMessagesForPlanner(Long plannerId, Long planId) {
        Plan plan = findAssignedPlan(plannerId, planId);
        return toRows(plan.getPlanId(), plannerId);
    }

    /**
     * 担当プランナーのチャット画面の中身を作る（お客様の名前・メッセージ一覧）。
     * 担当外・存在しないプランは ChatPlanNotFoundException。
     */
    @Transactional(readOnly = true)
    public PlannerChatScreen findScreenForPlanner(Long plannerId, Long planId) {
        Plan plan = findAssignedPlan(plannerId, planId);
        return new PlannerChatScreen(senderName(plan.getUserId()), toRows(plan.getPlanId(), plannerId));
    }

    /**
     * 担当プランナーが、担当プランにメッセージを送る。担当外・存在しないプランは ChatPlanNotFoundException。
     * 添付は null（なし）か1件。本文が空でも添付があれば送れる。
     */
    @Transactional
    public void sendByPlanner(Long plannerId, Long planId, String content, ChatAttachment attachment) {
        Plan plan = findAssignedPlan(plannerId, planId);
        save(plan, plannerId, content, attachment);
    }

    /**
     * 顧客が、自分の一番新しいプランの添付ファイルを受け取る。
     * 別のプランの添付・存在しない添付は ChatFileNotFoundException（404）。
     */
    @Transactional(readOnly = true)
    public ChatFileDownload findFileForCustomer(Long userId, Long fileId) {
        Plan plan = findCustomerPlan(userId);
        return findDownload(plan.getPlanId(), fileId);
    }

    /**
     * 担当プランナーが、担当プランの添付ファイルを受け取る。
     * 担当外・存在しないプランは ChatPlanNotFoundException。プランに属さない添付は ChatFileNotFoundException（どちらも 404）。
     */
    @Transactional(readOnly = true)
    public ChatFileDownload findFileForPlanner(Long plannerId, Long planId, Long fileId) {
        Plan plan = findAssignedPlan(plannerId, planId);
        return findDownload(plan.getPlanId(), fileId);
    }

    private Plan findCustomerPlan(Long userId) {
        if (userId == null) {
            throw new ChatPlanNotFoundException();
        }
        return planRepository.findFirstByUserIdOrderByCreatedAtDesc(userId)
                .orElseThrow(ChatPlanNotFoundException::new);
    }

    private Plan findAssignedPlan(Long plannerId, Long planId) {
        if (plannerId == null || planId == null) {
            throw new ChatPlanNotFoundException();
        }
        return planRepository.findById(planId)
                .filter(plan -> plannerId.equals(plan.getPlannerId()))
                .orElseThrow(ChatPlanNotFoundException::new);
    }

    /**
     * メッセージを保存し、添付があれば保存先に書いてから FILES に書く。
     * 添付の誤り（種類・大きさ・空）は、書く前に ChatInputException にする。
     */
    private void save(Plan plan, Long senderId, String content, ChatAttachment attachment) {
        String text = checkContent(content, attachment != null);
        if (attachment != null) {
            checkAttachment(attachment);
        }
        Message message = messageRepository.save(new Message(plan.getPlanId(), senderId, text, LocalDateTime.now()));
        if (attachment != null) {
            saveAttachment(message, attachment);
        }
    }

    /**
     * 本文を確かめて、前後の空白を取った文字を返す。
     * 本文が空で添付があるときは空の文字を返す。本文も添付も無いとき・上限超えは ChatInputException。
     */
    private String checkContent(String content, boolean hasAttachment) {
        if (content == null || content.isBlank()) {
            if (hasAttachment) {
                return "";
            }
            throw new ChatInputException(EMPTY_CONTENT_MESSAGE);
        }
        String text = content.strip();
        if (text.codePointCount(0, text.length()) > MAX_CONTENT_LENGTH) {
            throw new ChatInputException("メッセージは" + MAX_CONTENT_LENGTH + "文字以内で入力してください");
        }
        return text;
    }

    /** 添付の名前と中身を確かめる。誤りは ChatInputException（画面に理由を出す）。 */
    private void checkAttachment(ChatAttachment attachment) {
        String fileName = attachment.fileName() == null ? "" : attachment.fileName();
        if (fileName.length() > MAX_FILE_NAME_LENGTH) {
            throw new ChatInputException("ファイル名が長すぎます");
        }
        try {
            fileStorageService.validate(fileName, attachment.data());
        } catch (IllegalArgumentException e) {
            throw new ChatInputException(e.getMessage());
        }
    }

    /** 添付を保存先に書き、その場所を FILES に書く。取り消されたら、書いたファイルも消す。 */
    private void saveAttachment(Message message, ChatAttachment attachment) {
        String fileName = attachment.fileName() == null ? "" : attachment.fileName();
        StoredFile stored = fileStorageService.store(fileName, attachment.data());
        deleteFileIfRolledBack(stored.relativePath());
        chatFileRepository.save(new ChatFile(message.getMessageId(), stored.relativePath(), fileName,
                stored.type().code(), stored.size(), LocalDateTime.now()));
    }

    /** 保存先のファイルを、この送信の取り消し（巻き戻し）のときに消すように登録する。 */
    private void deleteFileIfRolledBack(String relativePath) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status == STATUS_ROLLED_BACK) {
                    fileStorageService.delete(relativePath);
                }
            }
        });
    }

    /** 添付を1件探し、そのプランのものだけ返す。見つからない・別のプラン・保存先に無いときは ChatFileNotFoundException。 */
    private ChatFileDownload findDownload(Long planId, Long fileId) {
        if (fileId == null) {
            throw new ChatFileNotFoundException();
        }
        ChatFile file = chatFileRepository.findById(fileId).orElseThrow(ChatFileNotFoundException::new);
        messageRepository.findById(file.getMessageId())
                .filter(message -> planId.equals(message.getPlanId()))
                .orElseThrow(ChatFileNotFoundException::new);
        Path path = fileStorageService.find(file.getFileUrl()).orElseThrow(ChatFileNotFoundException::new);
        return new ChatFileDownload(file.getFileName(), StoredFileType.fromCode(file.getFileType()), path);
    }

    private List<ChatMessageRow> toRows(Long planId, Long viewerId) {
        List<Message> messages = messageRepository.findByPlanIdOrderBySentAtAscMessageIdAsc(planId);
        if (messages.isEmpty()) {
            return List.of();
        }
        // 1メッセージに添付は1件まで
        Map<Long, ChatFile> filesByMessageId = new HashMap<>();
        List<Long> messageIds = messages.stream().map(Message::getMessageId).toList();
        for (ChatFile file : chatFileRepository.findByMessageIdIn(messageIds)) {
            filesByMessageId.put(file.getMessageId(), file);
        }
        Map<Long, String> senderNames = new HashMap<>();
        return messages.stream()
                .map(message -> {
                    ChatFile file = filesByMessageId.get(message.getMessageId());
                    return new ChatMessageRow(
                            message.getMessageId(),
                            Objects.equals(viewerId, message.getSenderId()),
                            senderNames.computeIfAbsent(message.getSenderId(), this::senderName),
                            message.getContent(),
                            message.getSentAt(),
                            file == null ? null : file.getFileId(),
                            file == null ? null : file.getFileName(),
                            file != null && StoredFileType.fromCode(file.getFileType()).isImage());
                })
                .toList();
    }

    private String senderName(Long senderId) {
        return userRepository.findById(senderId)
                .filter(user -> user.getDeletedAt() == null)
                .map(User::getName)
                .orElse(UNKNOWN_SENDER_NAME);
    }
}
