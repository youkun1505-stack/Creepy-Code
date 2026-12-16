package com.creepycode.admin.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import com.creepycode.admin.dto.AssigningPlanRow;
import com.creepycode.admin.dto.PlanAssignDetail;
import com.creepycode.admin.service.AdminPlanAssignService.AssignStatus;
import com.creepycode.auth.entity.User;
import com.creepycode.auth.entity.UserRole;
import com.creepycode.auth.repository.UserRepository;
import com.creepycode.hearing.dto.HearingAnswerItemView;
import com.creepycode.hearing.service.AiChatService;
import com.creepycode.plan.entity.Plan;
import com.creepycode.plan.entity.PlanAssignment;
import com.creepycode.plan.entity.PlanStatus;
import com.creepycode.plan.repository.PlanAssignmentRepository;
import com.creepycode.plan.repository.PlanRepository;
import com.creepycode.plan.service.PlanDraftJson;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * 管理者の担当割り当て（AdminPlanAssignService）のテスト。DB は使わず、Repository は偽物にする。
 * 割り当てたプランが P-15（findByPlannerIdOrderByUpdatedAtDesc）で取れるかは、保存されたプランの
 * plannerId と状態を確かめることで代える（DB を使うテストは無いため）。
 */
class AdminPlanAssignServiceTest {

