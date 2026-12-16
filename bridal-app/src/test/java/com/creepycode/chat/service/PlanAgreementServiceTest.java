package com.creepycode.chat.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.test.util.ReflectionTestUtils;

import com.creepycode.auth.entity.User;
import com.creepycode.auth.entity.UserRole;
import com.creepycode.auth.repository.UserRepository;
import com.creepycode.chat.dto.AgreementScreen;
import com.creepycode.chat.entity.Message;
import com.creepycode.chat.entity.MessageType;
import com.creepycode.chat.repository.MessageRepository;
import com.creepycode.plan.dto.PriceRevisionItemDto;
import com.creepycode.plan.dto.PriceRevisionSummaryDto;
import com.creepycode.plan.entity.Plan;
import com.creepycode.plan.entity.PlanStatus;
import com.creepycode.plan.repository.PlanRepository;
import com.creepycode.plan.service.PlanAccessService;
import com.creepycode.plan.service.PriceRevisionService;

/**
 * 「このプランで合意する」（PlanAgreementService）のテスト。Issue #124。
 * DB には繋がず、Repository と価格改定の Service は偽物にする（本人確認は本物の PlanAccessService を通す）。
 */
class PlanAgreementServiceTest {

    private static final Long CUSTOMER_ID = 1L;
    private static final Long PLANNER_ID = 5L;
    private static final Long PLAN_ID = 10L;

    private final PlanRepository planRepository = mock(PlanRepository.class);
    private final UserRepository userRepository = mock(UserRepository.class);
    private final PriceRevisionService priceRevisionService = mock(PriceRevisionService.class);
    private final MessageRepository messageRepository = mock(MessageRepository.class);
    private final PlanAccessService planAccessService = new PlanAccessService(planRepository, userRepository);
    private final PlanAgreementService service = new PlanAgreementService(planAccessService, planRepository,
            priceRevisionService, messageRepository);

    @BeforeEach
    void setUp() {
        User customer = new User();
        ReflectionTestUtils.setField(customer, "userId", CUSTOMER_ID);
        when(userRepository.findByUserIdAndRoleAndDeletedAtIsNull(CUSTOMER_ID, UserRole.CUSTOMER))
                .thenReturn(Optional.of(customer));
        when(planRepository.agreeIfReviewing(anyLong(), anyLong(), any(), any(), any())).thenReturn(1);
    }

    // ---- 合意できるか ----

    @Test
    void 合意できるのは_お客様確認中で担当が決まっているときだけ() {
        assertThat(PlanAgreementService.isAgreeable(plan(PlanStatus.CUSTOMER_REVIEWING, PLANNER_ID))).isTrue();
        assertThat(PlanAgreementService.isAgreeable(plan(PlanStatus.CUSTOMER_REVIEWING, null))).isFalse();
        assertThat(PlanAgreementService.isAgreeable(plan(PlanStatus.PLANNER_PREPARING, PLANNER_ID))).isFalse();
        assertThat(PlanAgreementService.isAgreeable(plan(PlanStatus.CUSTOMER_DRAFT_REVIEW, null))).isFalse();
        assertThat(PlanAgreementService.isAgreeable(plan(PlanStatus.AGREED, PLANNER_ID))).isFalse();
        assertThat(PlanAgreementService.isAgreeable(null)).isFalse();
    }

    @Test
    void 状態がお客様確認中でも_合意の日時が入っていれば合意済みとして扱い_合意できない() {
        Plan plan = plan(PlanStatus.CUSTOMER_REVIEWING, PLANNER_ID);
        plan.setAgreedAt(LocalDateTime.of(2026, 12, 1, 10, 0));

        assertThat(PlanAgreementService.isAgreeable(plan)).isFalse();
    }

    // ---- 確認画面 ----

    @Test
    void 確認画面は_合意できるとき_価格改定の判定と改定を表す文字を返す() {
        givenLatestPlan(plan(PlanStatus.CUSTOMER_REVIEWING, PLANNER_ID));
        when(priceRevisionService.checkRevisions(PLAN_ID, CUSTOMER_ID)).thenReturn(revised());

        AgreementScreen screen = service.findAgreementScreen(CUSTOMER_ID);

        assertThat(screen.agreeable()).isTrue();
        assertThat(screen.hasRevisions()).isTrue();
        assertThat(screen.revisionKey()).isEqualTo("100:10000>12000:2");
    }

