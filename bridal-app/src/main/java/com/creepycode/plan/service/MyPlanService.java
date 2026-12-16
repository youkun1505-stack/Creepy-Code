package com.creepycode.plan.service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.creepycode.hearing.entity.OnboardingAnswer;
import com.creepycode.hearing.repository.OnboardingAnswerRepository;
import com.creepycode.plan.dto.MyPlanView;
import com.creepycode.plan.entity.Plan;
import com.creepycode.plan.entity.PlanStatus;
import com.creepycode.plan.repository.PlanRepository;

/**
 * マイプラン（P-12）に出す中身を作る。PLANS の大枠（AI_DRAFT）と価値観の要点（VALUE_SUMMARY）を読んで、画面の形にする。
 * ［プランナーに相談する］で、プランを担当プランナーの割り当て待ち（プランナーアサイン中）にする。
 */
@Service
public class MyPlanService {

    private static final Logger LOGGER = LoggerFactory.getLogger(MyPlanService.class);

    /** ［プランナーに相談する］の結果。 */
    public enum SendResult {
        /** 送った（プランナーアサイン中になった）。 */
        SENT,
        /** その顧客のプランが無い。 */
        NO_PLAN,
        /** もう送ってある（プランナーアサイン中より先）。二重に押したときもこれになる。 */
        ALREADY_SENT,
        /** まだ送れない状態（作成中など、AI提案確認中ではない）。 */
        NOT_READY,
        /** プランを作り直している最中なので送らない（作り直しが終わってから送ってもらう）。 */
        REGENERATING,
        /** 保存されたプランを読めないので送らない（管理者もプランナーも中身を見られないため）。 */
        UNREADABLE
    }

    private final PlanAccessService planAccessService;
    private final PlanRepository planRepository;
    private final OnboardingAnswerRepository answerRepository;
    private final PlanDraftJson draftJson;
    private final PlanUserLock userLock;
    private final Clock clock;

    @Autowired
    public MyPlanService(PlanAccessService planAccessService, PlanRepository planRepository,
            OnboardingAnswerRepository answerRepository, PlanDraftJson draftJson, PlanUserLock userLock) {
        this(planAccessService, planRepository, answerRepository, draftJson, userLock, Clock.systemDefaultZone());
    }

    /** テスト用：今の日時を決められるように、Clock を受け取る。 */
    MyPlanService(PlanAccessService planAccessService, PlanRepository planRepository,
            OnboardingAnswerRepository answerRepository, PlanDraftJson draftJson, PlanUserLock userLock,
            Clock clock) {
        this.planAccessService = planAccessService;
        this.planRepository = planRepository;
        this.answerRepository = answerRepository;
        this.draftJson = draftJson;
        this.userLock = userLock;
        this.clock = clock;
    }

    /** その顧客のプランを、いま作り直している最中かを返す（マイプランで［プランナーに相談する］を出さないため）。 */
    public boolean isRegenerating(Long userId) {
        return userLock.isLocked(userId);
    }

    /**
     * その顧客のプランを、担当プランナーの割り当て待ち（プランナーアサイン中）にする（P-12 の［プランナーに相談する］）。
     * 送れるのは「AI提案確認中」で、大枠と価値観の要点を読めるプランだけ。
     * 作り直し（P-11）の最中は送らない。作り直しと同じ顧客ごとの印（PlanUserLock）を取ってから進めるので、
     * 送っている間に作り直しが始まることもない（作り直しの側は「作っている最中」として少し待つ）。
     * 状態の書き換えは条件付きの更新で行い、二重に押したときなどで書き換えられなかったときは、読み直して結果を決める。
     * 書き換えは Repository の中で確定してから印を外す（このメソッドはトランザクションで包まない）。
     * 回答が変わっている（作り直しを勧めている）ときも、今のプランのまま送れる（作り直すかは顧客が決める）。
     */
    public SendResult sendToPlanner(Long userId) {
        if (!userLock.tryLock(userId)) {
            return SendResult.REGENERATING;
        }
        try {
            return sendLocked(userId);
        } finally {
            userLock.unlock(userId);
        }
    }

    private SendResult sendLocked(Long userId) {
        Optional<Plan> found = planAccessService.findCustomerLatestPlan(userId);
        if (found.isEmpty()) {
            return SendResult.NO_PLAN;
        }
        Plan plan = found.get();
        SendResult blocked = checkSendable(plan);
        if (blocked != null) {
            return blocked;
        }
        int updated = planRepository.sendToPlannerIfDraftReview(plan.getPlanId(), userId,
                PlanStatus.CUSTOMER_DRAFT_REVIEW, PlanStatus.PLANNER_ASSIGNING, LocalDateTime.now(clock));
        if (updated == 0) {
            // 読んでから書き換えるまでの間に、ほかの操作（別の画面からの送信など）で状態が変わった
            return planRepository.findById(plan.getPlanId())
                    .map(Plan::getStatus)
                    .filter(PlanStatus::isSentToPlanner)
                    .map(status -> SendResult.ALREADY_SENT)
                    .orElse(SendResult.NOT_READY);
        }
        LOGGER.info("プランをプランナーに送りました（planId={}）", plan.getPlanId());
        return SendResult.SENT;
    }

