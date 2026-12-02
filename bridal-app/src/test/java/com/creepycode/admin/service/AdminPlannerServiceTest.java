package com.creepycode.admin.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import com.creepycode.admin.dto.PlannerLoadRow;
import com.creepycode.admin.dto.PlannerOverview;
import com.creepycode.auth.entity.User;
import com.creepycode.auth.entity.UserRole;
import com.creepycode.auth.repository.UserRepository;
import com.creepycode.plan.entity.Plan;
import com.creepycode.plan.entity.PlanStatus;
import com.creepycode.plan.repository.PlanRepository;

/**
 * 管理者のプランナー管理（P-23）の一覧（AdminPlannerService）のテスト。DB は使わず、Repository は偽物にする。
 */
class AdminPlannerServiceTest {

    private static final Long PLANNER_A = 5L;
    private static final Long PLANNER_B = 6L;

    private final UserRepository userRepository = mock(UserRepository.class);
    private final PlanRepository planRepository = mock(PlanRepository.class);
    private final AdminPlannerService service = new AdminPlannerService(userRepository, planRepository);

    @Test
    void 担当中は_準備中とお客様確認中の合計で_合意済みを含めず_状態ごとの件数も数える() {
        when(userRepository.findByRoleAndDeletedAtIsNullOrderByUserIdAsc(UserRole.PLANNER))
                .thenReturn(List.of(planner(PLANNER_A, "山田 太郎")));
        when(planRepository.findByPlannerIdIn(List.of(PLANNER_A))).thenReturn(List.of(
                plan(10L, PLANNER_A, PlanStatus.PLANNER_PREPARING),
                plan(11L, PLANNER_A, PlanStatus.PLANNER_PREPARING),
                plan(12L, PLANNER_A, PlanStatus.CUSTOMER_REVIEWING),
                plan(13L, PLANNER_A, PlanStatus.AGREED)));

        PlannerOverview overview = service.findOverview();

        assertThat(overview.rows()).hasSize(1);
        PlannerLoadRow row = overview.rows().get(0);
        assertThat(row.name()).isEqualTo("山田 太郎");
        // 合意済み（13）を含む4件のうち、担当中は準備中2＋お客様確認中1の3件
        assertThat(row.activeCount()).isEqualTo(3);
        assertThat(row.countOf(PlanStatus.PLANNER_PREPARING)).isEqualTo(2);
        assertThat(row.countOf(PlanStatus.CUSTOMER_REVIEWING)).isEqualTo(1);
        assertThat(row.countOf(PlanStatus.AGREED)).isEqualTo(1);
    }

    @Test
    void 担当が0件のプランナーも_合計0で_どの状態も0で出す() {
        when(userRepository.findByRoleAndDeletedAtIsNullOrderByUserIdAsc(UserRole.PLANNER))
                .thenReturn(List.of(planner(PLANNER_A, "山田 太郎"), planner(PLANNER_B, "佐藤 花子")));
        when(planRepository.findByPlannerIdIn(List.of(PLANNER_A, PLANNER_B))).thenReturn(List.of(
                plan(10L, PLANNER_A, PlanStatus.AGREED)));

        PlannerOverview overview = service.findOverview();

        assertThat(overview.rows()).extracting(PlannerLoadRow::name).containsExactly("山田 太郎", "佐藤 花子");
        PlannerLoadRow empty = overview.rows().get(1);
        assertThat(empty.activeCount()).isZero();
        for (PlanStatus status : AdminPlannerService.STATUS_COLUMNS) {
            assertThat(empty.countOf(status)).isZero();
        }
    }

    @Test
    void 表の状態の列は_担当してから来る3つだけで_順番どおり() {
        when(userRepository.findByRoleAndDeletedAtIsNullOrderByUserIdAsc(UserRole.PLANNER)).thenReturn(List.of());

        PlannerOverview overview = service.findOverview();

        assertThat(overview.statusColumns()).containsExactly(
                PlanStatus.PLANNER_PREPARING, PlanStatus.CUSTOMER_REVIEWING, PlanStatus.AGREED);
    }

    @Test
    void プランナーアサイン中の件数は_状態で数えて一覧の上に渡す() {
        when(userRepository.findByRoleAndDeletedAtIsNullOrderByUserIdAsc(UserRole.PLANNER)).thenReturn(List.of());
        when(planRepository.countByStatus(PlanStatus.PLANNER_ASSIGNING)).thenReturn(3L);

        PlannerOverview overview = service.findOverview();

        assertThat(overview.assigningCount()).isEqualTo(3L);
    }

    @Test
    void プランナーが1人もいないときは_担当の検索をせず_空の一覧を返す() {
        when(userRepository.findByRoleAndDeletedAtIsNullOrderByUserIdAsc(UserRole.PLANNER)).thenReturn(List.of());

        PlannerOverview overview = service.findOverview();

        assertThat(overview.rows()).isEmpty();
        verify(planRepository, never()).findByPlannerIdIn(any());
    }

    private User planner(Long userId, String name) {
        User user = new User();
        ReflectionTestUtils.setField(user, "userId", userId);
        user.setName(name);
        user.setRole(UserRole.PLANNER);
        return user;
    }

    private Plan plan(Long planId, Long plannerId, PlanStatus status) {
        Plan plan = new Plan();
        ReflectionTestUtils.setField(plan, "planId", planId);
        ReflectionTestUtils.setField(plan, "plannerId", plannerId);
        plan.setStatus(status);
        return plan;
    }
}
