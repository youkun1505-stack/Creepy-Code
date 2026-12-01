package com.creepycode.admin.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import com.creepycode.admin.dto.AdminDashboardSummary;
import com.creepycode.auth.entity.UserRole;
import com.creepycode.auth.repository.UserRepository;
import com.creepycode.evaluation.entity.PlannerEvaluation;
import com.creepycode.evaluation.repository.PlannerEvaluationRepository;
import com.creepycode.plan.entity.PlanStatus;
import com.creepycode.plan.repository.PlanRepository;
import com.creepycode.plan.repository.PriceMasterRepository;

/**
 * 管理者ダッシュボード（P-18）の4つの数字（AdminDashboardService）のテスト。DB は使わず、Repository は偽物にする。
 */
class AdminDashboardServiceTest {

    private final UserRepository userRepository = mock(UserRepository.class);
    private final PlanRepository planRepository = mock(PlanRepository.class);
    private final PriceMasterRepository priceMasterRepository = mock(PriceMasterRepository.class);
    private final PlannerEvaluationRepository plannerEvaluationRepository = mock(PlannerEvaluationRepository.class);
    private final AdminDashboardService service = new AdminDashboardService(
            userRepository, planRepository, priceMasterRepository, plannerEvaluationRepository);

    @Test
    void 会員数_担当未定のプラン数_料金マスタの件数を_それぞれの数える方法の結果で返す() {
        when(userRepository.countByRoleAndDeletedAtIsNull(UserRole.CUSTOMER)).thenReturn(12L);
        when(planRepository.countByStatus(PlanStatus.PLANNER_ASSIGNING)).thenReturn(3L);
        when(priceMasterRepository.countByDeletedAtIsNull()).thenReturn(40L);
        when(plannerEvaluationRepository.findLatestPerPlan()).thenReturn(List.of());

        AdminDashboardSummary summary = service.summarize();

        assertThat(summary.customerCount()).isEqualTo(12L);
        assertThat(summary.unassignedPlanCount()).isEqualTo(3L);
        assertThat(summary.priceMasterCount()).isEqualTo(40L);
    }

    @Test
    void 評価が1件も無いときは_満足度の平均を_まだありません_にする() {
        when(plannerEvaluationRepository.findLatestPerPlan()).thenReturn(List.of());

        assertThat(service.summarize().satisfactionAverage()).isEqualTo("まだありません");
    }

    @Test
    void 満足度の平均は_小数1桁で出す() {
        when(plannerEvaluationRepository.findLatestPerPlan())
                .thenReturn(List.of(evaluation(5), evaluation(4), evaluation(4)));

        assertThat(service.summarize().satisfactionAverage()).isEqualTo("4.3点");
    }

    @Test
    void 満足度の平均が_ちょうど割り切れるときも_小数1桁で出す() {
        when(plannerEvaluationRepository.findLatestPerPlan())
                .thenReturn(List.of(evaluation(5), evaluation(4)));

        assertThat(service.summarize().satisfactionAverage()).isEqualTo("4.5点");
    }

    private PlannerEvaluation evaluation(int score) {
        PlannerEvaluation evaluation = new PlannerEvaluation();
        ReflectionTestUtils.setField(evaluation, "satisfactionScore", score);
        return evaluation;
    }
}