    /** 送れないときはその理由を、送れるときは null を返す。 */
    private SendResult checkSendable(Plan plan) {
        if (plan.getStatus().isSentToPlanner()) {
            return SendResult.ALREADY_SENT;
        }
        if (plan.getStatus() != PlanStatus.CUSTOMER_DRAFT_REVIEW) {
            return SendResult.NOT_READY;
        }
        if (!isReadable(plan)) {
            LOGGER.error("保存されたプランを読めないので、プランナーに送りませんでした（planId={}）", plan.getPlanId());
            return SendResult.UNREADABLE;
        }
        return null;
    }

    /** 大枠と価値観の要点がそろっていて、どちらも読めるかを返す。 */
    private boolean isReadable(Plan plan) {
        if (plan.getAiDraft() == null || plan.getValueSummary() == null) {
            return false;
        }
        try {
            draftJson.readDraft(plan.getAiDraft());
            draftJson.readValues(plan.getValueSummary());
            return true;
        } catch (PlanDraftFormatException e) {
            return false;
        }
    }

    /** その顧客のプランを返す。まだ無いときは空。 */
    @Transactional(readOnly = true)
    public Optional<Plan> findPlan(Long userId) {
        return planAccessService.findCustomerLatestPlan(userId);
    }

    /**
     * マイプランに出す中身を作る。
     * 大枠（AI_DRAFT）か価値観の要点（VALUE_SUMMARY）が無いとき、保存された JSON を読めなかったときは、
     * readable を false にして返す（画面で「表示できません」と出す）。
     */
    @Transactional(readOnly = true)
    public MyPlanView buildView(Plan plan) {
        return buildView(plan, plan.getAiDraft(), plan.getValueSummary());
    }

    /**
     * プランナーの画面（P-16 の見る画面）に出す中身を作る。作業中の版があればそれを、無ければお客様に見せている版を出す。
     * お客様の画面では使わない（提出するまで作業中の版をお客様に見せないため。Issue #203）。
     */
    @Transactional(readOnly = true)
    public MyPlanView buildPlannerView(Plan plan) {
        return buildView(plan, plan.plannerWorkingAiDraft(), plan.plannerWorkingValueSummary());
    }

    private MyPlanView buildView(Plan plan, String aiDraft, String valueSummary) {
        boolean answersChanged = hasNewerAnswer(plan);
        if (aiDraft == null || valueSummary == null) {
            LOGGER.error("プランの大枠か価値観の要点がありません（planId={}）", plan.getPlanId());
            return unreadable(plan, answersChanged);
        }
        try {
            PlanDraft draft = draftJson.readDraft(aiDraft);
            ValueSummary values = draftJson.readValues(valueSummary);
            List<MyPlanView.Item> items = draft.items().stream()
                    .map(item -> new MyPlanView.Item(item.item().getKey(), item.item().getLabel(), item.proposal(),
                            item.reason()))
                    .toList();
            return new MyPlanView(plan.getStatus().getLabel(), true, items, toPoints(values.important()),
                    toPoints(values.removable()), values.removalOrder(), answersChanged, plan.getUpdatedAt());
        } catch (PlanDraftFormatException e) {
            LOGGER.error("保存されたプランを読めませんでした（planId={}）：{}", plan.getPlanId(), e.getMessage());
            return unreadable(plan, answersChanged);
        }
    }

    private MyPlanView unreadable(Plan plan, boolean answersChanged) {
        return new MyPlanView(plan.getStatus().getLabel(), false, List.of(), List.of(), List.of(), List.of(),
                answersChanged, plan.getUpdatedAt());
    }

    /**
     * プランの元になった回答より新しい回答があるか（STEP をやり直した）を返す。
     * プランナーに送った後は、AI では作り直さないので false にする。
     */
    private boolean hasNewerAnswer(Plan plan) {
        if (plan.getStatus().isSentToPlanner()) {
            return false;
        }
        return answerRepository.findFirstByUserIdOrderByCreatedAtDesc(plan.getUserId())
                .map(OnboardingAnswer::getAnswerId)
                .map(latestId -> !Objects.equals(latestId, plan.getAnswerId()))
                .orElse(false);
    }

    private List<MyPlanView.Point> toPoints(List<ValueSummary.Point> points) {
        return points.stream().map(point -> new MyPlanView.Point(point.item(), point.reason())).toList();
    }
}
