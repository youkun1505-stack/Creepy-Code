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

import com.creepycode.admin.dto.AdminPlanDetail;
import com.creepycode.auth.entity.User;
import com.creepycode.auth.entity.UserRole;
import com.creepycode.auth.repository.UserRepository;
import com.creepycode.hearing.dto.HearingAnswerItemView;
import com.creepycode.hearing.service.AiChatService;
import com.creepycode.plan.dto.MyPlanView;
import com.creepycode.plan.entity.Plan;
import com.creepycode.plan.entity.PlanOption;
import com.creepycode.plan.entity.PlanStatus;
import com.creepycode.plan.entity.PriceMaster;
import com.creepycode.plan.repository.PlanOptionRepository;
import com.creepycode.plan.repository.PlanRepository;
import com.creepycode.plan.repository.PriceMasterRepository;
import com.creepycode.plan.service.MyPlanService;

/**
 * 管理者用のプラン詳細（F-1・AdminPlanDetailService）のテスト。DB は使わず、Repository と他の Service は偽物にする。
 * 会話の履歴とメールアドレスは、戻り値の型に含まれないことで出さないようにしている。
 */
class AdminPlanDetailServiceTest {

    private static final Long PLAN_ID = 10L;
    private static final Long CUSTOMER_ID = 1L;
    private static final Long PLANNER_ID = 5L;
    private static final LocalDateTime CREATED = LocalDateTime.of(2026, 11, 20, 9, 0);
    private static final LocalDateTime UPDATED = LocalDateTime.of(2026, 12, 1, 10, 0);
    private static final LocalDateTime ASSIGNED = LocalDateTime.of(2026, 11, 30, 9, 0);

    private final PlanRepository planRepository = mock(PlanRepository.class);
    private final UserRepository userRepository = mock(UserRepository.class);
    private final MyPlanService myPlanService = mock(MyPlanService.class);
    private final AiChatService aiChatService = mock(AiChatService.class);
    private final PlanOptionRepository planOptionRepository = mock(PlanOptionRepository.class);
    private final PriceMasterRepository priceMasterRepository = mock(PriceMasterRepository.class);
    private final AdminPlanDetailService service = new AdminPlanDetailService(planRepository, userRepository,
            myPlanService, aiChatService, planOptionRepository, priceMasterRepository);

