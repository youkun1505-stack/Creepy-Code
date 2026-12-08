package com.creepycode.plan.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.creepycode.auth.entity.User;
import com.creepycode.auth.repository.UserRepository;
import com.creepycode.hearing.dto.HearingAnswerItemView;
import com.creepycode.hearing.entity.AiChatMessage;
import com.creepycode.hearing.service.AiChatService;
import com.creepycode.plan.dto.MyPlanView;
import com.creepycode.plan.dto.PlannerChatMessageView;
import com.creepycode.plan.dto.PlannerPlanDetail;
import com.creepycode.plan.entity.Plan;
import com.creepycode.plan.entity.PlanStatus;
import com.creepycode.plan.repository.PlanRepository;

/**
 * プランナー用のプラン詳細（P-16）の Service のテスト。DB は使わず、Repository と MyPlanService は偽物にする。
 */
@ExtendWith(MockitoExtension.class)
class PlannerPlanDetailServiceTest {

    private static final Long PLANNER_ID = 2L;
    private static final Long OTHER_PLANNER_ID = 9L;
    private static final Long PLAN_ID = 10L;
    private static final Long CUSTOMER_ID = 1L;
    private static final LocalDateTime UPDATED_AT = LocalDateTime.of(2026, 10, 30, 10, 0);

    @Mock
    private PlanRepository planRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private MyPlanService myPlanService;

    @Mock
    private AiChatService aiChatService;

    @Mock
    private SimilarCaseService similarCaseService;

    @InjectMocks
    private PlannerPlanDetailService service;

    private Plan plan;
    private MyPlanView view;

    @BeforeEach
    void setUp() {
        plan = new Plan();
        plan.setPlanId(PLAN_ID);
        plan.setUserId(CUSTOMER_ID);
        plan.setPlannerId(PLANNER_ID);
        plan.setStatus(PlanStatus.CUSTOMER_DRAFT_REVIEW);
        plan.setUpdatedAt(UPDATED_AT);

        view = new MyPlanView("AI提案確認中", true, List.of(), List.of(), List.of(), List.of(), false, UPDATED_AT);
    }

    private void givenCustomer(String name, LocalDateTime deletedAt) {
        User user = new User();
        user.setName(name);
        user.setDeletedAt(deletedAt);
        when(userRepository.findById(CUSTOMER_ID)).thenReturn(Optional.of(user));
    }

