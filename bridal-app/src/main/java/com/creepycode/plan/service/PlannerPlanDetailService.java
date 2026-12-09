package com.creepycode.plan.service;

import java.time.LocalDateTime;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.creepycode.auth.entity.User;
import com.creepycode.auth.repository.UserRepository;
import com.creepycode.hearing.entity.AiChatMessage;
import com.creepycode.hearing.service.AiChatService;
import com.creepycode.plan.dto.PlanEditInput;
import com.creepycode.plan.dto.PlanEditView;
import com.creepycode.plan.dto.PlannerChatMessageView;
import com.creepycode.plan.dto.PlannerPlanDetail;
import com.creepycode.plan.entity.Plan;
import com.creepycode.plan.entity.PlanStatus;
import com.creepycode.plan.repository.PlanRepository;

/**
 * プランナー用のプラン詳細（P-16）の中身を作る。担当プランだけを返す。
 */
@Service
public class PlannerPlanDetailService {

    private static final Logger LOGGER = LoggerFactory.getLogger(PlannerPlanDetailService.class);

    private static final String UNKNOWN_CUSTOMER_NAME = "（不明）";

    /**
     * 編集の入力欄の上限（文字数。コードポイント数）。PLANS の列は TEXT で DB に上限は無いため、画面で決めた。
     * 11項目の大枠の JSON は数千字になるので、その数倍を上限にしている。
     */
    public static final int MAX_EDIT_LENGTH = 10000;

    private static final String NOT_EDITABLE_MESSAGE = "担当プランナーが準備中のプランだけ編集できます";

    private final PlanRepository planRepository;
    private final UserRepository userRepository;
    private final MyPlanService myPlanService;
    private final AiChatService aiChatService;
    private final PlanDraftJson draftJson;

    public PlannerPlanDetailService(PlanRepository planRepository, UserRepository userRepository,
            MyPlanService myPlanService, AiChatService aiChatService, PlanDraftJson draftJson) {
        this.planRepository = planRepository;
        this.userRepository = userRepository;
        this.myPlanService = myPlanService;
        this.aiChatService = aiChatService;
        this.draftJson = draftJson;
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
                chatMessages(plan.getUserId()));
    }

    /** お客様と AI の会話を、古い順・全件で返す。発言者の表示名は「お客様」「AI」。 */
    private List<PlannerChatMessageView> chatMessages(Long customerId) {
        return aiChatService.findHistory(customerId).stream()
                .map(message -> new PlannerChatMessageView(
                        AiChatMessage.ROLE_USER.equals(message.getRole()) ? "お客様" : "AI",
                        message.getCreatedAt(), message.getContent()))
                .toList();
    }

    /**
     * P-16 の編集欄に出す中身を返す。担当外・存在しないプランは PlanNotFoundException（404）。
     * editable は、担当プランナーが準備中のときだけ true。
     */
    @Transactional(readOnly = true)
    public PlanEditView findEdit(Long plannerId, Long planId) {
        Plan plan = findAssignedPlan(plannerId, planId);
        return new PlanEditView(plan.getPlanId(), isEditable(plan), nullToEmpty(plan.getAiDraft()),
                nullToEmpty(plan.getValueSummary()), nullToEmpty(plan.getPlannerPlan()));
    }

    /**
     * 担当プランの3項目（大枠・価値観の要点・詳細プラン）を保存する。
     * 担当外・存在しないプランは PlanNotFoundException（404）で、何も保存しない。
     * 準備中以外・上限超え・JSON の形が違うときは PlanEditException で、何も保存しない（先に全部確かめてから書く）。
     * 大枠と価値観の要点は、読める形に直してから保存する（マイプランの画面で読めるように）。
     * 修正差分の記録（PLAN_REVISIONS）はこのメソッドの中で、同じトランザクションに入れる。
     */
    @Transactional
    public void save(Long plannerId, Long planId, PlanEditInput input) {
        Plan plan = findAssignedPlan(plannerId, planId);
        if (!isEditable(plan)) {
            throw new PlanEditException(NOT_EDITABLE_MESSAGE);
        }
        String aiDraft = normalizeDraft(input.aiDraft());
        String valueSummary = normalizeValues(input.valueSummary());
        String plannerPlan = checkLength(input.plannerPlan(), "詳細プラン");
        plan.setAiDraft(aiDraft);
        plan.setValueSummary(valueSummary);
        plan.setPlannerPlan(plannerPlan.isEmpty() ? null : plannerPlan);
        plan.setUpdatedAt(LocalDateTime.now());
        planRepository.save(plan);
    }

    private boolean isEditable(Plan plan) {
        return plan.getStatus() == PlanStatus.PLANNER_PREPARING;
    }

    /** 大枠の欄を確かめて、読める JSON にして返す。空・上限超え・形の違いは PlanEditException。 */
    private String normalizeDraft(String value) {
        String text = checkLength(value, "プランの大枠");
        if (text.isEmpty()) {
            throw new PlanEditException("プランの大枠を入力してください");
        }
        try {
            return draftJson.toDraftJson(draftJson.readDraft(text));
        } catch (PlanDraftFormatException e) {
            throw new PlanEditException("プランの大枠の形が正しくありません（" + e.getMessage() + "）");
        }
    }

    /** 価値観の要点の欄を確かめて、読める JSON にして返す。空・上限超え・形の違いは PlanEditException。 */
    private String normalizeValues(String value) {
        String text = checkLength(value, "お客様の価値観の要点");
        if (text.isEmpty()) {
            throw new PlanEditException("お客様の価値観の要点を入力してください");
        }
        try {
            return draftJson.toValuesJson(draftJson.readValues(text));
        } catch (PlanDraftFormatException e) {
            throw new PlanEditException("お客様の価値観の要点の形が正しくありません（" + e.getMessage() + "）");
        }
    }

    /** 前後の空白を取った文字を返す。上限を超えたら PlanEditException。null は空の文字にする。 */
    private String checkLength(String value, String label) {
        String text = value == null ? "" : value.strip();
        if (text.codePointCount(0, text.length()) > MAX_EDIT_LENGTH) {
            throw new PlanEditException(label + "は" + MAX_EDIT_LENGTH + "文字以内で入力してください");
        }
        return text;
    }

    private String nullToEmpty(String value) {
        return value == null ? "" : value;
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
