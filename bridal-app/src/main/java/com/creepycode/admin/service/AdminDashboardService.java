package com.creepycode.admin.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.creepycode.admin.dto.AdminDashboardSummary;
import com.creepycode.auth.entity.UserRole;
import com.creepycode.auth.repository.UserRepository;
import com.creepycode.evaluation.entity.PlannerEvaluation;
import com.creepycode.evaluation.repository.PlannerEvaluationRepository;
import com.creepycode.plan.entity.PlanStatus;
import com.creepycode.plan.repository.PlanRepository;
import com.creepycode.plan.repository.PriceMasterRepository;

/**
 * 管理者ダッシュボード（P-18）に出す4つの数字を、まとめて作る。
 * 数えるのは既存の Repository に足した方法だけを使い、ここでは DB の定義を変えない。
 */
@Service
public class AdminDashboardService {

    private static final String NO_EVALUATION_YET = "まだありません";

    private final UserRepository userRepository;
    private final PlanRepository planRepository;
    private final PriceMasterRepository priceMasterRepository;
    private final PlannerEvaluationRepository plannerEvaluationRepository;

    public AdminDashboardService(UserRepository userRepository, PlanRepository planRepository,
            PriceMasterRepository priceMasterRepository, PlannerEvaluationRepository plannerEvaluationRepository) {
        this.userRepository = userRepository;
        this.planRepository = planRepository;
        this.priceMasterRepository = priceMasterRepository;
        this.plannerEvaluationRepository = plannerEvaluationRepository;
    }

    /** 4つの数字を作って返す。 */
    @Transactional(readOnly = true)
    public AdminDashboardSummary summarize() {
        return new AdminDashboardSummary(
                userRepository.countByRoleAndDeletedAtIsNull(UserRole.CUSTOMER),
                planRepository.countByStatus(PlanStatus.PLANNER_ASSIGNING),
                priceMasterRepository.countByDeletedAtIsNull(),
                satisfactionAverageText());
    }

    /**
     * 満足度の平均を、小数1桁の表示文字にする。
     * 評価の取り出しで、プランごとに EVAL_SEQ がいちばん大きい評価だけを受け取っている（再評価は新しい方で数える。メンバーの決定）。
     * 評価が1件も無いときは「まだありません」にする。
     */
    private String satisfactionAverageText() {
        List<PlannerEvaluation> latest = plannerEvaluationRepository.findLatestPerPlan();
        if (latest.isEmpty()) {
            return NO_EVALUATION_YET;
        }
        long total = latest.stream()
                .mapToLong(evaluation -> evaluation.getSatisfactionScore())
                .sum();
        BigDecimal average = BigDecimal.valueOf(total)
                .divide(BigDecimal.valueOf(latest.size()), 1, RoundingMode.HALF_UP);
        return average.toPlainString() + "点";
    }
}
