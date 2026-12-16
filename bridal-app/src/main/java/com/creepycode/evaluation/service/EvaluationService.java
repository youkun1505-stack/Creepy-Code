package com.creepycode.evaluation.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Optional;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.creepycode.evaluation.dto.EvaluationTarget;
import com.creepycode.evaluation.dto.LatestPlannerEvaluation;
import com.creepycode.evaluation.entity.AppEvaluation;
import com.creepycode.evaluation.entity.EvalComment;
import com.creepycode.evaluation.entity.PlannerEvaluation;
import com.creepycode.evaluation.repository.AppEvaluationRepository;
import com.creepycode.evaluation.repository.EvalCommentRepository;
import com.creepycode.evaluation.repository.PlannerEvaluationRepository;
import com.creepycode.plan.entity.Plan;
import com.creepycode.plan.service.PlanAccessService;

/**
 * 顧客の満足度評価（P-21 プランナー評価・P-22 アプリ評価）を保存する。
 *
 * 評価できる条件：顧客のいちばん新しいプランが合意済みで、担当プランナーがいること。
 * 評価の対象は、サーバー側でこの条件から決める（画面から別のプランの番号は受け取らない）。
 * 再評価は、同じプランの枝番（EVAL_SEQ）を1つ増やした新しい行として足し、前の行は変えない。
 * AI_DIFF_COUNT は今は計算しないので NULL で入れる（EVAL_SEQ = 1 の行にだけ入れる決まり）。
 */
@Service
public class EvaluationService {

    /** コメントの上限（文字数）。 */
    public static final int MAX_COMMENT_LENGTH = 500;

    static final int SCORE_MIN = 1;
    static final int SCORE_MAX = 5;

    static final String NO_PLAN_MESSAGE = "まだプランがありません";
    static final String NOT_AGREED_MESSAGE = "プランが合意されると評価できます";
    static final String NO_PLANNER_MESSAGE = "担当プランナーが決まると評価できます";
    static final String NO_SCORE_MESSAGE = "満足度の点数を選んでください";
    static final String SCORE_RANGE_MESSAGE = "満足度は1〜5の点数から選んでください";
    static final String COMMENT_TOO_LONG_MESSAGE = "コメントは500字までにしてください";

    private final PlanAccessService planAccessService;
    private final PlannerEvaluationRepository plannerEvaluationRepository;
    private final AppEvaluationRepository appEvaluationRepository;
    private final EvalCommentRepository evalCommentRepository;

    public EvaluationService(PlanAccessService planAccessService,
            PlannerEvaluationRepository plannerEvaluationRepository,
            AppEvaluationRepository appEvaluationRepository, EvalCommentRepository evalCommentRepository) {
        this.planAccessService = planAccessService;
        this.plannerEvaluationRepository = plannerEvaluationRepository;
        this.appEvaluationRepository = appEvaluationRepository;
        this.evalCommentRepository = evalCommentRepository;
    }

    /** 顧客がいま評価できるプランを確かめる。評価できないときは、その理由を返す。 */
    @Transactional(readOnly = true)
    public EvaluationTarget findEvaluationTarget(Long userId) {
        Optional<Plan> latest = planAccessService.findCustomerLatestPlan(userId);
        if (latest.isEmpty()) {
            return EvaluationTarget.unavailable(NO_PLAN_MESSAGE);
        }
        Plan plan = latest.get();
        if (!plan.isAgreed()) {
            return EvaluationTarget.unavailable(NOT_AGREED_MESSAGE);
        }
        if (plan.getPlannerId() == null) {
            return EvaluationTarget.unavailable(NO_PLANNER_MESSAGE);
        }
        return EvaluationTarget.available(plan.getPlanId(), plan.getPlannerId());
    }

    /**
     * プランのいちばん新しいプランナー評価（枝番がいちばん大きい行）の点数とコメントを返す。
     * コメントが無いときは comment が null。評価が1件も無いときは空の Optional を返す。
     */
    @Transactional(readOnly = true)
    public Optional<LatestPlannerEvaluation> findLatestPlannerEvaluation(Long planId) {
        return plannerEvaluationRepository.findFirstByPlanIdOrderByEvalSeqDesc(planId)
                .map(latest -> new LatestPlannerEvaluation(latest.getSatisfactionScore(),
                        evalCommentRepository.findFirstByEvalIdOrderByCommentIdDesc(latest.getEvalId())
                                .map(EvalComment::getCommentText)
                                .orElse(null)));
    }

