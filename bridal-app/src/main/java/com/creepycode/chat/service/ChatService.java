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
import com.creepycode.chat.entity.MessageType;
import com.creepycode.chat.entity.PlannerChatRead;
import com.creepycode.chat.repository.ChatFileRepository;
import com.creepycode.chat.repository.MessageRepository;
import com.creepycode.chat.repository.PlannerChatReadRepository;
import com.creepycode.common.storage.FileStorageService;
import com.creepycode.common.storage.StoredFile;
import com.creepycode.common.storage.StoredFileType;
import com.creepycode.plan.entity.Plan;
import com.creepycode.plan.service.PlanAccessService;
import com.creepycode.plan.service.PlanDraft;
import com.creepycode.plan.service.PlanDraftFormatException;
import com.creepycode.plan.service.PlanDraftJson;
import com.creepycode.plan.service.PlanNotFoundException;

/**
 * チャット（P-14 顧客・P-17 プランナー）のメッセージと添付ファイルの一覧・送信・ダウンロード。権限の確認もここで行う。
 *
 * 権限の決まり：
 * - 顧客は、自分の一番新しいプランのチャットだけ。プランを指定する引数は持たない（他人のプランを指定できないため）。
 * - プランナーは、担当プラン（PLANS.PLANNER_ID が自分）だけ。担当外・存在しないプランは同じ例外（404）にする。
 * - 担当未定のプランへの送信は拒む（一覧は見られる）。
 * - 添付のダウンロードも、同じ権限の確認を行う。プランに属さない・担当外・存在しない添付は 404。
 * - 「現在のプランを送る」は、そのチャットのプランだけを使う（プランの番号は画面から受け取らない）。
 *   送るのは、送ったときの状態の名前と大枠の要点を文字にしたもの（種類は PLAN）。リンクは保存しない。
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
    private static final String UNKNOWN_STATUS_LABEL = "（不明）";
    private static final String EMPTY_CONTENT_MESSAGE = "メッセージを入力してください";
    private static final String NO_DRAFT_MESSAGE = "大枠はまだありません";

    /** プランの送信で、大枠の提案を切る文字数（この文字数までを送る）。 */
    private static final int MAX_PROPOSAL_LENGTH = 40;

    private final PlanAccessService planAccessService;
    private final MessageRepository messageRepository;
    private final UserRepository userRepository;
    private final ChatFileRepository chatFileRepository;
    private final FileStorageService fileStorageService;
    private final PlanDraftJson planDraftJson;
    private final PlannerChatReadRepository plannerChatReadRepository;

    public ChatService(PlanAccessService planAccessService, MessageRepository messageRepository,
            UserRepository userRepository, ChatFileRepository chatFileRepository,
            FileStorageService fileStorageService, PlanDraftJson planDraftJson,
            PlannerChatReadRepository plannerChatReadRepository) {
        this.planAccessService = planAccessService;
        this.messageRepository = messageRepository;
        this.userRepository = userRepository;
        this.chatFileRepository = chatFileRepository;
        this.fileStorageService = fileStorageService;
        this.planDraftJson = planDraftJson;
        this.plannerChatReadRepository = plannerChatReadRepository;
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
     * 顧客のチャット画面の中身を作る（担当プランナーが決まっているか・メッセージ一覧・合意できるか・合意済みか）。
     * プランが無いときは ChatPlanNotFoundException（画面では説明に変える）。担当未定でも一覧は返す。
     * 合意できるかの決まりは PlanAgreementService.isAgreeable と同じ（お客様確認中で、担当が決まっている）。
     */
    @Transactional(readOnly = true)
    public ChatScreen findScreenForCustomer(Long userId) {
        Plan plan = findCustomerPlan(userId);
        return new ChatScreen(plan.getPlannerId() != null, toRows(plan.getPlanId(), userId),
                PlanAgreementService.isAgreeable(plan), plan.isAgreed());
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
     * 顧客が、自分の一番新しいプランの要点を、種類 PLAN のメッセージとして送る。
     * 担当プランナーが未定なら ChatPlannerNotAssignedException（今の本文の送信と同じ）。
     */
    @Transactional
    public void sendPlanByCustomer(Long userId) {
        Plan plan = findCustomerPlan(userId);
        if (plan.getPlannerId() == null) {
            throw new ChatPlannerNotAssignedException();
        }
        savePlanSummary(plan, userId);
    }

    /**
     * 担当プランナーが、担当プランの要点を、種類 PLAN のメッセージとして送る。
     * 担当外・存在しないプランは ChatPlanNotFoundException。
     */
    @Transactional
    public void sendPlanByPlanner(Long plannerId, Long planId) {
        Plan plan = findAssignedPlan(plannerId, planId);
        savePlanSummary(plan, plannerId);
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
     * 担当の確認を通ったあとで、「見た」の記録（PLANNER_CHAT_READS）を今の時刻・今のプランナーで保存する。
     * 担当外・存在しないプランは ChatPlanNotFoundException（このときは記録しない）。
     * 記録を書くので readOnly は付けない（読むだけの処理ではないため）。
     */
    @Transactional
    public PlannerChatScreen findScreenForPlanner(Long plannerId, Long planId) {
        Plan plan = findAssignedPlan(plannerId, planId);
        recordPlannerRead(plannerId, plan.getPlanId());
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
        try {
            return planAccessService.requireCustomerLatestPlan(userId);
        } catch (PlanNotFoundException e) {
            throw new ChatPlanNotFoundException();
        }
    }

    /**
     * プランナーが、そのプランのチャットを開いた記録を保存する（無ければ作る、あれば担当と日時を更新する）。
     * 呼ぶのは担当の確認を通ったあとだけ。
     */
    private void recordPlannerRead(Long plannerId, Long planId) {
        LocalDateTime now = LocalDateTime.now();
        PlannerChatRead read = plannerChatReadRepository.findById(planId)
                .orElseGet(() -> new PlannerChatRead(planId, plannerId, now));
        read.update(plannerId, now);
        plannerChatReadRepository.save(read);
    }

    private Plan findAssignedPlan(Long plannerId, Long planId) {
        try {
            return planAccessService.requireAssignedPlan(plannerId, planId);
        } catch (PlanNotFoundException e) {
            throw new ChatPlanNotFoundException();
        }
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
     * プランの要点を本文にして、種類 PLAN のメッセージとして保存する。添付は付けない。
     */
    private void savePlanSummary(Plan plan, Long senderId) {
        String text = buildPlanSummary(plan);
        messageRepository.save(new Message(plan.getPlanId(), senderId, text, LocalDateTime.now(), MessageType.PLAN));
    }

    /**
     * プランの要点の本文を作る。1行目は状態の名前、そのあとは大枠の「項目名：提案」（提案は40字まで）。
     * 大枠が無い・読めないときは「大枠はまだありません」。
     */
    private String buildPlanSummary(Plan plan) {
        String status = plan.getStatus() == null ? UNKNOWN_STATUS_LABEL : plan.getStatus().getLabel();
        StringBuilder text = new StringBuilder();
        text.append("現在のプランの状態：").append(status).append('\n');
        PlanDraft draft = readDraftOrNull(plan);
        if (draft == null) {
            text.append(NO_DRAFT_MESSAGE);
        } else {
            text.append("大枠の提案：\n");
            for (PlanDraft.Item item : draft.items()) {
                text.append("・").append(item.item().getLabel()).append("：")
                        .append(cutProposal(item.proposal())).append('\n');
            }
        }
        return text.toString().strip();
    }

    /** 大枠（AI_DRAFT）を読む。無い・読めないときは null。 */
    private PlanDraft readDraftOrNull(Plan plan) {
        if (plan.getAiDraft() == null) {
            return null;
        }
        try {
            return planDraftJson.readDraft(plan.getAiDraft());
        } catch (PlanDraftFormatException e) {
            return null;
        }
    }

    /** 提案を MAX_PROPOSAL_LENGTH 文字（文字の単位）で切る。 */
    private static String cutProposal(String proposal) {
        String text = proposal == null ? "" : proposal.strip();
        if (text.codePointCount(0, text.length()) <= MAX_PROPOSAL_LENGTH) {
            return text;
        }
        return text.substring(0, text.offsetByCodePoints(0, MAX_PROPOSAL_LENGTH));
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
                            file != null && StoredFileType.fromCode(file.getFileType()).isImage(),
                            message.getMessageType());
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
