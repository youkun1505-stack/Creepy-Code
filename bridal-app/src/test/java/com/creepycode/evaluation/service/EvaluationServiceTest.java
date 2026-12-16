package com.creepycode.evaluation.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.util.ReflectionTestUtils;

import com.creepycode.auth.entity.User;
import com.creepycode.auth.entity.UserRole;
import com.creepycode.auth.repository.UserRepository;
import com.creepycode.evaluation.dto.EvaluationTarget;
import com.creepycode.evaluation.dto.LatestPlannerEvaluation;
import com.creepycode.evaluation.entity.AppEvaluation;
import com.creepycode.evaluation.entity.EvalComment;
import com.creepycode.evaluation.entity.PlannerEvaluation;
import com.creepycode.evaluation.repository.AppEvaluationRepository;
import com.creepycode.evaluation.repository.EvalCommentRepository;
import com.creepycode.evaluation.repository.PlannerEvaluationRepository;
import com.creepycode.plan.entity.Plan;
import com.creepycode.plan.entity.PlanStatus;
import com.creepycode.plan.repository.PlanRepository;
import com.creepycode.plan.service.PlanAccessService;

/**
 * 顧客の満足度評価の保存（EvaluationService）のテスト。DB は使わず、Repository は偽物にする。
 */
class EvaluationServiceTest {

    private static final Long USER_ID = 3L;
    private static final Long PLANNER_ID = 5L;
    private static final Long PLAN_ID = 10L;
    private static final String NO_COMMENT = null;

    private final PlanRepository planRepository = mock(PlanRepository.class);
    private final UserRepository userRepository = mock(UserRepository.class);
    private final PlanAccessService planAccessService = new PlanAccessService(planRepository, userRepository);
    private final PlannerEvaluationRepository plannerEvaluationRepository = mock(PlannerEvaluationRepository.class);
    private final AppEvaluationRepository appEvaluationRepository = mock(AppEvaluationRepository.class);
    private final EvalCommentRepository evalCommentRepository = mock(EvalCommentRepository.class);
    private final EvaluationService service = new EvaluationService(planAccessService, plannerEvaluationRepository,
            appEvaluationRepository, evalCommentRepository);

    @BeforeEach
    void setUp() {
        User customer = new User();
        customer.setRole(UserRole.CUSTOMER);
        when(userRepository.findByUserIdAndRoleAndDeletedAtIsNull(USER_ID, UserRole.CUSTOMER))
                .thenReturn(Optional.of(customer));
    }

    @Test
    void 初回のプランナー評価は_枝番1で保存される() {
        stubAgreedPlan();
        when(plannerEvaluationRepository.findMaxEvalSeqByPlanId(PLAN_ID)).thenReturn(null);
        stubPlannerSave();

        service.savePlannerEvaluation(USER_ID, 4, NO_COMMENT);

        ArgumentCaptor<PlannerEvaluation> captor = ArgumentCaptor.forClass(PlannerEvaluation.class);
        verify(plannerEvaluationRepository).save(captor.capture());
        PlannerEvaluation saved = captor.getValue();
        assertThat(saved.getPlannerId()).isEqualTo(PLANNER_ID);
        assertThat(saved.getUserId()).isEqualTo(USER_ID);
        assertThat(saved.getPlanId()).isEqualTo(PLAN_ID);
        assertThat(saved.getEvalSeq()).isEqualTo(1);
        assertThat(saved.getSatisfactionScore()).isEqualTo(4);
        assertThat(saved.getAiDiffCount()).isNull();
        assertThat(saved.getEvalDate()).isEqualTo(LocalDate.now());
    }

    @Test
    void 再評価のプランナー評価は_枝番を1つ増やした新しい行として足され_前の行は保存し直さない() {
        stubAgreedPlan();
        when(plannerEvaluationRepository.findMaxEvalSeqByPlanId(PLAN_ID)).thenReturn(1);
        stubPlannerSave();

        service.savePlannerEvaluation(USER_ID, 5, NO_COMMENT);

        ArgumentCaptor<PlannerEvaluation> captor = ArgumentCaptor.forClass(PlannerEvaluation.class);
        verify(plannerEvaluationRepository, org.mockito.Mockito.times(1)).save(captor.capture());
        assertThat(captor.getValue().getEvalSeq()).isEqualTo(2);
        assertThat(captor.getValue().getSatisfactionScore()).isEqualTo(5);
    }

