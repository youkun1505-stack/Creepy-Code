package com.creepycode.admin.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.creepycode.admin.dto.AdminQualityRow;
import com.creepycode.auth.entity.User;
import com.creepycode.auth.entity.UserRole;
import com.creepycode.auth.repository.UserRepository;
import com.creepycode.evaluation.entity.PlannerEvaluation;
import com.creepycode.evaluation.repository.PlannerEvaluationRepository;

/**
 * 管理者のプランナー品質ダッシュボード（P-20）の一覧を作る。
 * 削除されていないプランナー全員を USER_ID の順に、評価の無いプランナーも含めて1行ずつ出す。
 * 満足度の平均は、プランごとの最新の評価（EVAL_SEQ がいちばん大きい行）だけで計算する（再評価で古い点数を混ぜない）。
 * 修正差分数は、AI_DIFF_COUNT の合計（NULL は数えない。全部の評価の行を使う）。
 */
@Service
public class AdminQualityService {

    static final String NO_VALUE_YET = "まだありません";

    private final UserRepository userRepository;
    private final PlannerEvaluationRepository plannerEvaluationRepository;

    public AdminQualityService(UserRepository userRepository, PlannerEvaluationRepository plannerEvaluationRepository) {
        this.userRepository = userRepository;
        this.plannerEvaluationRepository = plannerEvaluationRepository;
    }

    /** プランナー全員の1行を、USER_ID の順に返す。プランナーが1人もいなければ空の一覧。 */
    @Transactional(readOnly = true)
    public List<AdminQualityRow> findRows() {
        List<User> planners = userRepository.findByRoleAndDeletedAtIsNullOrderByUserIdAsc(UserRole.PLANNER);
        if (planners.isEmpty()) {
            return List.of();
        }
        Map<Long, List<PlannerEvaluation>> latestByPlanner =
                groupByPlanner(plannerEvaluationRepository.findLatestPerPlan());
        Map<Long, List<PlannerEvaluation>> allByPlanner =
                groupByPlanner(plannerEvaluationRepository.findAll());
        return planners.stream()
                .map(planner -> toRow(planner,
                        latestByPlanner.getOrDefault(planner.getUserId(), List.of()),
                        allByPlanner.getOrDefault(planner.getUserId(), List.of())))
                .toList();
    }

    /** 評価をプランナーの会員番号ごとに分ける（プランナーの無い行は外す）。 */
    private Map<Long, List<PlannerEvaluation>> groupByPlanner(List<PlannerEvaluation> evaluations) {
        return evaluations.stream()
                .filter(evaluation -> evaluation.getPlannerId() != null)
                .collect(Collectors.groupingBy(PlannerEvaluation::getPlannerId));
    }

    /**
     * 1人のプランナーの1行を作る。
     * latest は、そのプランナーの各プランの最新評価。all は、そのプランナーの全部の評価。
     */
    private AdminQualityRow toRow(User planner, List<PlannerEvaluation> latest, List<PlannerEvaluation> all) {
        int evaluatedPlanCount = (int) latest.stream()
                .map(PlannerEvaluation::getPlanId)
                .filter(Objects::nonNull)
                .distinct()
                .count();
        return new AdminQualityRow(
                planner.getUserId(),
                planner.getName(),
                evaluatedPlanCount,
                satisfactionAverageText(latest),
                aiDiffTotalText(all));
    }

    /** 最新の評価の満足度の平均を、小数1桁＋「点」にする。点数が1件も無ければ「まだありません」。 */
    private String satisfactionAverageText(List<PlannerEvaluation> latest) {
        List<Integer> scores = latest.stream()
                .map(PlannerEvaluation::getSatisfactionScore)
                .filter(Objects::nonNull)
                .toList();
        if (scores.isEmpty()) {
            return NO_VALUE_YET;
        }
        long total = scores.stream().mapToLong(Integer::longValue).sum();
        BigDecimal average = BigDecimal.valueOf(total)
                .divide(BigDecimal.valueOf(scores.size()), 1, RoundingMode.HALF_UP);
        return average.toPlainString() + "点";
    }

    /** 修正差分数の合計を「件」付きにする。NULL を除いて1件も値が無ければ「まだありません」。 */
    private String aiDiffTotalText(List<PlannerEvaluation> all) {
        List<Integer> counts = all.stream()
                .map(PlannerEvaluation::getAiDiffCount)
                .filter(Objects::nonNull)
                .toList();
        if (counts.isEmpty()) {
            return NO_VALUE_YET;
        }
        long total = counts.stream().mapToLong(Integer::longValue).sum();
        return total + "件";
    }
}