    @Test
    void 確認画面は_合意できない状態なら_合意できないことだけを返し_価格は調べない() {
        givenLatestPlan(plan(PlanStatus.PLANNER_PREPARING, PLANNER_ID));

        AgreementScreen screen = service.findAgreementScreen(CUSTOMER_ID);

        assertThat(screen.agreeable()).isFalse();
        assertThat(screen.hasRevisions()).isFalse();
        verify(priceRevisionService, never()).checkRevisions(anyLong(), anyLong());
    }

    @Test
    void 確認画面は_合意済みならPlanAlreadyAgreedException() {
        givenLatestPlan(plan(PlanStatus.AGREED, PLANNER_ID));

        assertThatThrownBy(() -> service.findAgreementScreen(CUSTOMER_ID))
                .isInstanceOf(PlanAlreadyAgreedException.class);
    }

    @Test
    void 確認画面は_プランが無ければChatPlanNotFoundException() {
        when(planRepository.findFirstByUserIdOrderByCreatedAtDesc(CUSTOMER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.findAgreementScreen(CUSTOMER_ID))
                .isInstanceOf(ChatPlanNotFoundException.class);
    }

    // ---- 合意 ----

    @Test
    void 改定が無ければ_単価は変えずに合意済みにして_チャットに合意の1行を顧客の発言として残す() {
        givenLatestPlan(plan(PlanStatus.CUSTOMER_REVIEWING, PLANNER_ID));
        when(priceRevisionService.checkRevisions(PLAN_ID, CUSTOMER_ID)).thenReturn(notRevised());

        service.agree(CUSTOMER_ID, false, "");

        verify(priceRevisionService, never()).updateToLatestPrices(anyLong(), anyLong());
        ArgumentCaptor<LocalDateTime> agreedAt = ArgumentCaptor.forClass(LocalDateTime.class);
        verify(planRepository).agreeIfReviewing(eq(PLAN_ID), eq(CUSTOMER_ID), eq(PlanStatus.CUSTOMER_REVIEWING),
                eq(PlanStatus.AGREED), agreedAt.capture());
        assertThat(agreedAt.getValue()).isNotNull();

        ArgumentCaptor<Message> saved = ArgumentCaptor.forClass(Message.class);
        verify(messageRepository).save(saved.capture());
        assertThat(saved.getValue().getPlanId()).isEqualTo(PLAN_ID);
        assertThat(saved.getValue().getSenderId()).isEqualTo(CUSTOMER_ID);
        assertThat(saved.getValue().getContent()).isEqualTo("このプランで合意しました。");
        assertThat(saved.getValue().getMessageType()).isEqualTo(MessageType.TEXT);
        assertThat(saved.getValue().getSentAt()).isEqualTo(agreedAt.getValue());
    }

    @Test
    void 改定があり_同意のチェックがあり_見せた内容と同じなら_単価を最新にしてから合意済みにする() {
        givenLatestPlan(plan(PlanStatus.CUSTOMER_REVIEWING, PLANNER_ID));
        when(priceRevisionService.checkRevisions(PLAN_ID, CUSTOMER_ID)).thenReturn(revised());
        when(priceRevisionService.updateToLatestPrices(PLAN_ID, CUSTOMER_ID)).thenReturn(appliedAt(12000));

        service.agree(CUSTOMER_ID, true, "100:10000>12000:2");

        InOrder order = inOrder(priceRevisionService, planRepository, messageRepository);
        order.verify(priceRevisionService).updateToLatestPrices(PLAN_ID, CUSTOMER_ID);
        order.verify(planRepository).agreeIfReviewing(eq(PLAN_ID), eq(CUSTOMER_ID),
                eq(PlanStatus.CUSTOMER_REVIEWING), eq(PlanStatus.AGREED), any());
        order.verify(messageRepository).save(any(Message.class));
    }

    @Test
    void 確かめてから単価を置き換えるまでの間に価格が変わったら_合意せずに見直しを求める() {
        givenLatestPlan(plan(PlanStatus.CUSTOMER_REVIEWING, PLANNER_ID));
        when(priceRevisionService.checkRevisions(PLAN_ID, CUSTOMER_ID)).thenReturn(revised());
        // 置き換えたら、見せた 12000 ではなく 13000 になっていた（料金マスタがその間に変わった）
        when(priceRevisionService.updateToLatestPrices(PLAN_ID, CUSTOMER_ID)).thenReturn(appliedAt(13000));

        assertThatThrownBy(() -> service.agree(CUSTOMER_ID, true, "100:10000>12000:2"))
                .isInstanceOf(PlanAgreementRevisionException.class)
                .hasMessage(PlanAgreementService.REVISION_CHANGED_MESSAGE);
        verify(planRepository, never()).agreeIfReviewing(anyLong(), anyLong(), any(), any(), any());
        verify(messageRepository, never()).save(any());
    }

    @Test
    void 同時に押してもう一方が先に合意していたら_PlanAlreadyAgreedExceptionで満足度評価へ進める() {
        givenLatestPlan(plan(PlanStatus.CUSTOMER_REVIEWING, PLANNER_ID));
        when(priceRevisionService.checkRevisions(PLAN_ID, CUSTOMER_ID)).thenReturn(notRevised());
        when(planRepository.agreeIfReviewing(anyLong(), anyLong(), any(), any(), any())).thenReturn(0);
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan(PlanStatus.AGREED, PLANNER_ID)));