    @Test
    void 担当のプランは_お客様の名前とステータスと更新日時と大枠を返す() {
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan));
        givenCustomer("山田 花子", null);
        when(myPlanService.buildView(plan)).thenReturn(view);

        PlannerPlanDetail detail = service.findDetail(PLANNER_ID, PLAN_ID);

        assertThat(detail.planId()).isEqualTo(PLAN_ID);
        assertThat(detail.customerName()).isEqualTo("山田 花子");
        assertThat(detail.statusLabel()).isEqualTo("AI提案確認中");
        assertThat(detail.updatedAt()).isEqualTo(UPDATED_AT);
        assertThat(detail.draft()).isEqualTo(view);
    }

    @Test
    void お客様が見つからないときは_名前を_不明_にする() {
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan));
        when(userRepository.findById(CUSTOMER_ID)).thenReturn(Optional.empty());
        when(myPlanService.buildView(plan)).thenReturn(view);

        assertThat(service.findDetail(PLANNER_ID, PLAN_ID).customerName()).isEqualTo("（不明）");
    }

    @Test
    void 削除済みのお客様は_名前を_不明_にする() {
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan));
        givenCustomer("山田 花子", LocalDateTime.of(2026, 9, 1, 0, 0));
        when(myPlanService.buildView(plan)).thenReturn(view);

        assertThat(service.findDetail(PLANNER_ID, PLAN_ID).customerName()).isEqualTo("（不明）");
    }

    @Test
    void 担当外のプランは_404の例外にして_中身を読まない() {
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan));

        assertThatThrownBy(() -> service.findDetail(OTHER_PLANNER_ID, PLAN_ID))
                .isInstanceOf(PlanNotFoundException.class);
        verify(myPlanService, never()).buildView(any());
        verify(userRepository, never()).findById(any());
    }

    @Test
    void 存在しないプランは_404の例外にする() {
        when(planRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.findDetail(PLANNER_ID, 99L))
                .isInstanceOf(PlanNotFoundException.class);
        verify(myPlanService, never()).buildView(any());
    }

    @Test
    void 担当未定のプランは_plannerIdがnullでも_404の例外にする() {
        plan.setPlannerId(null);
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan));

        assertThatThrownBy(() -> service.findDetail(PLANNER_ID, PLAN_ID))
                .isInstanceOf(PlanNotFoundException.class);
        verify(myPlanService, never()).buildView(any());
    }

    @Test
    void ログイン番号か_プラン番号が無いときは_404の例外にする() {
        assertThatThrownBy(() -> service.findDetail(null, PLAN_ID))
                .isInstanceOf(PlanNotFoundException.class);
        assertThatThrownBy(() -> service.findDetail(PLANNER_ID, null))
                .isInstanceOf(PlanNotFoundException.class);
        verify(planRepository, never()).findById(any());
    }

    @Test
    void 担当のプランは_そのお客様のかんたん質問の答えを読んで返す() {
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan));
        givenCustomer("山田 花子", null);
        when(myPlanService.buildView(plan)).thenReturn(view);
        List<HearingAnswerItemView> answers = List.of(
                new HearingAnswerItemView("理想のカップル像", "ナチュラル（やさしい雰囲気）"),
                new HearingAnswerItemView("好きな雰囲気", "「ナチュラル」が好きなようです", List.of("なかでも「和」寄りです")));
        when(aiChatService.findAnswerItems(CUSTOMER_ID)).thenReturn(answers);

        PlannerPlanDetail detail = service.findDetail(PLANNER_ID, PLAN_ID);

        assertThat(detail.answerItems()).containsExactlyElementsOf(answers);
        verify(aiChatService).findAnswerItems(CUSTOMER_ID);
    }

    @Test
    void 回答が無いときは_回答の一覧は空になる() {
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan));
        givenCustomer("山田 花子", null);
        when(myPlanService.buildView(plan)).thenReturn(view);
        when(aiChatService.findAnswerItems(CUSTOMER_ID)).thenReturn(List.of());

        assertThat(service.findDetail(PLANNER_ID, PLAN_ID).answerItems()).isEmpty();
    }

    @Test
    void 担当外のプランは_かんたん質問の答えも読まない() {
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan));

        assertThatThrownBy(() -> service.findDetail(OTHER_PLANNER_ID, PLAN_ID))
                .isInstanceOf(PlanNotFoundException.class);
        verify(aiChatService, never()).findAnswerItems(any());
    }

    @Test
    void 担当のプランは_そのお客様の会話を古い順に_お客様とAIの表示名で返す() {
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan));
        givenCustomer("山田 花子", null);
        when(myPlanService.buildView(plan)).thenReturn(view);
        LocalDateTime first = LocalDateTime.of(2026, 10, 1, 9, 0);
        LocalDateTime second = LocalDateTime.of(2026, 10, 1, 9, 1);
        when(aiChatService.findHistory(CUSTOMER_ID)).thenReturn(List.of(
                chat(AiChatMessage.ROLE_USER, "式場の雰囲気を知りたいです", first),
                chat(AiChatMessage.ROLE_AI, "ナチュラルな式場が合いそうです", second)));

        PlannerPlanDetail detail = service.findDetail(PLANNER_ID, PLAN_ID);

        assertThat(detail.messages()).containsExactly(
                new PlannerChatMessageView("お客様", first, "式場の雰囲気を知りたいです"),
                new PlannerChatMessageView("AI", second, "ナチュラルな式場が合いそうです"));
        verify(aiChatService).findHistory(CUSTOMER_ID);
    }

    @Test
    void 発言が無いときは_会話の一覧は空になる() {
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan));
        givenCustomer("山田 花子", null);
        when(myPlanService.buildView(plan)).thenReturn(view);
        when(aiChatService.findHistory(CUSTOMER_ID)).thenReturn(List.of());

        assertThat(service.findDetail(PLANNER_ID, PLAN_ID).messages()).isEmpty();
    }

    @Test
    void 担当外のプランは_会話履歴も読まない() {
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan));

        assertThatThrownBy(() -> service.findDetail(OTHER_PLANNER_ID, PLAN_ID))
                .isInstanceOf(PlanNotFoundException.class);
        verify(aiChatService, never()).findHistory(any());
    }

    private AiChatMessage chat(String role, String content, LocalDateTime createdAt) {
        AiChatMessage message = new AiChatMessage();
        message.setUserId(CUSTOMER_ID);
        message.setRole(role);
        message.setContent(content);
        message.setCreatedAt(createdAt);
        return message;
    }
}
