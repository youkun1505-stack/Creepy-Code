package com.creepycode.plan.service;

import java.time.LocalDateTime;
import java.util.Objects;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import com.creepycode.common.exception.AiException;
import com.creepycode.hearing.entity.OnboardingAnswer;
import com.creepycode.hearing.repository.OnboardingAnswerRepository;
import com.creepycode.plan.entity.Plan;
import com.creepycode.plan.entity.PlanStatus;
import com.creepycode.plan.repository.PlanRepository;

/**
 * プランの大枠を AI に作らせて、PLANS に保存する（作り直しも同じ）。
 * AI を待つあいだ DB 接続を握らないよう、このクラスのメソッドはトランザクションで包まない
 * （接続は1人2本までのため。application.properties の hikari.maximum-pool-size）。
 */
@Service
public class PlanGenerationService {

    private static final Logger LOGGER = LoggerFactory.getLogger(PlanGenerationService.class);

    private final OnboardingAnswerRepository answerRepository;
    private final PlanAccessService planAccessService;
    private final PlanRepository planRepository;
    private final PlanMaterialService materialService;
    private final PlanDraftAiService draftAiService;
    private final PlanDraftJson draftJson;
    private final ConversationLogService conversationLogService;

    // いまプランを触っている顧客の印。アプリ1つの中で、同じ顧客の生成どうし・生成と送付（P-12）が重ならないようにする
    private final PlanUserLock userLock;

    public PlanGenerationService(OnboardingAnswerRepository answerRepository, PlanAccessService planAccessService,
            PlanRepository planRepository, PlanMaterialService materialService, PlanDraftAiService draftAiService,
            PlanDraftJson draftJson, PlanUserLock userLock, ConversationLogService conversationLogService) {
        this.answerRepository = answerRepository;
        this.planAccessService = planAccessService;
        this.planRepository = planRepository;
        this.materialService = materialService;
        this.draftAiService = draftAiService;
        this.draftJson = draftJson;
        this.userLock = userLock;
        this.conversationLogService = conversationLogService;
    }

    /** プランを作れる（STEP4 まで答えている＝いちばん新しい回答の UNDECIDED_TAGS が NULL でない）かを返す。 */
    public boolean isReady(Long userId) {
        return answerRepository.findFirstByUserIdOrderByCreatedAtDesc(userId)
                .map(answer -> answer.getUndecidedTags() != null)
                .orElse(false);
    }

    /**
     * その顧客に、AI が作ったプランがもうあるか（大枠が保存されているか）を返す。
     * 生成中の画面（P-11）を開いたときに、はじめて作るのか（できたら AI 相談へ進める）を決めるために使う。
     */
    public boolean hasDraftedPlan(Long userId) {
        return planAccessService.findCustomerLatestPlan(userId)
                .map(plan -> plan.getAiDraft() != null)
                .orElse(false);
    }

    /**
     * AI 相談（P-10）の［相談した内容をプランに反映する］から呼ぶ。今の回答のプランがもうできていても、
     * AI 相談の会話を材料にして作り直す。ほかの決まり（送付後は作らない・重ならない・失敗したら前のまま）は generate と同じ。
     */
    public PlanGenerationResult generateReflectingChat(Long userId) {
        return generate(userId, true);
    }

    /**
     * 顧客のいちばん新しい回答から、プランの大枠と価値観の要点を作って保存する。
     * - STEP4 まで答えていない（UNDECIDED_TAGS が NULL）ときは作らない（NOT_READY）
     * - プランナーに送った後は作らない（SENT_TO_PLANNER）
     * - 今の回答のプランがもうできているときは作らない（ALREADY_GENERATED）
     * - はじめてのときは、先に STATUS＝CREATING の行を作ってから AI を呼ぶ
     * - 作り直し（プランの回答より新しい回答がある）のときは、成功するまで今のプランを変えない
     * - 失敗したとき（AI の失敗・返事の形の誤り）は、プランの中身を変えずに FAILED を返す
     */
    public PlanGenerationResult generate(Long userId) {
        return generate(userId, false);
    }