    @Test
    void コメントがあるときは_いま足したプランナー評価のIDと一緒にEVAL_COMMENTSへ1行足す() {
        stubAgreedPlan();
        when(plannerEvaluationRepository.findMaxEvalSeqByPlanId(PLAN_ID)).thenReturn(null);
        stubPlannerSave();

        service.savePlannerEvaluation(USER_ID, 3, "打ち合わせが丁寧でした");

        ArgumentCaptor<EvalComment> captor = ArgumentCaptor.forClass(EvalComment.class);
        verify(evalCommentRepository).save(captor.capture());
        assertThat(captor.getValue().getEvalId()).isEqualTo(20L);
        assertThat(captor.getValue().getCommentText()).isEqualTo("打ち合わせが丁寧でした");
        assertThat(captor.getValue().getCreatedAt()).isNotNull();
    }

    @Test
    void コメントが空白だけのときは_EVAL_COMMENTSには足さない() {
        stubAgreedPlan();
        when(plannerEvaluationRepository.findMaxEvalSeqByPlanId(PLAN_ID)).thenReturn(null);
        stubPlannerSave();

        service.savePlannerEvaluation(USER_ID, 3, "   ");

        verify(plannerEvaluationRepository).save(any(PlannerEvaluation.class));
        verify(evalCommentRepository, never()).save(any(EvalComment.class));
    }

    @Test
    void コメントが500字ちょうどは保存され_501字は何も保存しない() {
        stubAgreedPlan();
        when(plannerEvaluationRepository.findMaxEvalSeqByPlanId(PLAN_ID)).thenReturn(null);
        stubPlannerSave();

        service.savePlannerEvaluation(USER_ID, 4, "あ".repeat(500));
        verify(plannerEvaluationRepository).save(any(PlannerEvaluation.class));

        assertThatThrownBy(() -> service.savePlannerEvaluation(USER_ID, 4, "あ".repeat(501)))
                .isInstanceOf(EvaluationInputException.class)
                .hasMessage(EvaluationService.COMMENT_TOO_LONG_MESSAGE);
        verify(plannerEvaluationRepository, org.mockito.Mockito.times(1)).save(any(PlannerEvaluation.class));
    }

    @Test
    void プランナー評価で点数が無いときは_何も保存せず例外になる() {
        assertThatThrownBy(() -> service.savePlannerEvaluation(USER_ID, null, "コメント"))
                .isInstanceOf(EvaluationInputException.class)
                .hasMessage(EvaluationService.NO_SCORE_MESSAGE);
        verify(plannerEvaluationRepository, never()).save(any(PlannerEvaluation.class));
        verify(evalCommentRepository, never()).save(any(EvalComment.class));
    }

    @Test
    void プランナー評価で点数が1から5の外のときは_何も保存せず例外になる() {
        for (int score : new int[] {0, 6}) {
            assertThatThrownBy(() -> service.savePlannerEvaluation(USER_ID, score, NO_COMMENT))
                    .isInstanceOf(EvaluationInputException.class)
                    .hasMessage(EvaluationService.SCORE_RANGE_MESSAGE);
        }
        verify(plannerEvaluationRepository, never()).save(any(PlannerEvaluation.class));
    }

