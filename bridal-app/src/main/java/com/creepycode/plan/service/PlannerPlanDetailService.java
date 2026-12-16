package com.creepycode.plan.service;

import java.time.LocalDateTime;
import java.util.ArrayList;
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
import com.creepycode.plan.dto.PlannerPlanSummary;
import com.creepycode.plan.entity.Plan;
import com.creepycode.plan.entity.PlanRevision;
import com.creepycode.plan.entity.PlanStatus;
import com.creepycode.plan.repository.PlanRepository;
import com.creepycode.plan.repository.PlanRevisionRepository;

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

    // 修正履歴（PLAN_REVISIONS.FIELD_NAME）に入れる列名
    private static final String FIELD_AI_DRAFT = "AI_DRAFT";
    private static final String FIELD_VALUE_SUMMARY = "VALUE_SUMMARY";
    private static final String FIELD_PLANNER_PLAN = "PLANNER_PLAN";

    private final PlanAccessService planAccessService;
    private final PlanRepository planRepository;
    private final PlanRevisionRepository planRevisionRepository;
    private final UserRepository userRepository;
    private final MyPlanService myPlanService;
    private final AiChatService aiChatService;
    private final ConversationLogService conversationLogService;
    private final PlanDraftJson draftJson;

    public PlannerPlanDetailService(PlanAccessService planAccessService, PlanRepository planRepository,
            PlanRevisionRepository planRevisionRepository, UserRepository userRepository, MyPlanService myPlanService,
            AiChatService aiChatService, ConversationLogService conversationLogService, PlanDraftJson draftJson) {
        this.planAccessService = planAccessService;
        this.planRepository = planRepository;
        this.planRevisionRepository = planRevisionRepository;
        this.userRepository = userRepository;
        this.myPlanService = myPlanService;
        this.aiChatService = aiChatService;
        this.conversationLogService = conversationLogService;
        this.draftJson = draftJson;
    }

    /**
     * 担当プランの軽い情報（顧客名・状態）だけを返す（P-17 画面用）。
     * 会話履歴や大枠は読まない。担当外・存在しない・担当未定・削除済みプランナーは PlanNotFoundException（404）。
     */
    @Transactional(readOnly = true)
    public PlannerPlanSummary findSummary(Long plannerId, Long planId) {
        Plan plan = planAccessService.requireAssignedPlan(plannerId, planId);
        return new PlannerPlanSummary(plan.getPlanId(), customerName(plan), plan.getStatus().getPlannerLabel());
    }

    /**
     * 担当プランの詳細を返す。担当外・存在しない・担当未定のプランは PlanNotFoundException（404）。
     * お客様が見つからないときは、名前を「（不明）」にする。
     * かんたん質問の答えと会話履歴は、担当が確かめられたあとに、そのプランのお客様（plan.userId）の分だけ読む。
     */
    @Transactional(readOnly = true)
    public PlannerPlanDetail findDetail(Long plannerId, Long planId) {
        Plan plan = planAccessService.requireAssignedPlan(plannerId, planId);
        return new PlannerPlanDetail(plan.getPlanId(), customerName(plan), plan.getStatus().getPlannerLabel(),
                plan.getUpdatedAt(), myPlanService.buildView(plan), aiChatService.findAnswerItems(plan.getUserId()),
                chatMessages(plan.getUserId()), conversationLogService.readContent(plan.getPlanId()));
    }

    /**
     * お客様と AI の会話を、古い順・全件で返す。発言者の表示名は「お客様」「AI」。
     * 深掘りか相談かは deepDive で返す（mode が無い古い行は相談）。飛ばした質問は「飛ばした」とわかる文にする。
     */
    private List<PlannerChatMessageView> chatMessages(Long customerId) {
        return aiChatService.findHistory(customerId).stream()
                .map(message -> new PlannerChatMessageView(
                        AiChatMessage.ROLE_USER.equals(message.getRole()) ? "お客様" : "AI",
                        message.getCreatedAt(), chatText(message),
                        AiChatMessage.MODE_DEEPDIVE.equals(message.getMode())))
                .toList();
    }

    /** 発言の本文。飛ばした質問（決まった文）は、飛ばしたとわかる文にする。 */
    private static String chatText(AiChatMessage message) {
        return AiChatService.SKIP_TEXT.equals(message.getContent()) ? PlanMaterialService.SKIPPED_TEXT
                : message.getContent();
    }

    /**
     * P-16 の編集欄に出す中身を返す。担当外・存在しないプランは PlanNotFoundException（404）。
     * editable は、担当プランナーが準備中のときだけ true。
     */
    @Transactional(readOnly = true)
    public PlanEditView findEdit(Long plannerId, Long planId) {
        Plan plan = planAccessService.requireAssignedPlan(plannerId, planId);
        return new PlanEditView(plan.getPlanId(), isEditable(plan), nullToEmpty(plan.getAiDraft()),
                nullToEmpty(plan.getValueSummary()), nullToEmpty(plan.getPlannerPlan()));
    }

    /**
     * 担当プランの3項目（大枠・価値観の要点・詳細プラン）を保存する。
     * 担当外・存在しないプランは PlanNotFoundException（404）で、何も保存しない。
     * 準備中以外・上限超え・JSON の形が違うときは PlanEditException で、何も保存しない（先に全部確かめてから書く）。
     * 大枠と価値観の要点は、読める形に直してから保存する（マイプランの画面で読めるように）。
     * 修正差分の記録（PLAN_REVISIONS）はこのメソッドの中で、同じトランザクションに入れる。
     * 保存する直前の値（書き換える前の DB の値）と比べ、変わった項目だけを1行ずつ記録する。何も変わらなければ記録しない。
     */
    @Transactional
    public void save(Long plannerId, Long planId, PlanEditInput input) {
        Plan plan = planAccessService.requireAssignedPlan(plannerId, planId);
        if (!isEditable(plan)) {
            throw new PlanEditException(NOT_EDITABLE_MESSAGE);
        }
        String aiDraft = normalizeDraft(input.aiDraft());
        String valueSummary = normalizeValues(input.valueSummary());
        String plannerPlan = checkLength(input.plannerPlan(), "詳細プラン");
        String newPlannerPlan = plannerPlan.isEmpty() ? null : plannerPlan;
        LocalDateTime now = LocalDateTime.now();

        // 書き換える前の値を、修正履歴の比べる材料にする
        List<PlanRevision> revisions = new ArrayList<>();
        addRevisionIfChanged(revisions, plan.getPlanId(), plannerId, FIELD_AI_DRAFT,
                plan.getAiDraft(), aiDraft, now);
        addRevisionIfChanged(revisions, plan.getPlanId(), plannerId, FIELD_VALUE_SUMMARY,
                plan.getValueSummary(), valueSummary, now);
        addRevisionIfChanged(revisions, plan.getPlanId(), plannerId, FIELD_PLANNER_PLAN,
                plan.getPlannerPlan(), newPlannerPlan, now);

        plan.setAiDraft(aiDraft);
        plan.setValueSummary(valueSummary);
        plan.setPlannerPlan(newPlannerPlan);
        plan.setUpdatedAt(now);
        planRepository.save(plan);
        if (!revisions.isEmpty()) {
            planRevisionRepository.saveAll(revisions);
        }
    }

    /**
     * 項目の前後を比べ、変わっていれば修正履歴を1件追加する。
     * 比べ方は、null と空の文字を同じ（空）とみなす。そのため「NULL → 空の文字」は変化なし。
     * 記録する内容は、保存前後の DB に入る値（null のまま）。
     */
    private void addRevisionIfChanged(List<PlanRevision> revisions, Long planId, Long editorId, String fieldName,
            String before, String after, LocalDateTime editedAt) {
        if (nullToEmpty(before).equals(nullToEmpty(after))) {
            return;
        }
        revisions.add(new PlanRevision(planId, editorId, fieldName, before, after, editedAt));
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