    private static final Long PLAN_ID = 10L;
    private static final Long PLANNER_ID = 5L;
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 1, 10, 0);
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-01T10:00:00Z"), ZoneOffset.UTC);

    private final PlanRepository planRepository = mock(PlanRepository.class);
    private final PlanAssignmentRepository planAssignmentRepository = mock(PlanAssignmentRepository.class);
    private final UserRepository userRepository = mock(UserRepository.class);
    private final AiChatService aiChatService = mock(AiChatService.class);
    private final AdminPlanAssignService service = new AdminPlanAssignService(
            planRepository, planAssignmentRepository, userRepository, new PlanDraftJson(new ObjectMapper()),
            aiChatService, CLOCK);

    @Test
    void 正常_プランナーアサイン中のプランに割り当てると_担当と状態と日時と履歴が入る() {
        Plan plan = plan(PLAN_ID, PlanStatus.PLANNER_ASSIGNING);
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan));
        when(userRepository.findByUserIdAndRoleAndDeletedAtIsNull(PLANNER_ID, UserRole.PLANNER))
                .thenReturn(Optional.of(planner(PLANNER_ID)));
        when(planRepository.assignPlannerIfAssigning(PLAN_ID, PLANNER_ID,
                PlanStatus.PLANNER_ASSIGNING, PlanStatus.PLANNER_PREPARING, NOW)).thenReturn(1);

        AssignStatus status = service.assign(PLAN_ID, PLANNER_ID);

        assertThat(status).isEqualTo(AssignStatus.ASSIGNED);
        // 保存内容は、条件付き更新に渡した引数で確かめる（担当・状態・割り当て日時・更新日時）
        verify(planRepository).assignPlannerIfAssigning(PLAN_ID, PLANNER_ID,
                PlanStatus.PLANNER_ASSIGNING, PlanStatus.PLANNER_PREPARING, NOW);
        verify(planAssignmentRepository).closeActiveAssignments(PLAN_ID, NOW);
        verify(planAssignmentRepository).save(org.mockito.ArgumentMatchers.argThat(history ->
                PLAN_ID.equals(history.getPlanId())
                        && PLANNER_ID.equals(history.getPlannerId())
                        && NOW.equals(history.getAssignedAt())
                        && history.getUnassignedAt() == null));
    }

    @Test
    void 割り当てる直前に状態が変わっていたら_条件付き更新は0件になり_NOT_ASSIGNINGを返す() {
        Plan plan = plan(PLAN_ID, PlanStatus.PLANNER_ASSIGNING);
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan));
        when(userRepository.findByUserIdAndRoleAndDeletedAtIsNull(PLANNER_ID, UserRole.PLANNER))
                .thenReturn(Optional.of(planner(PLANNER_ID)));
        when(planRepository.assignPlannerIfAssigning(PLAN_ID, PLANNER_ID,
                PlanStatus.PLANNER_ASSIGNING, PlanStatus.PLANNER_PREPARING, NOW)).thenReturn(0);

        AssignStatus status = service.assign(PLAN_ID, PLANNER_ID);

        assertThat(status).isEqualTo(AssignStatus.NOT_ASSIGNING);
        verify(planRepository).assignPlannerIfAssigning(PLAN_ID, PLANNER_ID,
                PlanStatus.PLANNER_ASSIGNING, PlanStatus.PLANNER_PREPARING, NOW);
        verify(planAssignmentRepository, never()).save(any(PlanAssignment.class));
    }

    @Test
    void 状態が_プランナーアサイン中でなければ_割り当てず_理由を返す() {
        Plan plan = plan(PLAN_ID, PlanStatus.CUSTOMER_DRAFT_REVIEW);
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan));

        AssignStatus status = service.assign(PLAN_ID, PLANNER_ID);

        assertThat(status).isEqualTo(AssignStatus.NOT_ASSIGNING);
        assertThat(plan.getPlannerId()).isNull();
        assertThat(plan.getAssignedAt()).isNull();
        assertThat(plan.getStatus()).isEqualTo(PlanStatus.CUSTOMER_DRAFT_REVIEW);
        verify(planRepository, never()).assignPlannerIfAssigning(anyLong(), anyLong(), any(), any(), any());
    }

    @Test
    void プランナーでない人を選んだら_割り当てず_理由を返す() {
        Plan plan = plan(PLAN_ID, PlanStatus.PLANNER_ASSIGNING);
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan));
        when(userRepository.findByUserIdAndRoleAndDeletedAtIsNull(PLANNER_ID, UserRole.PLANNER))
                .thenReturn(Optional.empty());

        AssignStatus status = service.assign(PLAN_ID, PLANNER_ID);

        assertThat(status).isEqualTo(AssignStatus.PLANNER_NOT_FOUND);
        assertThat(plan.getPlannerId()).isNull();
        assertThat(plan.getStatus()).isEqualTo(PlanStatus.PLANNER_ASSIGNING);
        verify(planRepository, never()).assignPlannerIfAssigning(anyLong(), anyLong(), any(), any(), any());
    }

    @Test
    void プランナーが選ばれていなければ_割り当てず_理由を返す() {
        Plan plan = plan(PLAN_ID, PlanStatus.PLANNER_ASSIGNING);
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan));

        AssignStatus status = service.assign(PLAN_ID, null);

        assertThat(status).isEqualTo(AssignStatus.PLANNER_NOT_FOUND);
        assertThat(plan.getStatus()).isEqualTo(PlanStatus.PLANNER_ASSIGNING);
        verify(planRepository, never()).assignPlannerIfAssigning(anyLong(), any(), any(), any(), any());
    }

    @Test
    void プランが無ければ_割り当てず_理由を返す() {
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.empty());

        AssignStatus status = service.assign(PLAN_ID, PLANNER_ID);

        assertThat(status).isEqualTo(AssignStatus.PLAN_NOT_FOUND);
    }

    @Test
    void 詳細は_プランナーごとの担当件数を入れて_読めない大枠は読めないと返す() {
        Plan plan = plan(PLAN_ID, PlanStatus.PLANNER_ASSIGNING);
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan));
        when(userRepository.findByRoleAndDeletedAtIsNullOrderByUserIdAsc(UserRole.PLANNER))
                .thenReturn(List.of(planner(5L), planner(6L)));
        when(planRepository.findByPlannerIdIn(List.of(5L, 6L))).thenReturn(List.of(
                assignedPlan(20L, 5L), assignedPlan(21L, 5L)));

        PlanAssignDetail detail = service.findDetail(PLAN_ID).orElseThrow();

        assertThat(detail.assigning()).isTrue();
        assertThat(detail.readable()).isFalse();
        assertThat(detail.planners())
                .extracting(p -> p.userId() + ":" + p.assignedCount())
                .containsExactly("5:2", "6:0");
    }

    @Test
    void 詳細は_プランが無ければ空を返す() {
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.empty());

        assertThat(service.findDetail(PLAN_ID)).isEmpty();
    }

    @Test
    void 一覧は_お客様の名前をまとめて1回で引き_削除済みと見つからない人を印つきで出す() {
        Plan first = plan(10L, PlanStatus.PLANNER_ASSIGNING);
        first.setUserId(30L);
        Plan second = plan(11L, PlanStatus.PLANNER_ASSIGNING);
        second.setUserId(31L);
        Plan third = plan(12L, PlanStatus.PLANNER_ASSIGNING);
        third.setUserId(32L);
        when(planRepository.findByStatusOrderByUpdatedAtAsc(PlanStatus.PLANNER_ASSIGNING))
                .thenReturn(List.of(first, second, third));
        when(userRepository.findAllById(List.of(30L, 31L, 32L))).thenReturn(List.of(
                customer(30L, "テスト 顧客30", null),
                customer(31L, "テスト 顧客31", LocalDateTime.of(2026, 10, 1, 0, 0))));

        List<AssigningPlanRow> rows = service.findAssigningPlans();

        assertThat(rows).extracting(AssigningPlanRow::customerName)
                .containsExactly("テスト 顧客30", "テスト 顧客31（削除済み）", "（不明）");
        verify(userRepository).findAllById(List.of(30L, 31L, 32L));
        verify(userRepository, never()).findById(anyLong());
    }

    @Test
    void 詳細は_お客様の名前とかんたん質問の答えを入れる() {
        Plan plan = plan(PLAN_ID, PlanStatus.PLANNER_ASSIGNING);
        plan.setUserId(40L);
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan));
        when(userRepository.findAllById(List.of(40L))).thenReturn(List.of(customer(40L, "テスト 顧客40", null)));
        when(aiChatService.findAnswerItems(40L))
                .thenReturn(List.of(new HearingAnswerItemView("理想のカップル像", "穏やか")));

        PlanAssignDetail detail = service.findDetail(PLAN_ID).orElseThrow();

        assertThat(detail.customerName()).isEqualTo("テスト 顧客40");
        assertThat(detail.answerItems()).extracting(HearingAnswerItemView::label).containsExactly("理想のカップル像");
        assertThat(detail.answerItems()).extracting(HearingAnswerItemView::value).containsExactly("穏やか");
    }

    @Test
    void 詳細は_答えが無く_お客様が見つからないときは_空と不明を入れる() {
        Plan plan = plan(PLAN_ID, PlanStatus.PLANNER_ASSIGNING);
        plan.setUserId(41L);
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan));
        when(userRepository.findAllById(List.of(41L))).thenReturn(List.of());
        when(aiChatService.findAnswerItems(41L)).thenReturn(List.of());

        PlanAssignDetail detail = service.findDetail(PLAN_ID).orElseThrow();

        assertThat(detail.customerName()).isEqualTo("（不明）");
        assertThat(detail.answerItems()).isEmpty();
    }

    private Plan plan(Long planId, PlanStatus status) {
        Plan plan = new Plan();
        ReflectionTestUtils.setField(plan, "planId", planId);
        plan.setStatus(status);
        return plan;
    }

    private Plan assignedPlan(Long planId, Long plannerId) {
        Plan plan = plan(planId, PlanStatus.PLANNER_PREPARING);
        plan.assign(plannerId, NOW);
        return plan;
    }

    private User customer(Long userId, String name, LocalDateTime deletedAt) {
        User user = new User();
        ReflectionTestUtils.setField(user, "userId", userId);
        user.setName(name);
        user.setRole(UserRole.CUSTOMER);
        user.setDeletedAt(deletedAt);
        return user;
    }

    private User planner(Long userId) {
        User user = new User();
        ReflectionTestUtils.setField(user, "userId", userId);
        user.setName("テスト プランナー" + userId);
        user.setRole(UserRole.PLANNER);
        return user;
    }
}
