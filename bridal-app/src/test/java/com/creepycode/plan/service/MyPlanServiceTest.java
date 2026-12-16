package com.creepycode.plan.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.test.util.ReflectionTestUtils;

import com.creepycode.auth.entity.User;
import com.creepycode.auth.entity.UserRole;
import com.creepycode.auth.repository.UserRepository;

import com.creepycode.common.ai.DummyAiClient;
import com.creepycode.hearing.entity.OnboardingAnswer;
import com.creepycode.hearing.repository.OnboardingAnswerRepository;
import com.creepycode.plan.dto.MyPlanView;
import com.creepycode.plan.entity.Plan;
import com.creepycode.plan.entity.PlanStatus;
import com.creepycode.plan.repository.PlanRepository;
import com.creepycode.plan.service.MyPlanService.SendResult;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * マイプランに出す中身（MyPlanService）のテスト。DB は使わず、Repository は偽物にする。
 */
class MyPlanServiceTest {

    private static final Long USER_ID = 1L;

    private final PlanRepository planRepository = mock(PlanRepository.class);
    private final UserRepository userRepository = mock(UserRepository.class);
    private final PlanAccessService planAccessService = new PlanAccessService(planRepository, userRepository);
    private final OnboardingAnswerRepository answerRepository = mock(OnboardingAnswerRepository.class);
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final PlanDraftJson draftJson = new PlanDraftJson(objectMapper);
    private final PlanUserLock userLock = new PlanUserLock();
    private final MyPlanService service = new MyPlanService(planAccessService, planRepository, answerRepository,
            draftJson, userLock);

    @BeforeEach
    void setUp() {
        User customer = new User();
        customer.setRole(UserRole.CUSTOMER);
        when(userRepository.findByUserIdAndRoleAndDeletedAtIsNull(USER_ID, UserRole.CUSTOMER))
                .thenReturn(Optional.of(customer));
    }

    @Test
    void 大枠の11項目を順に_価値観の要点と一緒に画面の形にする() {
        latestAnswer(10L);
        Plan plan = savedPlan(10L, PlanStatus.CUSTOMER_DRAFT_REVIEW);

        MyPlanView view = service.buildView(plan);

        assertThat(view.readable()).isTrue();
        assertThat(view.statusLabel()).isEqualTo("AI提案確認中");
        assertThat(view.items()).extracting(MyPlanView.Item::label)
                .containsExactly("コンセプト", "挙式スタイル", "会場", "ゲスト", "料理", "衣装", "装花・装飾", "演出",
                        "写真・映像", "引出物・おもてなし", "予算の配分の目安");
        assertThat(view.items().get(0).proposal()).startsWith("【ダミー】");
        assertThat(view.important()).isNotEmpty();
        assertThat(view.removable()).isNotEmpty();
        assertThat(view.removalOrder()).isNotEmpty();
        assertThat(view.answersChanged()).isFalse();
        assertThat(view.updatedAt()).isEqualTo(LocalDateTime.of(2026, 10, 30, 10, 0));
    }

    @Test
    void プランの回答より新しい回答があれば_作り直しを勧める() {
        latestAnswer(11L);

        assertThat(service.buildView(savedPlan(10L, PlanStatus.CUSTOMER_DRAFT_REVIEW)).answersChanged()).isTrue();
    }

    @Test
    void プランナーに送った後は_回答が新しくても作り直しを勧めない() {
        latestAnswer(11L);

        for (PlanStatus status : List.of(PlanStatus.PLANNER_ASSIGNING, PlanStatus.AGREED)) {
            MyPlanView view = service.buildView(savedPlan(10L, status));
            assertThat(view.answersChanged()).as(status.name()).isFalse();
            assertThat(view.statusLabel()).isEqualTo(status.getLabel());
        }
    }

    @Test
    void 保存されたJSONを読めなければ_読めないことを返す() {
        latestAnswer(10L);
        Plan plan = savedPlan(10L, PlanStatus.CUSTOMER_DRAFT_REVIEW);
        plan.setAiDraft("{\"items\":[]}");

        MyPlanView view = service.buildView(plan);

        assertThat(view.readable()).isFalse();
        assertThat(view.items()).isEmpty();
        assertThat(view.statusLabel()).isEqualTo("AI提案確認中");
    }

