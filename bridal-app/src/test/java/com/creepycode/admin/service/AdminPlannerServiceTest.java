package com.creepycode.admin.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import com.creepycode.admin.dto.AdminPlannerDetail;
import com.creepycode.admin.dto.PlannerLoadRow;
import com.creepycode.admin.dto.PlannerOverview;
import com.creepycode.admin.dto.PlannerPlanRow;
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
    private static final Long CUSTOMER_X = 100L;
    private static final Long CUSTOMER_Y = 101L;
    private static final Long MISSING_CUSTOMER = 999L;
    private static final LocalDateTime DAY_1 = LocalDateTime.of(2026, 11, 1, 9, 0);
    private static final LocalDateTime DAY_2 = LocalDateTime.of(2026, 11, 2, 9, 0);
    private static final LocalDateTime DAY_3 = LocalDateTime.of(2026, 11, 3, 9, 0);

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

    @Test
    void 詳細は_担当プランだけを_更新日時の新しい順に出し_状態ごとの件数を数える() {
        when(userRepository.findByUserIdAndRoleAndDeletedAtIsNull(PLANNER_A, UserRole.PLANNER))
                .thenReturn(Optional.of(planner(PLANNER_A, "山田 太郎")));
        // 別のプランナーのプラン（PLANNER_B の 13）が混ざっていても、画面には出さない
        when(planRepository.findByPlannerIdOrderByUpdatedAtDesc(PLANNER_A)).thenReturn(List.of(
                customerPlan(12L, PLANNER_A, PlanStatus.CUSTOMER_REVIEWING, CUSTOMER_X, DAY_3, DAY_1),
                customerPlan(10L, PLANNER_A, PlanStatus.PLANNER_PREPARING, CUSTOMER_Y, DAY_2, DAY_1),
                customerPlan(13L, PLANNER_B, PlanStatus.PLANNER_PREPARING, CUSTOMER_X, DAY_2, DAY_1),
                customerPlan(11L, PLANNER_A, PlanStatus.AGREED, CUSTOMER_X, DAY_1, DAY_1)));
        when(userRepository.findAllById(List.of(CUSTOMER_X, CUSTOMER_Y))).thenReturn(List.of(
                customer(CUSTOMER_X, "佐藤 花子", false), customer(CUSTOMER_Y, "鈴木 一郎", false)));

        AdminPlannerDetail detail = service.findDetail(PLANNER_A).orElseThrow();

        assertThat(detail.name()).isEqualTo("山田 太郎");
        assertThat(detail.statusColumns()).isEqualTo(AdminPlannerService.STATUS_COLUMNS);
        assertThat(detail.countOf(PlanStatus.PLANNER_PREPARING)).isEqualTo(1);
        assertThat(detail.countOf(PlanStatus.CUSTOMER_REVIEWING)).isEqualTo(1);
        assertThat(detail.countOf(PlanStatus.AGREED)).isEqualTo(1);
        // 順番は、検索の結果（更新日時の新しい順）のまま。別のプランナーの 13 は外す
        assertThat(detail.plans()).extracting(PlannerPlanRow::planId).containsExactly(12L, 10L, 11L);
        assertThat(detail.plans()).extracting(PlannerPlanRow::customerName)
                .containsExactly("佐藤 花子", "鈴木 一郎", "佐藤 花子");
        assertThat(detail.plans().get(0).status()).isEqualTo(PlanStatus.CUSTOMER_REVIEWING);
        assertThat(detail.plans().get(0).updatedAt()).isEqualTo(DAY_3);
        assertThat(detail.plans().get(0).assignedAt()).isEqualTo(DAY_1);
    }

    @Test
    void 詳細のお客様名は_まとめて1回で引き_見つからないと削除済みは_印を付けて残す() {
        when(userRepository.findByUserIdAndRoleAndDeletedAtIsNull(PLANNER_A, UserRole.PLANNER))
                .thenReturn(Optional.of(planner(PLANNER_A, "山田 太郎")));
        when(planRepository.findByPlannerIdOrderByUpdatedAtDesc(PLANNER_A)).thenReturn(List.of(
                customerPlan(10L, PLANNER_A, PlanStatus.PLANNER_PREPARING, CUSTOMER_Y, DAY_2, DAY_1),
                customerPlan(11L, PLANNER_A, PlanStatus.PLANNER_PREPARING, MISSING_CUSTOMER, DAY_1, DAY_1),
                customerPlan(12L, PLANNER_A, PlanStatus.PLANNER_PREPARING, CUSTOMER_X, DAY_1, DAY_1)));
        // 削除済みの顧客（CUSTOMER_X）と、見つからない顧客（MISSING_CUSTOMER）を含む
        when(userRepository.findAllById(List.of(CUSTOMER_Y, MISSING_CUSTOMER, CUSTOMER_X))).thenReturn(List.of(
                customer(CUSTOMER_Y, "鈴木 一郎", false), customer(CUSTOMER_X, "佐藤 花子", true)));

        AdminPlannerDetail detail = service.findDetail(PLANNER_A).orElseThrow();

        assertThat(detail.plans()).extracting(PlannerPlanRow::customerName)
                .containsExactly("鈴木 一郎", "（不明）", "佐藤 花子（削除済み）");
        // お客様は1回のまとめての検索で引く（1件ずつ引かない）
        verify(userRepository).findAllById(List.of(CUSTOMER_Y, MISSING_CUSTOMER, CUSTOMER_X));
        verify(userRepository, never()).findById(any());
    }

    @Test
    void 担当が0件のプランナーは_一覧が空で_件数は0で_お客様は引かない() {
        when(userRepository.findByUserIdAndRoleAndDeletedAtIsNull(PLANNER_A, UserRole.PLANNER))
                .thenReturn(Optional.of(planner(PLANNER_A, "山田 太郎")));
        when(planRepository.findByPlannerIdOrderByUpdatedAtDesc(PLANNER_A)).thenReturn(List.of());

        AdminPlannerDetail detail = service.findDetail(PLANNER_A).orElseThrow();

        assertThat(detail.plans()).isEmpty();
        for (PlanStatus status : AdminPlannerService.STATUS_COLUMNS) {
            assertThat(detail.countOf(status)).isZero();
        }
        verify(userRepository, never()).findAllById(any());
    }

    @Test
    void プランナーでない_削除済み_存在しないidは_空を返し_担当は検索しない() {
        when(userRepository.findByUserIdAndRoleAndDeletedAtIsNull(PLANNER_A, UserRole.PLANNER))
                .thenReturn(Optional.empty());

        assertThat(service.findDetail(PLANNER_A)).isEmpty();
        assertThat(service.findDetail(null)).isEmpty();

        verify(userRepository).findByUserIdAndRoleAndDeletedAtIsNull(PLANNER_A, UserRole.PLANNER);
        verify(planRepository, never()).findByPlannerIdOrderByUpdatedAtDesc(any());
    }

    private User customer(Long userId, String name, boolean deleted) {
        User user = new User();
        ReflectionTestUtils.setField(user, "userId", userId);
        user.setName(name);
        user.setRole(UserRole.CUSTOMER);
        if (deleted) {
            user.setDeletedAt(DAY_1);
        }
        return user;
    }

    private Plan customerPlan(Long planId, Long plannerId, PlanStatus status, Long userId,
            LocalDateTime updatedAt, LocalDateTime assignedAt) {
        Plan plan = plan(planId, plannerId, status);
        plan.setUserId(userId);
        plan.setUpdatedAt(updatedAt);
        ReflectionTestUtils.setField(plan, "assignedAt", assignedAt);
        return plan;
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
