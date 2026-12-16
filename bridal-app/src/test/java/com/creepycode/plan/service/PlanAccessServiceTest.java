package com.creepycode.plan.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import com.creepycode.auth.entity.User;
import com.creepycode.auth.entity.UserRole;
import com.creepycode.auth.repository.UserRepository;
import com.creepycode.plan.entity.Plan;
import com.creepycode.plan.repository.PlanRepository;

/**
 * プランを見てよい人（顧客本人・今の担当プランナー）の共通確かめ（PlanAccessService）のテスト。
 */
class PlanAccessServiceTest {

    private static final Long CUSTOMER_ID = 1L;
    private static final Long OTHER_CUSTOMER_ID = 2L;
    private static final Long PLANNER_ID = 10L;
    private static final Long OTHER_PLANNER_ID = 11L;
    private static final Long DELETED_PLANNER_ID = 12L;
    private static final Long PLAN_ID = 100L;
    private static final Long OTHER_PLAN_ID = 200L;

    private final PlanRepository planRepository = mock(PlanRepository.class);
    private final UserRepository userRepository = mock(UserRepository.class);
    private final PlanAccessService service = new PlanAccessService(planRepository, userRepository);

    @Test
    void 顧客本人は_自分の最新プランと指定プランを読める() {
        Plan plan = plan(PLAN_ID, CUSTOMER_ID, PLANNER_ID);
        when(userRepository.findByUserIdAndRoleAndDeletedAtIsNull(CUSTOMER_ID, UserRole.CUSTOMER))
                .thenReturn(Optional.of(user(CUSTOMER_ID, UserRole.CUSTOMER)));
        when(planRepository.findFirstByUserIdOrderByCreatedAtDesc(CUSTOMER_ID)).thenReturn(Optional.of(plan));
        when(planRepository.findByPlanIdAndUserId(PLAN_ID, CUSTOMER_ID)).thenReturn(Optional.of(plan));

        assertThat(service.findCustomerLatestPlan(CUSTOMER_ID)).contains(plan);
        assertThat(service.requireCustomerLatestPlan(CUSTOMER_ID)).isSameAs(plan);
        assertThat(service.requireCustomerPlan(CUSTOMER_ID, PLAN_ID)).isSameAs(plan);
    }

    @Test
    void 顧客が他人のプランIDを指定すると_PlanNotFoundExceptionになる() {
        when(userRepository.findByUserIdAndRoleAndDeletedAtIsNull(CUSTOMER_ID, UserRole.CUSTOMER))
                .thenReturn(Optional.of(user(CUSTOMER_ID, UserRole.CUSTOMER)));
        when(planRepository.findByPlanIdAndUserId(OTHER_PLAN_ID, CUSTOMER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.requireCustomerPlan(CUSTOMER_ID, OTHER_PLAN_ID))
                .isInstanceOf(PlanNotFoundException.class);
        assertThatThrownBy(() -> service.requireCustomerPlan(CUSTOMER_ID, null))
                .isInstanceOf(PlanNotFoundException.class);
        assertThat(OTHER_CUSTOMER_ID).isNotEqualTo(CUSTOMER_ID);
    }

    @Test
    void 削除された顧客や顧客以外の役割では_プランを読めない() {
        when(userRepository.findByUserIdAndRoleAndDeletedAtIsNull(CUSTOMER_ID, UserRole.CUSTOMER))
                .thenReturn(Optional.empty());

        assertThat(service.findCustomerLatestPlan(CUSTOMER_ID)).isEmpty();
        assertThat(service.findCustomerLatestPlan(null)).isEmpty();
        assertThatThrownBy(() -> service.requireCustomerLatestPlan(CUSTOMER_ID))
                .isInstanceOf(PlanNotFoundException.class);
        assertThatThrownBy(() -> service.requireCustomerPlan(CUSTOMER_ID, PLAN_ID))
                .isInstanceOf(PlanNotFoundException.class);
        verify(planRepository, never()).findFirstByUserIdOrderByCreatedAtDesc(anyLong());
        verify(planRepository, never()).findByPlanIdAndUserId(anyLong(), anyLong());
    }

    @Test
    void 今の担当プランナーは_担当プランを読める() {
        Plan plan = plan(PLAN_ID, CUSTOMER_ID, PLANNER_ID);
        when(userRepository.findByUserIdAndRoleAndDeletedAtIsNull(PLANNER_ID, UserRole.PLANNER))
                .thenReturn(Optional.of(user(PLANNER_ID, UserRole.PLANNER)));
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan));
        when(planRepository.findByPlannerIdOrderByUpdatedAtDesc(PLANNER_ID)).thenReturn(List.of(plan));