    /** プランのいちばん新しいアプリ評価（枝番がいちばん大きい行）の点数を返す。評価が1件も無いときは空。 */
    @Transactional(readOnly = true)
    public Optional<Integer> findLatestAppScore(Long planId) {
        return appEvaluationRepository.findFirstByPlanIdOrderByEvalSeqDesc(planId)
                .map(AppEvaluation::getAppScore);
    }

    /**
     * プランナー評価（P-21）を保存する。点数は必須。コメントが空白なら EVAL_COMMENTS には足さない。
     * 評価とコメントは1つのまとまり（トランザクション）で保存し、途中で失敗したら両方とも保存しない。
     */
    @Transactional
    public void savePlannerEvaluation(Long userId, Integer score, String comment) {
        validateScore(score);
        boolean hasComment = comment != null && !comment.isBlank();
        if (hasComment) {
            validateComment(comment);
        }
        EvaluationTarget target = requireEvaluable(userId);
        Long planId = target.planId();
        int evalSeq = nextPlannerEvalSeq(planId);
        LocalDate today = LocalDate.now();
        try {
            PlannerEvaluation saved = plannerEvaluationRepository.save(new PlannerEvaluation(
                    target.plannerId(), userId, planId, evalSeq, score, null, today));
            if (hasComment) {
                evalCommentRepository.save(new EvalComment(saved.getEvalId(), comment, LocalDateTime.now()));
            }
        } catch (DataIntegrityViolationException e) {
            // 同じプランの同じ枝番が同時に入ったときは、落とさず「保存されなかった」と伝える
            throw new EvaluationConflictException();
        }
    }

    /** アプリ評価（P-22）を保存する。点数は必須。 */
    @Transactional
    public void saveAppEvaluation(Long userId, Integer score) {
        validateScore(score);
        EvaluationTarget target = requireEvaluable(userId);
        Long planId = target.planId();
        int evalSeq = nextAppEvalSeq(planId);
        try {
            appEvaluationRepository.save(new AppEvaluation(userId, planId, evalSeq, score, LocalDate.now()));
        } catch (DataIntegrityViolationException e) {
            // 同じプランの同じ枝番が同時に入ったときは、落とさず「保存されなかった」と伝える
            throw new EvaluationConflictException();
        }
    }

    /** 点数が1〜5の整数で、選ばれているかを確かめる。 */
    private void validateScore(Integer score) {
        if (score == null) {
            throw new EvaluationInputException(NO_SCORE_MESSAGE);
        }
        if (score < SCORE_MIN || score > SCORE_MAX) {
            throw new EvaluationInputException(SCORE_RANGE_MESSAGE);
        }
    }

    /** コメントが上限（500字）以内かを確かめる。字数はコードポイントで数える。 */
    private void validateComment(String comment) {
        if (comment.codePointCount(0, comment.length()) > MAX_COMMENT_LENGTH) {
            throw new EvaluationInputException(COMMENT_TOO_LONG_MESSAGE);
        }
    }

    /** 評価できるプランを返す。できないときは理由を例外に入れて、何も保存しない。 */
    private EvaluationTarget requireEvaluable(Long userId) {
        EvaluationTarget target = findEvaluationTarget(userId);
        if (!target.isEvaluable()) {
            throw new EvaluationNotAvailableException(target.unavailableReason());
        }
        return target;
    }

    /** プランナー評価の次の枝番（そのプランの最大の枝番＋1。初回は1）。 */
    private int nextPlannerEvalSeq(Long planId) {
        Integer max = plannerEvaluationRepository.findMaxEvalSeqByPlanId(planId);
        return (max == null ? 0 : max) + 1;
    }

    /** アプリ評価の次の枝番（そのプランの最大の枝番＋1。初回は1）。 */
    private int nextAppEvalSeq(Long planId) {
        Integer max = appEvaluationRepository.findMaxEvalSeqByPlanId(planId);
        return (max == null ? 0 : max) + 1;
    }
}