    @Test
    void お客様の画面は_プランナーの作業中の版があっても_お客様に見せている版を出す() {
        // Issue #203：準備中にプランナーが保存しても、提出するまでお客様の P-12・P-10 は変わらない
        Plan plan = savedPlan(10L, PlanStatus.PLANNER_PREPARING);
        plan.setEditingAiDraft(editedDraftJson("プランナーが直した提案"));

        MyPlanView view = service.buildView(plan);

        assertThat(view.items().get(0).proposal()).startsWith("【ダミー】");
    }

    @Test
    void プランナーの画面は_作業中の版があればそれを出し_無ければお客様に見せている版を出す() {
        Plan plan = savedPlan(10L, PlanStatus.PLANNER_PREPARING);
        assertThat(service.buildPlannerView(plan).items().get(0).proposal()).startsWith("【ダミー】");

        plan.setEditingAiDraft(editedDraftJson("プランナーが直した提案"));
        MyPlanView view = service.buildPlannerView(plan);

        assertThat(view.readable()).isTrue();
        assertThat(view.items().get(0).proposal()).isEqualTo("プランナーが直した提案");
    }

    @Test
    void 大枠か価値観の要点が無ければ_読めないことを返す() {
        latestAnswer(10L);
        Plan noValues = savedPlan(10L, PlanStatus.CUSTOMER_DRAFT_REVIEW);
        noValues.setValueSummary(null);
        Plan noDraft = savedPlan(10L, PlanStatus.CUSTOMER_DRAFT_REVIEW);
        noDraft.setAiDraft(null);

        assertThat(service.buildView(noValues).readable()).isFalse();
        assertThat(service.buildView(noDraft).readable()).isFalse();
    }

    @Test
    void プランを探す() {
        Plan plan = savedPlan(10L, PlanStatus.CUSTOMER_DRAFT_REVIEW);
        when(planRepository.findFirstByUserIdOrderByCreatedAtDesc(USER_ID)).thenReturn(Optional.of(plan));

        assertThat(service.findPlan(USER_ID)).contains(plan);
    }

    @Test
    void 画面に出すステータスの名前() {
        assertThat(PlanStatus.CREATING.getLabel()).isEqualTo("作成中");
        assertThat(PlanStatus.CUSTOMER_DRAFT_REVIEW.getLabel()).isEqualTo("AI提案確認中");
        assertThat(PlanStatus.PLANNER_ASSIGNING.getLabel()).isEqualTo("担当プランナーを決めています");
    }

    private void latestAnswer(Long answerId) {
        OnboardingAnswer answer = new OnboardingAnswer();
        ReflectionTestUtils.setField(answer, "answerId", answerId);
        answer.setUserId(USER_ID);
        when(answerRepository.findFirstByUserIdOrderByCreatedAtDesc(USER_ID)).thenReturn(Optional.of(answer));
    }

    /** ダミーの大枠の、最初の項目（コンセプト）の提案だけを変えた JSON（プランナーの作業中の版の代わり）。 */
    private String editedDraftJson(String firstProposal) {
        String dummy = new PlanDraftAiService(new DummyAiClient(), objectMapper).dummyDraft();
        PlanDraft draft = draftJson.parseAiResponse(dummy).draft();
        List<PlanDraft.Item> items = new java.util.ArrayList<>(draft.items());
        PlanDraft.Item first = items.get(0);
        items.set(0, new PlanDraft.Item(first.item(), firstProposal, first.reason()));
        return draftJson.toDraftJson(new PlanDraft(items));
    }

