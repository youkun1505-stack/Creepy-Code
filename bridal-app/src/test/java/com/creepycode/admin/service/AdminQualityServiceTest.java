package com.creepycode.admin.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import com.creepycode.admin.dto.AdminQualityRow;
import com.creepycode.auth.entity.User;
import com.creepycode.auth.entity.UserRole;
import com.creepycode.auth.repository.UserRepository;
import com.creepycode.evaluation.entity.PlannerEvaluation;
import com.creepycode.evaluation.repository.PlannerEvaluationRepository;

/**
 * 管理者のプランナー品質ダッシュボード（P-20）の一覧（AdminQualityService）のテスト。DB は使わず、Repository は偽物にする。
 */
class AdminQualityServiceTest {

    private static final Long PLANNER_A = 5L;
    private static final Long PLANNER_B = 6L;

    private final UserRepository userRepository = mock(UserRepository.class);
    private final PlannerEvaluationRepository plannerEvaluationRepository = mock(PlannerEvaluationRepository.class);
    private final AdminQualityService service = new AdminQualityService(userRepository, plannerEvaluationRepository);

    @Test
    void 評価の無いプランナーも_評価したプラン数0と_まだありませんの行で出る() {
        when(userRepository.findByRoleAndDeletedAtIsNullOrderByUserIdAsc(UserRole.PLANNER))
                .thenReturn(List.of(planner(PLANNER_A, "山田 太郎")));

        List<AdminQualityRow> rows = service.findRows();

        assertThat(rows).containsExactly(
                new AdminQualityRow(PLANNER_A, "山田 太郎", 0, "まだありません", "まだありません"));
    }

    @Test
    void 再評価があるプランは_満足度の平均に最新の評価だけを使い_修正差分数は全部の行を合計する() {
        when(userRepository.findByRoleAndDeletedAtIsNullOrderByUserIdAsc(UserRole.PLANNER))
                .thenReturn(List.of(planner(PLANNER_A, "山田 太郎")));
        PlannerEvaluation firstEvaluation = evaluation(PLANNER_A, 10L, 1, 2, 3);
        PlannerEvaluation reEvaluation = evaluation(PLANNER_A, 10L, 2, 5, null);
        when(plannerEvaluationRepository.findLatestPerPlan()).thenReturn(List.of(reEvaluation));
        when(plannerEvaluationRepository.findAll()).thenReturn(List.of(firstEvaluation, reEvaluation));

        List<AdminQualityRow> rows = service.findRows();

        assertThat(rows).containsExactly(new AdminQualityRow(PLANNER_A, "山田 太郎", 1, "5.0点", "3件"));
    }

    @Test
    void 修正差分数のNULLは数えず_値が1件も無いプランナーは_まだありませんにする() {
        when(userRepository.findByRoleAndDeletedAtIsNullOrderByUserIdAsc(UserRole.PLANNER))
                .thenReturn(List.of(planner(PLANNER_A, "山田 太郎"), planner(PLANNER_B, "佐藤 花子")));
        PlannerEvaluation aWithNull = evaluation(PLANNER_A, 10L, 1, 4, null);
        PlannerEvaluation aWithValue = evaluation(PLANNER_A, 11L, 1, 3, 2);
        PlannerEvaluation bWithNull = evaluation(PLANNER_B, 12L, 1, 5, null);
        when(plannerEvaluationRepository.findLatestPerPlan())
                .thenReturn(List.of(aWithNull, aWithValue, bWithNull));
        when(plannerEvaluationRepository.findAll())
                .thenReturn(List.of(aWithNull, aWithValue, bWithNull));

        List<AdminQualityRow> rows = service.findRows();

        assertThat(rows).containsExactly(
                new AdminQualityRow(PLANNER_A, "山田 太郎", 2, "3.5点", "2件"),
                new AdminQualityRow(PLANNER_B, "佐藤 花子", 1, "5.0点", "まだありません"));
    }

    @Test
    void 複数のプランナーは_会員番号の順に_それぞれの評価だけで数える() {
        when(userRepository.findByRoleAndDeletedAtIsNullOrderByUserIdAsc(UserRole.PLANNER))
                .thenReturn(List.of(planner(PLANNER_A, "山田 太郎"), planner(PLANNER_B, "佐藤 花子")));
        PlannerEvaluation aFirst = evaluation(PLANNER_A, 10L, 1, 4, 1);
        PlannerEvaluation aSecond = evaluation(PLANNER_A, 11L, 1, 5, 2);
        PlannerEvaluation notPlanner = evaluation(99L, 13L, 1, 1, 100);
        when(plannerEvaluationRepository.findLatestPerPlan())
                .thenReturn(List.of(aFirst, aSecond, notPlanner));
        when(plannerEvaluationRepository.findAll())
                .thenReturn(List.of(aFirst, aSecond, notPlanner));

        List<AdminQualityRow> rows = service.findRows();

        assertThat(rows).containsExactly(
                new AdminQualityRow(PLANNER_A, "山田 太郎", 2, "4.5点", "3件"),
                new AdminQualityRow(PLANNER_B, "佐藤 花子", 0, "まだありません", "まだありません"));
    }

    @Test
    void プランナーが1人もいないときは_空の一覧を返す() {
        when(userRepository.findByRoleAndDeletedAtIsNullOrderByUserIdAsc(UserRole.PLANNER)).thenReturn(List.of());

        assertThat(service.findRows()).isEmpty();
    }

    private User planner(Long userId, String name) {
        User user = new User();
        ReflectionTestUtils.setField(user, "userId", userId);
        user.setName(name);
        user.setRole(UserRole.PLANNER);
        return user;
    }

    private PlannerEvaluation evaluation(Long plannerId, Long planId, int evalSeq, Integer score, Integer aiDiff) {
        PlannerEvaluation evaluation = new PlannerEvaluation();
        ReflectionTestUtils.setField(evaluation, "plannerId", plannerId);
        ReflectionTestUtils.setField(evaluation, "planId", planId);
        ReflectionTestUtils.setField(evaluation, "evalSeq", evalSeq);
        ReflectionTestUtils.setField(evaluation, "satisfactionScore", score);
        ReflectionTestUtils.setField(evaluation, "aiDiffCount", aiDiff);
        return evaluation;
    }
}
