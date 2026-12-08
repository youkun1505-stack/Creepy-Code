package com.creepycode.plan.service;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.creepycode.auth.entity.User;
import com.creepycode.auth.repository.UserRepository;
import com.creepycode.hearing.entity.AiChatMessage;
import com.creepycode.hearing.service.AiChatService;
import com.creepycode.plan.dto.PlannerChatMessageView;
import com.creepycode.plan.dto.PlannerPlanDetail;
import com.creepycode.plan.entity.Plan;
import com.creepycode.plan.repository.PlanRepository;

/**
 * プランナー用のプラン詳細（P-16）の中身を作る。担当プランだけを返す。
 */
@Service
public class PlannerPlanDetailService {

    private static final Logger LOGGER = LoggerFactory.getLogger(PlannerPlanDetailService.class);

    private static final String UNKNOWN_CUSTOMER_NAME = "（不明）";

    private final PlanRepository planRepository;
    private final UserRepository userRepository;
    private final MyPlanService myPlanService;
    private final AiChatService aiChatService;
    private final SimilarCaseService similarCaseService;

    public PlannerPlanDetailService(PlanRepository planRepository, UserRepository userRepository,
            MyPlanService myPlanService, AiChatService aiChatService, SimilarCaseService similarCaseService) {
        this.planRepository = planRepository;
        this.userRepository = userRepository;
        this.myPlanService = myPlanService;
        this.aiChatService = aiChatService;
        this.similarCaseService = similarCaseService;
    }

    /**
     * 担当プランの詳細を返す。担当外・存在しない・担当未定のプランは PlanNotFoundException（404）。
     * お客様が見つからないときは、名前を「（不明）」にする。
     * かんたん質問の答えと会話履歴は、担当が確かめられたあとに、そのプランのお客様（plan.userId）の分だけ読む。
     */
    @Transactional(readOnly = true)
    public PlannerPlanDetail findDetail(Long plannerId, Long planId) {
        Plan plan = findAssignedPlan(plannerId, planId);
        return new PlannerPlanDetail(plan.getPlanId(), customerName(plan), plan.getStatus().getLabel(),
                plan.getUpdatedAt(), myPlanService.buildView(plan), aiChatService.findAnswerItems(plan.getUserId()),
                chatMessages(plan.getUserId()), similarCaseService.findCases(plan.getUserId(), plan.getPlanId()));
    }

    /** お客様と AI の会話を、古い順・全件で返す。発言者の表示名は「お客様」「AI」。 */
    private List<PlannerChatMessageView> chatMessages(Long customerId) {
        return aiChatService.findHistory(customerId).stream()
                .map(message -> new PlannerChatMessageView(
                        AiChatMessage.ROLE_USER.equals(message.getRole()) ? "お客様" : "AI",
                        message.getCreatedAt(), message.getContent()))
                .toList();
    }

    private Plan findAssignedPlan(Long plannerId, Long planId) {
        if (plannerId == null || planId == null) {
            throw new PlanNotFoundException();
        }
        return planRepository.findById(planId)
                .filter(plan -> plannerId.equals(plan.getPlannerId()))
                .orElseThrow(PlanNotFoundException::new);
    }

    private String customerName(Plan plan) {
        return userRepository.findById(plan.getUserId())
                .filter(user -> user.getDeletedAt() == null)
                .map(User::getName)
                .orElseGet(() -> {
                    LOGGER.warn("プランのお客様が見つかりません（planId={}、userId={}）", plan.getPlanId(), plan.getUserId());
                    return UNKNOWN_CUSTOMER_NAME;
                });
    }
}