    @Test
    void プランが無いときは_プランナー評価もアプリ評価も保存せず_理由の分かる例外になる() {
        when(planRepository.findFirstByUserIdOrderByCreatedAtDesc(USER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.savePlannerEvaluation(USER_ID, 4, NO_COMMENT))
                .isInstanceOf(EvaluationNotAvailableException.class)
                .hasMessage(EvaluationService.NO_PLAN_MESSAGE);
        assertThatThrownBy(() -> service.saveAppEvaluation(USER_ID, 4))
                .isInstanceOf(EvaluationNotAvailableException.class)
                .hasMessage(EvaluationService.NO_PLAN_MESSAGE);
        verify(plannerEvaluationRepository, never()).save(any(PlannerEvaluation.class));
        verify(appEvaluationRepository, never()).save(any(AppEvaluation.class));
    }

    @Test
    void 合意前のプランは_評価できないと分かる理由を返し_何も保存しない() {
        when(planRepository.findFirstByUserIdOrderByCreatedAtDesc(USER_ID))
                .thenReturn(Optional.of(plan(PlanStatus.CUSTOMER_REVIEWING, PLANNER_ID)));

        assertThat(service.findEvaluationTarget(USER_ID).unavailableReason())
                .isEqualTo(EvaluationService.NOT_AGREED_MESSAGE);
        assertThatThrownBy(() -> service.saveAppEvaluation(USER_ID, 4))
                .isInstanceOf(EvaluationNotAvailableException.class)
                .hasMessage(EvaluationService.NOT_AGREED_MESSAGE);
        verify(appEvaluationRepository, never()).save(any(AppEvaluation.class));
    }

    @Test
    void 担当プランナーがいない合意済みのプランは_評価できないと分かる理由を返し_何も保存しない() {
        when(planRepository.findFirstByUserIdOrderByCreatedAtDesc(USER_ID))
                .thenReturn(Optional.of(plan(PlanStatus.AGREED, null)));

        assertThat(service.findEvaluationTarget(USER_ID).unavailableReason())
                .isEqualTo(EvaluationService.NO_PLANNER_MESSAGE);
        assertThatThrownBy(() -> service.savePlannerEvaluation(USER_ID, 4, NO_COMMENT))
                .isInstanceOf(EvaluationNotAvailableException.class)
                .hasMessage(EvaluationService.NO_PLANNER_MESSAGE);
        verify(plannerEvaluationRepository, never()).save(any(PlannerEvaluation.class));
    }

    @Test
    void 合意済みで担当プランナーがいるプランは_評価できるプランとして返す() {
        stubAgreedPlan();

        EvaluationTarget target = service.findEvaluationTarget(USER_ID);

        assertThat(target.isEvaluable()).isTrue();
        assertThat(target.planId()).isEqualTo(PLAN_ID);
        assertThat(target.plannerId()).isEqualTo(PLANNER_ID);
    }

    @Test
    void 同じプランの枝番が同時に重なったプランナー評価は_落ちずに保存されなかったと分かる例外になる() {
        stubAgreedPlan();
        when(plannerEvaluationRepository.findMaxEvalSeqByPlanId(PLAN_ID)).thenReturn(1);
        when(plannerEvaluationRepository.save(any(PlannerEvaluation.class)))
                .thenThrow(new DataIntegrityViolationException("UK_PLANNER_EVAL_PLAN_SEQ"));

        assertThatThrownBy(() -> service.savePlannerEvaluation(USER_ID, 4, NO_COMMENT))
                .isInstanceOf(EvaluationConflictException.class);
        verify(evalCommentRepository, never()).save(any(EvalComment.class));
    }

    @Test
    void アプリ評価は_枝番1で_点数と評価日を足す() {
        stubAgreedPlan();
        when(appEvaluationRepository.findMaxEvalSeqByPlanId(PLAN_ID)).thenReturn(null);

        service.saveAppEvaluation(USER_ID, 2);

        ArgumentCaptor<AppEvaluation> captor = ArgumentCaptor.forClass(AppEvaluation.class);
        verify(appEvaluationRepository).save(captor.capture());
        AppEvaluation saved = captor.getValue();
        assertThat(saved.getUserId()).isEqualTo(USER_ID);
        assertThat(saved.getPlanId()).isEqualTo(PLAN_ID);
        assertThat(saved.getEvalSeq()).isEqualTo(1);
        assertThat(saved.getAppScore()).isEqualTo(2);
        assertThat(saved.getEvalDate()).isEqualTo(LocalDate.now());
    }

    @Test
    void アプリ評価の再評価は_枝番を増やした行を足す() {
        stubAgreedPlan();
        when(appEvaluationRepository.findMaxEvalSeqByPlanId(PLAN_ID)).thenReturn(2);

        service.saveAppEvaluation(USER_ID, 5);

        ArgumentCaptor<AppEvaluation> captor = ArgumentCaptor.forClass(AppEvaluation.class);
        verify(appEvaluationRepository).save(captor.capture());
        assertThat(captor.getValue().getEvalSeq()).isEqualTo(3);
    }

    @Test
    void アプリ評価で点数が無いか範囲外のときは_何も保存せず例外になる() {
        assertThatThrownBy(() -> service.saveAppEvaluation(USER_ID, null))
                .isInstanceOf(EvaluationInputException.class)
                .hasMessage(EvaluationService.NO_SCORE_MESSAGE);
        assertThatThrownBy(() -> service.saveAppEvaluation(USER_ID, 7))
                .isInstanceOf(EvaluationInputException.class)
                .hasMessage(EvaluationService.SCORE_RANGE_MESSAGE);
        verify(appEvaluationRepository, never()).save(any(AppEvaluation.class));
    }

    @Test
    void 同じプランの枝番が同時に重なったアプリ評価は_落ちずに保存されなかったと分かる例外になる() {
        stubAgreedPlan();
        when(appEvaluationRepository.findMaxEvalSeqByPlanId(PLAN_ID)).thenReturn(null);
        when(appEvaluationRepository.save(any(AppEvaluation.class)))
                .thenThrow(new DataIntegrityViolationException("UK_APP_EVAL_PLAN_SEQ"));

        assertThatThrownBy(() -> service.saveAppEvaluation(USER_ID, 4))
                .isInstanceOf(EvaluationConflictException.class);
    }

    @Test
    void 前回のプランナー評価は_枝番がいちばん大きい行の点数と_その行のコメントを返す() {
        PlannerEvaluation latest = new PlannerEvaluation(PLANNER_ID, USER_ID, PLAN_ID, 2, 4, null, LocalDate.now());
        ReflectionTestUtils.setField(latest, "evalId", 30L);
        when(plannerEvaluationRepository.findFirstByPlanIdOrderByEvalSeqDesc(PLAN_ID)).thenReturn(Optional.of(latest));
        when(evalCommentRepository.findFirstByEvalIdOrderByCommentIdDesc(30L))
                .thenReturn(Optional.of(new EvalComment(30L, "前回のコメント", LocalDateTime.now())));

        assertThat(service.findLatestPlannerEvaluation(PLAN_ID))
                .contains(new LatestPlannerEvaluation(4, "前回のコメント"));
    }

    @Test
    void 前回のプランナー評価にコメントが無いときは_コメントは空で返す() {
        PlannerEvaluation latest = new PlannerEvaluation(PLANNER_ID, USER_ID, PLAN_ID, 1, 3, null, LocalDate.now());
        ReflectionTestUtils.setField(latest, "evalId", 31L);
        when(plannerEvaluationRepository.findFirstByPlanIdOrderByEvalSeqDesc(PLAN_ID)).thenReturn(Optional.of(latest));
        when(evalCommentRepository.findFirstByEvalIdOrderByCommentIdDesc(31L)).thenReturn(Optional.empty());

        assertThat(service.findLatestPlannerEvaluation(PLAN_ID))
                .contains(new LatestPlannerEvaluation(3, null));
    }

    @Test
    void 評価がまだ無いプランは_前回のプランナー評価もアプリ評価も空で返す() {
        when(plannerEvaluationRepository.findFirstByPlanIdOrderByEvalSeqDesc(PLAN_ID)).thenReturn(Optional.empty());
        when(appEvaluationRepository.findFirstByPlanIdOrderByEvalSeqDesc(PLAN_ID)).thenReturn(Optional.empty());

        assertThat(service.findLatestPlannerEvaluation(PLAN_ID)).isEmpty();
        assertThat(service.findLatestAppScore(PLAN_ID)).isEmpty();
    }

    @Test
    void 前回のアプリ評価は_枝番がいちばん大きい行の点数を返す() {
        when(appEvaluationRepository.findFirstByPlanIdOrderByEvalSeqDesc(PLAN_ID))
                .thenReturn(Optional.of(new AppEvaluation(USER_ID, PLAN_ID, 2, 5, LocalDate.now())));

        assertThat(service.findLatestAppScore(PLAN_ID)).contains(5);
    }

    @Test
    void 評価できない理由の3つの文は_どれも40字以内() {
        for (String reason : new String[] {
                EvaluationService.NO_PLAN_MESSAGE,
                EvaluationService.NOT_AGREED_MESSAGE,
                EvaluationService.NO_PLANNER_MESSAGE}) {
            assertThat(reason.codePointCount(0, reason.length())).isLessThanOrEqualTo(40);
        }
    }

    /** 顧客の最新のプランが、合意済みで担当プランナーがいる状態にする。 */
    private void stubAgreedPlan() {
        when(planRepository.findFirstByUserIdOrderByCreatedAtDesc(USER_ID))
                .thenReturn(Optional.of(plan(PlanStatus.AGREED, PLANNER_ID)));
    }

    /** 保存のときに DB が決める EVAL_ID の代わりに、保存されたプランナー評価へ 20 を入れる偽物の動き。 */
    private void stubPlannerSave() {
        when(plannerEvaluationRepository.save(any(PlannerEvaluation.class))).thenAnswer(invocation -> {
            PlannerEvaluation evaluation = invocation.getArgument(0);
            ReflectionTestUtils.setField(evaluation, "evalId", 20L);
            return evaluation;
        });
    }

    private Plan plan(PlanStatus status, Long plannerId) {
        Plan plan = new Plan();
        ReflectionTestUtils.setField(plan, "planId", PLAN_ID);
        plan.setUserId(USER_ID);
        plan.setPlannerId(plannerId);
        plan.setStatus(status);
        return plan;
    }
}