        assertThat(service.requireAssignedPlan(PLANNER_ID, PLAN_ID)).isSameAs(plan);
        assertThat(service.findAssignedPlans(PLANNER_ID)).containsExactly(plan);
    }

    @Test
    void 担当でないプランナーと担当未定のプランは_PlanNotFoundExceptionになる() {
        Plan assignedToOther = plan(PLAN_ID, CUSTOMER_ID, OTHER_PLANNER_ID);
        Plan unassigned = plan(OTHER_PLAN_ID, CUSTOMER_ID, null);
        when(userRepository.findByUserIdAndRoleAndDeletedAtIsNull(PLANNER_ID, UserRole.PLANNER))
                .thenReturn(Optional.of(user(PLANNER_ID, UserRole.PLANNER)));
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(assignedToOther));
        when(planRepository.findById(OTHER_PLAN_ID)).thenReturn(Optional.of(unassigned));

        assertThatThrownBy(() -> service.requireAssignedPlan(PLANNER_ID, PLAN_ID))
                .isInstanceOf(PlanNotFoundException.class);
        assertThatThrownBy(() -> service.requireAssignedPlan(PLANNER_ID, OTHER_PLAN_ID))
                .isInstanceOf(PlanNotFoundException.class);
        assertThatThrownBy(() -> service.requireAssignedPlan(PLANNER_ID, 999L))
                .isInstanceOf(PlanNotFoundException.class);
    }

    @Test
    void 担当が交代したあとの元の担当プランナーは_読めない() {
        Plan reassigned = plan(PLAN_ID, CUSTOMER_ID, OTHER_PLANNER_ID);
        when(userRepository.findByUserIdAndRoleAndDeletedAtIsNull(PLANNER_ID, UserRole.PLANNER))
                .thenReturn(Optional.of(user(PLANNER_ID, UserRole.PLANNER)));
        when(userRepository.findByUserIdAndRoleAndDeletedAtIsNull(OTHER_PLANNER_ID, UserRole.PLANNER))
                .thenReturn(Optional.of(user(OTHER_PLANNER_ID, UserRole.PLANNER)));
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(reassigned));

        assertThatThrownBy(() -> service.requireAssignedPlan(PLANNER_ID, PLAN_ID))
                .isInstanceOf(PlanNotFoundException.class);
        assertThat(service.requireAssignedPlan(OTHER_PLANNER_ID, PLAN_ID)).isSameAs(reassigned);
    }

    @Test
    void 削除されたプランナーやプランナー以外の役割は_PLANNER_IDが一致しても読めない() {
        Plan plan = plan(PLAN_ID, CUSTOMER_ID, DELETED_PLANNER_ID);
        when(userRepository.findByUserIdAndRoleAndDeletedAtIsNull(DELETED_PLANNER_ID, UserRole.PLANNER))
                .thenReturn(Optional.empty());
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan));

        assertThatThrownBy(() -> service.requireAssignedPlan(DELETED_PLANNER_ID, PLAN_ID))
                .isInstanceOf(PlanNotFoundException.class);
        assertThat(service.findAssignedPlans(DELETED_PLANNER_ID)).isEmpty();
        verify(planRepository, never()).findById(anyLong());
        verify(planRepository, never()).findByPlannerIdOrderByUpdatedAtDesc(anyLong());
    }

    private Plan plan(Long planId, Long userId, Long plannerId) {
        Plan plan = new Plan();
        ReflectionTestUtils.setField(plan, "planId", planId);
        plan.setUserId(userId);
        plan.setPlannerId(plannerId);
        return plan;
    }

    private User user(Long userId, UserRole role) {
        User user = new User();
        ReflectionTestUtils.setField(user, "userId", userId);
        user.setRole(role);
        return user;
    }
}
