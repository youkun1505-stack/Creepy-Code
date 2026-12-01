package com.creepycode.chat.service;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.creepycode.auth.entity.User;
import com.creepycode.auth.repository.UserRepository;
import com.creepycode.chat.dto.ChatMessageRow;
import com.creepycode.chat.dto.ChatScreen;
import com.creepycode.chat.dto.PlannerChatScreen;
import com.creepycode.chat.entity.Message;
import com.creepycode.chat.repository.MessageRepository;
import com.creepycode.plan.entity.Plan;
import com.creepycode.plan.repository.PlanRepository;

/**
 * チャット（P-14 顧客・P-17 プランナー）のメッセージの一覧と送信。権限の確認もここで行う。
 *
 * 権限の決まり：
 * - 顧客は、自分の一番新しいプランのチャットだけ。プランを指定する引数は持たない（他人のプランを指定できないため）。
 * - プランナーは、担当プラン（PLANS.PLANNER_ID が自分）だけ。担当外・存在しないプランは同じ例外（404）にする。
 * - 担当未定のプランへの送信は拒む（一覧は見られる）。
 */
@Service
public class ChatService {

    /** メッセージ本文の上限（文字数）。 */
    public static final int MAX_CONTENT_LENGTH = 2000;

    private static final String UNKNOWN_SENDER_NAME = "（不明）";

    private final PlanRepository planRepository;
    private final MessageRepository messageRepository;
    private final UserRepository userRepository;

    public ChatService(PlanRepository planRepository, MessageRepository messageRepository,
            UserRepository userRepository) {
        this.planRepository = planRepository;
        this.messageRepository = messageRepository;
        this.userRepository = userRepository;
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
     */
    @Transactional
    public void sendByCustomer(Long userId, String content) {
        Plan plan = findCustomerPlan(userId);
        if (plan.getPlannerId() == null) {
            throw new ChatPlannerNotAssignedException();
        }
        save(plan, userId, content);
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
     */
    @Transactional
    public void sendByPlanner(Long plannerId, Long planId, String content) {
        Plan plan = findAssignedPlan(plannerId, planId);
        save(plan, plannerId, content);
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

    private void save(Plan plan, Long senderId, String content) {
        String text = checkContent(content);
        messageRepository.save(new Message(plan.getPlanId(), senderId, text, LocalDateTime.now()));
    }

    /** 本文を確かめて、前後の空白を取った文字を返す。空・空白だけ・上限超えは ChatInputException。 */
    private String checkContent(String content) {
        if (content == null || content.isBlank()) {
            throw new ChatInputException("メッセージを入力してください");
        }
        String text = content.strip();
        if (text.codePointCount(0, text.length()) > MAX_CONTENT_LENGTH) {
            throw new ChatInputException("メッセージは" + MAX_CONTENT_LENGTH + "文字以内で入力してください");
        }
        return text;
    }

    private List<ChatMessageRow> toRows(Long planId, Long viewerId) {
        List<Message> messages = messageRepository.findByPlanIdOrderBySentAtAscMessageIdAsc(planId);
        Map<Long, String> senderNames = new HashMap<>();
        return messages.stream()
                .map(message -> new ChatMessageRow(
                        Objects.equals(viewerId, message.getSenderId()),
                        senderNames.computeIfAbsent(message.getSenderId(), this::senderName),
                        message.getContent(),
                        message.getSentAt()))
                .toList();
    }

    private String senderName(Long senderId) {
        return userRepository.findById(senderId)
                .filter(user -> user.getDeletedAt() == null)
                .map(User::getName)
                .orElse(UNKNOWN_SENDER_NAME);
    }
}
