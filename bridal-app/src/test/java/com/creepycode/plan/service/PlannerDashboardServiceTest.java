package com.creepycode.plan.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.lang.reflect.Method;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import com.creepycode.auth.entity.User;
import com.creepycode.auth.repository.UserRepository;
import com.creepycode.plan.dto.PlannerPlanRow;
import com.creepycode.plan.entity.Plan;
import com.creepycode.plan.entity.PlanStatus;
import com.creepycode.plan.repository.PlanRepository;

/**
 * プランナーダッシュボード（P-15）の一覧（PlannerDashboardService）のテスト。DB は使わず、Repository は偽物にする。
 */
class PlannerDashboardServiceTest {

    private static final Long PLANNER_ID = 5L;

    private final PlanRepository planRepository = mock(PlanRepository.class);
    private final UserRepository userRepository = mock(UserRepository.class);
    private final PlannerDashboardService service = new PlannerDashboardService(planRepository, userRepository);

    @Test
    void 担当プランを_お客様の名前とステータスの表示名と更新日時にして返す() throws Exception {
        Plan plan = plan(10L, 1L, PlanStatus.PLANNER_PREPARING, LocalDateTime.of(2026, 11, 20, 9, 0));
        when(planRepository.findByPlannerIdOrderByUpdatedAtDesc(PLANNER_ID)).thenReturn(List.of(plan));
        when(userRepository.findById(1L)).thenReturn(Optional.of(customer(1L, "山田 花子", null)));

        List<PlannerPlanRow> rows = service.findPlans(PLANNER_ID);

        assertThat(rows).containsExactly(
                new PlannerPlanRow(10L, "山田 花子", "担当プランナーが準備中", LocalDateTime.of(2026, 11, 20, 9, 0)));
    }

    @Test
    void 担当プランの順は_リポジトリが返した更新日時の新しい順のまま() {
        Plan newer = plan(10L, 1L, PlanStatus.CUSTOMER_REVIEWING, LocalDateTime.of(2026, 11, 22, 8, 0));
        Plan older = plan(11L, 2L, PlanStatus.AGREED, LocalDateTime.of(2026, 11, 1, 8, 0));
        when(planRepository.findByPlannerIdOrderByUpdatedAtDesc(PLANNER_ID)).thenReturn(List.of(newer, older));
        when(userRepository.findById(1L)).thenReturn(Optional.of(customer(1L, "佐藤", null)));
        when(userRepository.findById(2L)).thenReturn(Optional.of(customer(2L, "鈴木", null)));

        List<PlannerPlanRow> rows = service.findPlans(PLANNER_ID);

        assertThat(rows).extracting(PlannerPlanRow::customerName).containsExactly("佐藤", "鈴木");
        assertThat(rows).extracting(PlannerPlanRow::updatedAt)
                .containsExactly(LocalDateTime.of(2026, 11, 22, 8, 0), LocalDateTime.of(2026, 11, 1, 8, 0));
    }

    @Test
    void 担当プランが無いときは_空の一覧を返す() {
        when(planRepository.findByPlannerIdOrderByUpdatedAtDesc(PLANNER_ID)).thenReturn(List.of());

        assertThat(service.findPlans(PLANNER_ID)).isEmpty();
    }

    @Test
    void お客様が見つからないとき_削除済みのとき_例外にせず_名前を不明にして一覧に残す() {
        Plan missing = plan(10L, 1L, PlanStatus.PLANNER_PREPARING, LocalDateTime.of(2026, 11, 20, 9, 0));
        Plan deleted = plan(11L, 2L, PlanStatus.AGREED, LocalDateTime.of(2026, 11, 19, 9, 0));
        when(planRepository.findByPlannerIdOrderByUpdatedAtDesc(PLANNER_ID)).thenReturn(List.of(missing, deleted));
        when(userRepository.findById(1L)).thenReturn(Optional.empty());
        when(userRepository.findById(2L)).thenReturn(Optional.of(customer(2L, "削除された人", LocalDateTime.of(2026, 11, 1, 0, 0))));

        List<PlannerPlanRow> rows = service.findPlans(PLANNER_ID);

        assertThat(rows).extracting(PlannerPlanRow::customerName).containsExactly("（不明）", "（不明）");
        assertThat(rows).extracting(PlannerPlanRow::statusLabel).containsExactly("担当プランナーが準備中", "合意済み");
    }

    @Test
    void 担当プランナーの_更新日時の新しい順で取り出すメソッドがある() throws Exception {
        Method method = PlanRepository.class.getMethod("findByPlannerIdOrderByUpdatedAtDesc", Long.class);

        assertThat(method.getReturnType()).isEqualTo(List.class);
    }

    @Test
    void 担当プランの行には_チャットへのリンクに使うプランIDが入る() {
        Plan plan = plan(10L, 1L, PlanStatus.PLANNER_PREPARING, LocalDateTime.of(2026, 11, 20, 9, 0));
        when(planRepository.findByPlannerIdOrderByUpdatedAtDesc(PLANNER_ID)).thenReturn(List.of(plan));
        when(userRepository.findById(1L)).thenReturn(Optional.of(customer(1L, "山田 花子", null)));

        List<PlannerPlanRow> rows = service.findPlans(PLANNER_ID);

        assertThat(rows).extracting(PlannerPlanRow::planId).containsExactly(10L);
    }

    private Plan plan(Long planId, Long userId, PlanStatus status, LocalDateTime updatedAt) {
        Plan plan = new Plan();
        ReflectionTestUtils.setField(plan, "planId", planId);
        ReflectionTestUtils.setField(plan, "plannerId", PLANNER_ID);
        plan.setUserId(userId);
        plan.setStatus(status);
        plan.setUpdatedAt(updatedAt);
        return plan;
    }

    private User customer(Long userId, String name, LocalDateTime deletedAt) {
        User user = new User();
        ReflectionTestUtils.setField(user, "userId", userId);
        user.setName(name);
        user.setDeletedAt(deletedAt);
        return user;
    }
}