    @Test
    void 正常_状態と日時と担当と大枠と答えと見積が入り_見積の小計と合計が単価かける数量になる() {
        Plan plan = plan(PLAN_ID, PlanStatus.PLANNER_PREPARING, PLANNER_ID);
        plan.setPlannerPlan("ガーデンでの挙式を中心に組み立てる");
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan));
        when(userRepository.findById(CUSTOMER_ID)).thenReturn(Optional.of(user(CUSTOMER_ID, "テスト 顧客", null)));
        when(userRepository.findById(PLANNER_ID)).thenReturn(Optional.of(user(PLANNER_ID, "テスト プランナー", null)));
        MyPlanView draft = new MyPlanView("担当プランナーが準備中", true, List.of(), List.of(), List.of(), List.of(),
                false, UPDATED);
        when(myPlanService.buildView(plan)).thenReturn(draft);
        List<HearingAnswerItemView> answers = List.of(new HearingAnswerItemView("理想のカップル像", "まだ決まっていない"));
        when(aiChatService.findAnswerItems(CUSTOMER_ID)).thenReturn(answers);
        when(planOptionRepository.findAllByPlanIdOrderByOptionIdAsc(PLAN_ID)).thenReturn(List.of(
                option(PLAN_ID, 100L, 2, 3000),
                option(PLAN_ID, 200L, 1, 1000)));
        when(priceMasterRepository.findAllById(List.of(100L, 200L))).thenReturn(List.of(
                item(100L, "写真撮影", "撮影", false),
                item(200L, "装花", "装飾", false)));

        AdminPlanDetail detail = service.findDetail(PLAN_ID).orElseThrow();

        assertThat(detail.planId()).isEqualTo(PLAN_ID);
        assertThat(detail.statusLabel()).isEqualTo(PlanStatus.PLANNER_PREPARING.getLabel());
        assertThat(detail.createdAt()).isEqualTo(CREATED);
        assertThat(detail.updatedAt()).isEqualTo(UPDATED);
        assertThat(detail.assignedAt()).isEqualTo(ASSIGNED);
        assertThat(detail.customer()).isEqualTo(new AdminPlanDetail.NamedRef(CUSTOMER_ID, "テスト 顧客", true));
        assertThat(detail.planner()).isEqualTo(new AdminPlanDetail.NamedRef(PLANNER_ID, "テスト プランナー", true));
        assertThat(detail.draft()).isEqualTo(draft);
        assertThat(detail.plannerPlan()).isEqualTo("ガーデンでの挙式を中心に組み立てる");
        assertThat(detail.answerItems()).isEqualTo(answers);
        assertThat(detail.options()).containsExactly(
                new AdminPlanDetail.EstimateRow("写真撮影", "撮影", 2, 3000, 6000L),
                new AdminPlanDetail.EstimateRow("装花", "装飾", 1, 1000, 1000L));
        assertThat(detail.total()).isEqualTo(7000L);
    }

    @Test
    void 見つからない_idのときは空を返す() {
        when(planRepository.findById(99L)).thenReturn(Optional.empty());

        assertThat(service.findDetail(99L)).isEmpty();
        verify(myPlanService, never()).buildView(any());
    }

    @Test
    void 担当が未定なら_プランナーは未定でリンクにしない() {
        Plan plan = plan(PLAN_ID, PlanStatus.CUSTOMER_DRAFT_REVIEW, null);
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan));
        when(userRepository.findById(CUSTOMER_ID)).thenReturn(Optional.of(user(CUSTOMER_ID, "テスト 顧客", null)));

        AdminPlanDetail detail = service.findDetail(PLAN_ID).orElseThrow();

        assertThat(detail.planner()).isEqualTo(new AdminPlanDetail.NamedRef(null, "未定", false));
        verify(userRepository, never()).findById(null);
    }

    @Test
    void 削除済みのお客様は_名前に削除済みを付けてリンクにしない() {
        Plan plan = plan(PLAN_ID, PlanStatus.CUSTOMER_DRAFT_REVIEW, null);
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan));
        when(userRepository.findById(CUSTOMER_ID))
                .thenReturn(Optional.of(user(CUSTOMER_ID, "テスト 顧客", LocalDateTime.of(2026, 12, 2, 0, 0))));

        AdminPlanDetail detail = service.findDetail(PLAN_ID).orElseThrow();

        assertThat(detail.customer()).isEqualTo(new AdminPlanDetail.NamedRef(CUSTOMER_ID, "テスト 顧客（削除済み）", false));
    }

    @Test
    void お客様が見つからないときは_不明にしてリンクにしない() {
        Plan plan = plan(PLAN_ID, PlanStatus.CUSTOMER_DRAFT_REVIEW, null);
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan));
        when(userRepository.findById(CUSTOMER_ID)).thenReturn(Optional.empty());

        AdminPlanDetail detail = service.findDetail(PLAN_ID).orElseThrow();

        assertThat(detail.customer()).isEqualTo(new AdminPlanDetail.NamedRef(CUSTOMER_ID, "（不明）", false));
    }

    @Test
    void 見積の行が無いときは_見積は空で合計は0で_料金マスタは引かない() {
        Plan plan = plan(PLAN_ID, PlanStatus.CUSTOMER_DRAFT_REVIEW, null);
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan));
        when(userRepository.findById(CUSTOMER_ID)).thenReturn(Optional.of(user(CUSTOMER_ID, "テスト 顧客", null)));
        when(planOptionRepository.findAllByPlanIdOrderByOptionIdAsc(PLAN_ID)).thenReturn(List.of());

        AdminPlanDetail detail = service.findDetail(PLAN_ID).orElseThrow();

        assertThat(detail.options()).isEmpty();
        assertThat(detail.total()).isZero();
        assertThat(detail.plannerPlan()).isNull();
        verify(priceMasterRepository, never()).findAllById(any());
    }

    @Test
    void 料金マスタが削除済みのアイテムは_削除済みのアイテムと出す() {
        Plan plan = plan(PLAN_ID, PlanStatus.CUSTOMER_DRAFT_REVIEW, null);
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan));
        when(userRepository.findById(CUSTOMER_ID)).thenReturn(Optional.of(user(CUSTOMER_ID, "テスト 顧客", null)));
        when(planOptionRepository.findAllByPlanIdOrderByOptionIdAsc(PLAN_ID)).thenReturn(List.of(
                option(PLAN_ID, 300L, 1, 5000)));
        when(priceMasterRepository.findAllById(List.of(300L))).thenReturn(List.of(
                item(300L, "古い演出", "演出", true)));

        AdminPlanDetail detail = service.findDetail(PLAN_ID).orElseThrow();

        assertThat(detail.options()).containsExactly(
                new AdminPlanDetail.EstimateRow("（削除済みのアイテム）", "", 1, 5000, 5000L));
        assertThat(detail.total()).isEqualTo(5000L);
    }

    private Plan plan(Long planId, PlanStatus status, Long plannerId) {
        Plan plan = new Plan();
        ReflectionTestUtils.setField(plan, "planId", planId);
        plan.setUserId(CUSTOMER_ID);
        plan.setStatus(status);
        plan.setCreatedAt(CREATED);
        plan.setUpdatedAt(UPDATED);
        if (plannerId != null) {
            plan.assign(plannerId, ASSIGNED);
        }
        return plan;
    }

    private User user(Long userId, String name, LocalDateTime deletedAt) {
        User user = new User();
        ReflectionTestUtils.setField(user, "userId", userId);
        user.setName(name);
        user.setRole(userId.equals(PLANNER_ID) ? UserRole.PLANNER : UserRole.CUSTOMER);
        user.setDeletedAt(deletedAt);
        return user;
    }

    private PlanOption option(Long planId, Long itemId, int quantity, int unitPrice) {
        return new PlanOption(planId, itemId, quantity, unitPrice, false);
    }

    private PriceMaster item(Long itemId, String name, String category, boolean deleted) {
        PriceMaster item = new PriceMaster();
        item.setItemId(itemId);
        item.setItemName(name);
        item.setCategory(category);
        item.setBasePrice(0);
        item.setVariable(false);
        item.setDeletedAt(deleted ? LocalDateTime.of(2026, 10, 1, 0, 0) : null);
        return item;
    }
}