        assertThatThrownBy(() -> service.agree(CUSTOMER_ID, false, ""))
                .isInstanceOf(PlanAlreadyAgreedException.class);
        verify(messageRepository, never()).save(any());
    }

    @Test
    void 改定があるのに同意のチェックが無ければ_何も書き換えずに確認を求める() {
        givenLatestPlan(plan(PlanStatus.CUSTOMER_REVIEWING, PLANNER_ID));
        when(priceRevisionService.checkRevisions(PLAN_ID, CUSTOMER_ID)).thenReturn(revised());

        assertThatThrownBy(() -> service.agree(CUSTOMER_ID, false, "100:10000>12000:2"))
                .isInstanceOf(PlanAgreementRevisionException.class)
                .hasMessage(PlanAgreementService.REVISION_NOT_CONFIRMED_MESSAGE);
        verifyNothingWritten();
    }

    @Test
    void 確認画面では改定が無かったのに_合意のときに改定があれば_チェックがあっても合意せず見直しを求める() {
        givenLatestPlan(plan(PlanStatus.CUSTOMER_REVIEWING, PLANNER_ID));
        when(priceRevisionService.checkRevisions(PLAN_ID, CUSTOMER_ID)).thenReturn(revised());

        assertThatThrownBy(() -> service.agree(CUSTOMER_ID, true, ""))
                .isInstanceOf(PlanAgreementRevisionException.class)
                .hasMessage(PlanAgreementService.REVISION_CHANGED_MESSAGE);
        verifyNothingWritten();
    }

    @Test
    void 確認画面を開いたあとで新しい価格が変わっていれば_チェックがあっても合意せず見直しを求める() {
        givenLatestPlan(plan(PlanStatus.CUSTOMER_REVIEWING, PLANNER_ID));
        when(priceRevisionService.checkRevisions(PLAN_ID, CUSTOMER_ID)).thenReturn(revised());

        assertThatThrownBy(() -> service.agree(CUSTOMER_ID, true, "100:10000>11000:2"))
                .isInstanceOf(PlanAgreementRevisionException.class)
                .hasMessage(PlanAgreementService.REVISION_CHANGED_MESSAGE);
        verifyNothingWritten();
    }

    @Test
    void 改定を表す文字が送られてこなくても_改定があれば合意しない() {
        givenLatestPlan(plan(PlanStatus.CUSTOMER_REVIEWING, PLANNER_ID));
        when(priceRevisionService.checkRevisions(PLAN_ID, CUSTOMER_ID)).thenReturn(revised());

        assertThatThrownBy(() -> service.agree(CUSTOMER_ID, true, null))
                .isInstanceOf(PlanAgreementRevisionException.class);
        verifyNothingWritten();
    }

    @Test
    void お客様確認中でなければ_合意できずに何も書き換えない() {
        for (PlanStatus status : List.of(PlanStatus.CREATING, PlanStatus.CUSTOMER_DRAFT_REVIEW,
                PlanStatus.PLANNER_ASSIGNING, PlanStatus.PLANNER_PREPARING)) {
            givenLatestPlan(plan(status, status == PlanStatus.PLANNER_PREPARING ? PLANNER_ID : null));

            assertThatThrownBy(() -> service.agree(CUSTOMER_ID, true, ""))
                    .as(status.name())
                    .isInstanceOf(PlanAgreementException.class)
                    .hasMessage(PlanAgreementService.NOT_AGREEABLE_MESSAGE);
        }
        verify(priceRevisionService, never()).checkRevisions(anyLong(), anyLong());
        verifyNothingWritten();
    }

    @Test
    void 担当が未定なら_お客様確認中でも合意できない() {
        givenLatestPlan(plan(PlanStatus.CUSTOMER_REVIEWING, null));

        assertThatThrownBy(() -> service.agree(CUSTOMER_ID, true, ""))
                .isInstanceOf(PlanAgreementException.class);
        verifyNothingWritten();
    }

    @Test
    void すでに合意済みなら_PlanAlreadyAgreedExceptionで_何も書き換えない() {
        givenLatestPlan(plan(PlanStatus.AGREED, PLANNER_ID));

        assertThatThrownBy(() -> service.agree(CUSTOMER_ID, true, ""))
                .isInstanceOf(PlanAlreadyAgreedException.class);
        verifyNothingWritten();
    }

    @Test
    void 確かめたあとでほかの操作により状態が変わっていたら_合意できずにチャットにも残さない() {
        givenLatestPlan(plan(PlanStatus.CUSTOMER_REVIEWING, PLANNER_ID));
        when(priceRevisionService.checkRevisions(PLAN_ID, CUSTOMER_ID)).thenReturn(notRevised());
        when(planRepository.agreeIfReviewing(anyLong(), anyLong(), any(), any(), any())).thenReturn(0);

        assertThatThrownBy(() -> service.agree(CUSTOMER_ID, false, ""))
                .isInstanceOf(PlanAgreementException.class)
                .hasMessage(PlanAgreementService.NOT_AGREEABLE_MESSAGE);
        verify(messageRepository, never()).save(any());
    }

    @Test
    void プランが無ければ_ChatPlanNotFoundException() {
        when(planRepository.findFirstByUserIdOrderByCreatedAtDesc(CUSTOMER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.agree(CUSTOMER_ID, true, ""))
                .isInstanceOf(ChatPlanNotFoundException.class);
        verifyNothingWritten();
    }

    @Test
    void 顧客でない利用者は_プランが無いのと同じ扱いで_何も書き換えない() {
        when(userRepository.findByUserIdAndRoleAndDeletedAtIsNull(CUSTOMER_ID, UserRole.CUSTOMER))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.agree(CUSTOMER_ID, true, ""))
                .isInstanceOf(ChatPlanNotFoundException.class);
        verify(planRepository, never()).findFirstByUserIdOrderByCreatedAtDesc(anyLong());
        verifyNothingWritten();
    }

    // ---- 改定を表す文字 ----

    @Test
    void 改定を表す文字は_改定のあるオプションだけを番号の順に並べ_改定が無ければ空() {
        PriceRevisionSummaryDto revision = new PriceRevisionSummaryDto(PLAN_ID, false, List.of(
                new PriceRevisionItemDto(102L, 2L, "装花", "装飾", 1, 5000, 6000, false),
                new PriceRevisionItemDto(101L, 1L, "ブーケ", "装飾", 1, 3000, 3000, false),
                new PriceRevisionItemDto(100L, 3L, "料理", "料理", 40, 8000, 7500, true)));

        assertThat(PlanAgreementService.revisionKey(revision)).isEqualTo("100:8000>7500:40,102:5000>6000:1");
        assertThat(PlanAgreementService.revisionKey(notRevised())).isEmpty();
        assertThat(PlanAgreementService.revisionKey(null)).isEmpty();
    }

    // ---- 部品 ----

    private void verifyNothingWritten() {
        verify(priceRevisionService, never()).updateToLatestPrices(anyLong(), anyLong());
        verify(planRepository, never()).agreeIfReviewing(anyLong(), anyLong(), any(), any(), any());
        verify(messageRepository, never()).save(any());
    }

    private void givenLatestPlan(Plan plan) {
        when(planRepository.findFirstByUserIdOrderByCreatedAtDesc(CUSTOMER_ID)).thenReturn(Optional.of(plan));
    }

    private static Plan plan(PlanStatus status, Long plannerId) {
        Plan plan = new Plan();
        ReflectionTestUtils.setField(plan, "planId", PLAN_ID);
        ReflectionTestUtils.setField(plan, "plannerId", plannerId);
        plan.setUserId(CUSTOMER_ID);
        plan.setStatus(status);
        return plan;
    }

    private static PriceRevisionSummaryDto revised() {
        return new PriceRevisionSummaryDto(PLAN_ID, false, List.of(
                new PriceRevisionItemDto(100L, 1L, "ブーケ", "装飾", 2, 10000, 12000, false)));
    }

    /** 単価を置き換えたあとの判定（今の単価が unitPrice になっている）。 */
    private static PriceRevisionSummaryDto appliedAt(int unitPrice) {
        return new PriceRevisionSummaryDto(PLAN_ID, false, List.of(
                new PriceRevisionItemDto(100L, 1L, "ブーケ", "装飾", 2, unitPrice, unitPrice, false)));
    }

    private static PriceRevisionSummaryDto notRevised() {
        return new PriceRevisionSummaryDto(PLAN_ID, false, List.of(
                new PriceRevisionItemDto(100L, 1L, "ブーケ", "装飾", 2, 10000, 10000, false)));
    }
}