    /** reflectChat が true のときは、今の回答のプランがもうできていても作り直す（AI 相談の内容を反映するため）。 */
    private PlanGenerationResult generate(Long userId, boolean reflectChat) {
        // 同じ顧客の生成が重なると、同じ回答の行を2つ作ろうとしたり、md に2回書いたりするので、1つずつにする。
        // P-11 は30秒で［やり直す］を出すが、AI もそれまで待つため、前の呼び出しがまだ動いていることがある
        // プランナーへの送付（P-12）の最中も、同じく待ってもらう（送付は一瞬で終わる）
        if (!userLock.tryLock(userId)) {
            return PlanGenerationResult.IN_PROGRESS;
        }
        try {
            return generateOnce(userId, reflectChat);
        } catch (DataIntegrityViolationException e) {
            // 別の PC で同じ顧客が同時に作ったときなど、DB の重複の決まりに当たったとき
            LOGGER.warn("プランを保存できませんでした（userId={}）：{}", userId, e.getMessage());
            return PlanGenerationResult.FAILED;
        } finally {
            userLock.unlock(userId);
        }
    }

    private PlanGenerationResult generateOnce(Long userId, boolean reflectChat) {
        if (!planAccessService.isActiveCustomer(userId)) {
            return PlanGenerationResult.NOT_READY;
        }
        Optional<OnboardingAnswer> latest = answerRepository.findFirstByUserIdOrderByCreatedAtDesc(userId);
        if (latest.isEmpty() || latest.get().getUndecidedTags() == null) {
            return PlanGenerationResult.NOT_READY;
        }
        OnboardingAnswer answer = latest.get();

        Optional<Plan> existing = planAccessService.findCustomerLatestPlan(userId);
        if (existing.isPresent()) {
            Plan plan = existing.get();
            if (plan.getStatus().isSentToPlanner()) {
                return PlanGenerationResult.SENT_TO_PLANNER;
            }
            if (!reflectChat && plan.getStatus() == PlanStatus.CUSTOMER_DRAFT_REVIEW
                    && Objects.equals(plan.getAnswerId(), answer.getAnswerId())) {
                return PlanGenerationResult.ALREADY_GENERATED;
            }
        }
        Plan plan = existing.orElseGet(() -> planRepository.save(newPlan(userId, answer)));

        PlanMaterial material = materialService.build(userId, answer);
        PlanDraftJson.ParsedPlan parsed;
        try {
            parsed = draftJson.parseAiResponse(draftAiService.requestDraft(material));
        } catch (AiException | PlanDraftFormatException e) {
            LOGGER.warn("プランを作れませんでした（userId={}, planId={}）：{}", userId, plan.getPlanId(),
                    e.getMessage());
            return PlanGenerationResult.FAILED;
        }

        // AI を待つあいだにプランナーへ送られていたら、上書きしない（DB から読み直して確かめる）
        Optional<Plan> current = planRepository.findById(plan.getPlanId());
        if (current.isPresent() && current.get().getStatus().isSentToPlanner()) {
            return PlanGenerationResult.SENT_TO_PLANNER;
        }
        if (current.isPresent()) {
            plan = current.get();
        }

        // 成功したときだけ、回答の付け替えと中身の書き換えをまとめて行う
        plan.setAnswerId(answer.getAnswerId());
        plan.setAiDraft(draftJson.toDraftJson(parsed.draft()));
        plan.setValueSummary(draftJson.toValuesJson(parsed.values()));
        plan.setStatus(PlanStatus.CUSTOMER_DRAFT_REVIEW);
        plan.setUpdatedAt(LocalDateTime.now());
        planRepository.save(plan);
        try {
            conversationLogService.record(userId, plan.getPlanId(), material, parsed.draft(), parsed.values());
        } catch (RuntimeException e) {
            LOGGER.error("プランは保存できましたが、会話履歴の md を記録できませんでした（userId={}, planId={}）：{}",
                    userId, plan.getPlanId(), e.getMessage(), e);
        }
        return PlanGenerationResult.GENERATED;
    }

    private Plan newPlan(Long userId, OnboardingAnswer answer) {
        LocalDateTime now = LocalDateTime.now();
        Plan plan = new Plan();
        plan.setUserId(userId);
        plan.setAnswerId(answer.getAnswerId());
        plan.setStatus(PlanStatus.CREATING);
        plan.setCreatedAt(now);
        plan.setUpdatedAt(now);
        return plan;
    }
}