    /** ダミーのプランを読み取って保存した形（AI_DRAFT・VALUE_SUMMARY）にしたプラン。 */
    private Plan savedPlan(Long answerId, PlanStatus status) {
        String dummy = new PlanDraftAiService(new DummyAiClient(), objectMapper).dummyDraft();
        PlanDraftJson.ParsedPlan parsed = draftJson.parseAiResponse(dummy);
        Plan plan = new Plan();
        ReflectionTestUtils.setField(plan, "planId", 7L);
        plan.setUserId(USER_ID);
        plan.setAnswerId(answerId);
        plan.setStatus(status);
        plan.setAiDraft(draftJson.toDraftJson(parsed.draft()));
        plan.setValueSummary(draftJson.toValuesJson(parsed.values()));
        plan.setUpdatedAt(LocalDateTime.of(2026, 10, 30, 10, 0));
        return plan;
    }
    // ---- ［プランナーに相談する］（sendToPlanner） ----

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 8, 16, 0);
    private final Clock fixedClock = Clock.fixed(ZonedDateTime.of(NOW, ZoneId.of("Asia/Tokyo")).toInstant(),
            ZoneId.of("Asia/Tokyo"));
    private final MyPlanService sendService =
            new MyPlanService(planAccessService, planRepository, answerRepository, draftJson, userLock, fixedClock);

    @Test
    void AI提案確認中のプランは_条件付きの更新でプランナーアサイン中にする() {
        Plan plan = savedPlan(10L, PlanStatus.CUSTOMER_DRAFT_REVIEW);
        when(planRepository.findFirstByUserIdOrderByCreatedAtDesc(USER_ID)).thenReturn(Optional.of(plan));
        when(planRepository.sendToPlannerIfDraftReview(7L, USER_ID, PlanStatus.CUSTOMER_DRAFT_REVIEW,
                PlanStatus.PLANNER_ASSIGNING, NOW)).thenReturn(1);

        assertThat(sendService.sendToPlanner(USER_ID)).isEqualTo(SendResult.SENT);
        verify(planRepository).sendToPlannerIfDraftReview(7L, USER_ID, PlanStatus.CUSTOMER_DRAFT_REVIEW,
                PlanStatus.PLANNER_ASSIGNING, NOW);
    }

    @Test
    void 回答が変わっていても_今のプランのまま送れる() {
        latestAnswer(11L);
        Plan plan = savedPlan(10L, PlanStatus.CUSTOMER_DRAFT_REVIEW);
        when(planRepository.findFirstByUserIdOrderByCreatedAtDesc(USER_ID)).thenReturn(Optional.of(plan));
        when(planRepository.sendToPlannerIfDraftReview(7L, USER_ID, PlanStatus.CUSTOMER_DRAFT_REVIEW,
                PlanStatus.PLANNER_ASSIGNING, NOW)).thenReturn(1);

        assertThat(sendService.sendToPlanner(USER_ID)).isEqualTo(SendResult.SENT);
    }

    @Test
    void プランが無ければ_送らない() {
        when(planRepository.findFirstByUserIdOrderByCreatedAtDesc(USER_ID)).thenReturn(Optional.empty());

        assertThat(sendService.sendToPlanner(USER_ID)).isEqualTo(SendResult.NO_PLAN);
        verifyNotUpdated();
    }

    @Test
    void もう送ってあるプランは_もう一度送らない() {
        for (PlanStatus status : List.of(PlanStatus.PLANNER_ASSIGNING, PlanStatus.PLANNER_PREPARING,
                PlanStatus.CUSTOMER_REVIEWING, PlanStatus.AGREED)) {
            Plan plan = savedPlan(10L, status);
            when(planRepository.findFirstByUserIdOrderByCreatedAtDesc(USER_ID)).thenReturn(Optional.of(plan));

            assertThat(sendService.sendToPlanner(USER_ID)).as(status.name()).isEqualTo(SendResult.ALREADY_SENT);
        }
        verifyNotUpdated();
    }

    @Test
    void 作成中のプランは_まだ送れない() {
        Plan plan = savedPlan(10L, PlanStatus.CREATING);
        when(planRepository.findFirstByUserIdOrderByCreatedAtDesc(USER_ID)).thenReturn(Optional.of(plan));

        assertThat(sendService.sendToPlanner(USER_ID)).isEqualTo(SendResult.NOT_READY);
        verifyNotUpdated();
    }

    @Test
    void 大枠か価値観の要点が無いプランは_送らない() {
        Plan noDraft = savedPlan(10L, PlanStatus.CUSTOMER_DRAFT_REVIEW);
        noDraft.setAiDraft(null);
        Plan noValues = savedPlan(10L, PlanStatus.CUSTOMER_DRAFT_REVIEW);
        noValues.setValueSummary(null);
        for (Plan plan : List.of(noDraft, noValues)) {
            when(planRepository.findFirstByUserIdOrderByCreatedAtDesc(USER_ID)).thenReturn(Optional.of(plan));

            assertThat(sendService.sendToPlanner(USER_ID)).isEqualTo(SendResult.UNREADABLE);
        }
        verifyNotUpdated();
    }

    @Test
    void 保存されたプランを読めなければ_送らない() {
        Plan plan = savedPlan(10L, PlanStatus.CUSTOMER_DRAFT_REVIEW);
        plan.setAiDraft("{読めない");
        when(planRepository.findFirstByUserIdOrderByCreatedAtDesc(USER_ID)).thenReturn(Optional.of(plan));

        assertThat(sendService.sendToPlanner(USER_ID)).isEqualTo(SendResult.UNREADABLE);
        verifyNotUpdated();
    }

    @Test
    void 書き換える前に二重の送信で送られていたら_もう送ってあると返す() {
        Plan plan = savedPlan(10L, PlanStatus.CUSTOMER_DRAFT_REVIEW);
        Plan sentByOther = savedPlan(10L, PlanStatus.PLANNER_ASSIGNING);
        when(planRepository.findFirstByUserIdOrderByCreatedAtDesc(USER_ID)).thenReturn(Optional.of(plan));
        when(planRepository.sendToPlannerIfDraftReview(7L, USER_ID, PlanStatus.CUSTOMER_DRAFT_REVIEW,
                PlanStatus.PLANNER_ASSIGNING, NOW)).thenReturn(0);
        when(planRepository.findById(7L)).thenReturn(Optional.of(sentByOther));

        assertThat(sendService.sendToPlanner(USER_ID)).isEqualTo(SendResult.ALREADY_SENT);
    }

    @Test
    void 書き換える前に送れない状態に変わっていたら_まだ送れないと返す() {
        // 今の作りでは、作り直しの AI 待ちの間も状態は AI提案確認中のまま（作り直しは送付を上書きしない）。
        // ここでは、更新が0件になり、読み直した状態が送付前のものだったときの結果だけを確かめる
        Plan plan = savedPlan(10L, PlanStatus.CUSTOMER_DRAFT_REVIEW);
        Plan regenerating = savedPlan(10L, PlanStatus.CREATING);
        when(planRepository.findFirstByUserIdOrderByCreatedAtDesc(USER_ID)).thenReturn(Optional.of(plan));
        when(planRepository.sendToPlannerIfDraftReview(7L, USER_ID, PlanStatus.CUSTOMER_DRAFT_REVIEW,
                PlanStatus.PLANNER_ASSIGNING, NOW)).thenReturn(0);
        when(planRepository.findById(7L)).thenReturn(Optional.of(regenerating));

        assertThat(sendService.sendToPlanner(USER_ID)).isEqualTo(SendResult.NOT_READY);
    }

    @Test
    void 作り直しの最中は_プランを読まずに送らない() {
        assertThat(userLock.tryLock(USER_ID)).isTrue();

        assertThat(sendService.sendToPlanner(USER_ID)).isEqualTo(SendResult.REGENERATING);
        assertThat(sendService.isRegenerating(USER_ID)).isTrue();
        verify(planRepository, never()).findFirstByUserIdOrderByCreatedAtDesc(any());
        verifyNotUpdated();
        // 作り直しの側が付けた印は、送付の側では外さない
        assertThat(userLock.isLocked(USER_ID)).isTrue();
    }

    @Test
    void 送ったあとも送れなかったあとも_印は外れる() {
        Plan plan = savedPlan(10L, PlanStatus.CUSTOMER_DRAFT_REVIEW);
        when(planRepository.findFirstByUserIdOrderByCreatedAtDesc(USER_ID)).thenReturn(Optional.of(plan));
        when(planRepository.sendToPlannerIfDraftReview(7L, USER_ID, PlanStatus.CUSTOMER_DRAFT_REVIEW,
                PlanStatus.PLANNER_ASSIGNING, NOW)).thenReturn(1);
        assertThat(sendService.sendToPlanner(USER_ID)).isEqualTo(SendResult.SENT);
        assertThat(sendService.isRegenerating(USER_ID)).isFalse();

        plan.setStatus(PlanStatus.CREATING);
        assertThat(sendService.sendToPlanner(USER_ID)).isEqualTo(SendResult.NOT_READY);
        assertThat(sendService.isRegenerating(USER_ID)).isFalse();
    }

    @Test
    void DBの読み出しが失敗しても_印は外れる() {
        when(planRepository.findFirstByUserIdOrderByCreatedAtDesc(USER_ID))
                .thenThrow(new DataAccessResourceFailureException("つながらない"));

        assertThatThrownBy(() -> sendService.sendToPlanner(USER_ID))
                .isInstanceOf(DataAccessResourceFailureException.class);
        assertThat(sendService.isRegenerating(USER_ID)).isFalse();
    }

    private void verifyNotUpdated() {
        verify(planRepository, never()).sendToPlannerIfDraftReview(anyLong(), anyLong(), any(), any(), any());
    }
}
