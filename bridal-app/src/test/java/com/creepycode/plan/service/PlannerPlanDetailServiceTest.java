package com.creepycode.plan.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import com.creepycode.auth.entity.User;
import com.creepycode.auth.entity.UserRole;
import com.creepycode.auth.repository.UserRepository;
import com.creepycode.hearing.dto.HearingAnswerItemView;
import com.creepycode.hearing.entity.AiChatMessage;
import com.creepycode.hearing.service.AiChatService;
import com.creepycode.plan.dto.MyPlanView;
import com.creepycode.plan.dto.PlanEditInput;
import com.creepycode.plan.dto.PlanEditView;
import com.creepycode.plan.dto.PlannerChatMessageView;
import com.creepycode.plan.dto.PlannerPlanDetail;
import com.creepycode.plan.entity.Plan;
import com.creepycode.plan.entity.PlanRevision;
import com.creepycode.plan.entity.PlanStatus;
import com.creepycode.plan.repository.PlanRepository;
import com.creepycode.plan.repository.PlanRevisionRepository;
import com.fasterxml.jackson.databind.ObjectMapper;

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
    private PlanRevisionRepository planRevisionRepository;

    @Captor
    private ArgumentCaptor<List<PlanRevision>> revisionsCaptor;

    @Mock
    private UserRepository userRepository;

    @Mock
    private MyPlanService myPlanService;

    @Mock
    private AiChatService aiChatService;

    @Mock
    private ConversationLogService conversationLogService;

    @Mock
    private SimilarCaseService similarCaseService;

    // 実物の JSON の読み書きを使う（保存する JSON の形を、マイプランと同じ読み方で確かめるため）
    @Spy
    private PlanDraftJson draftJson = new PlanDraftJson(new ObjectMapper());

    private PlannerPlanDetailService service;

    private Plan plan;
    private MyPlanView view;

    @BeforeEach
    void setUp() {
        PlanAccessService planAccessService = new PlanAccessService(planRepository, userRepository);
        service = new PlannerPlanDetailService(planAccessService, planRepository, planRevisionRepository,
                userRepository, myPlanService, aiChatService, conversationLogService, similarCaseService, draftJson);

        User activePlanner = new User();
        activePlanner.setRole(UserRole.PLANNER);
        Mockito.lenient().when(userRepository.findByUserIdAndRoleAndDeletedAtIsNull(PLANNER_ID, UserRole.PLANNER))
                .thenReturn(Optional.of(activePlanner));
        // 「担当外」のテストは、削除されていない別のプランナーが、担当 ID の違いで断られるところまで通す
        // （削除済み・プランナー以外で断られる場合は PlanAccessServiceTest で確かめている）
        User otherPlanner = new User();
        otherPlanner.setRole(UserRole.PLANNER);
        Mockito.lenient().when(userRepository.findByUserIdAndRoleAndDeletedAtIsNull(OTHER_PLANNER_ID, UserRole.PLANNER))
                .thenReturn(Optional.of(otherPlanner));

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
        when(myPlanService.buildPlannerView(plan)).thenReturn(view);

        PlannerPlanDetail detail = service.findDetail(PLANNER_ID, PLAN_ID);

        assertThat(detail.planId()).isEqualTo(PLAN_ID);
        assertThat(detail.customerName()).isEqualTo("山田 花子");
        assertThat(detail.statusLabel()).isEqualTo("お客様がAI提案を確認中");
        assertThat(detail.updatedAt()).isEqualTo(UPDATED_AT);
        assertThat(detail.draft()).isEqualTo(view);
    }

    @Test
    void 担当のプランは会話履歴mdの本文を返す() {
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan));
        givenCustomer("山田 花子", null);
        when(myPlanService.buildPlannerView(plan)).thenReturn(view);
        when(conversationLogService.readContent(PLAN_ID)).thenReturn("# 会話履歴（プラン 10）");

        PlannerPlanDetail detail = service.findDetail(PLANNER_ID, PLAN_ID);

        assertThat(detail.conversationLog()).isEqualTo("# 会話履歴（プラン 10）");
        verify(conversationLogService).readContent(PLAN_ID);
    }

    @Test
    void 担当のプランだけ類似事例の取得を呼ぶ() {
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan));
        givenCustomer("山田 花子", null);
        when(myPlanService.buildPlannerView(plan)).thenReturn(view);

        service.findDetail(PLANNER_ID, PLAN_ID);

        verify(similarCaseService).findForPlan(plan);
    }

    @Test
    void お客様が見つからないときは_名前を_不明_にする() {
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan));
        when(userRepository.findById(CUSTOMER_ID)).thenReturn(Optional.empty());
        when(myPlanService.buildPlannerView(plan)).thenReturn(view);

        assertThat(service.findDetail(PLANNER_ID, PLAN_ID).customerName()).isEqualTo("（不明）");
    }

    @Test
    void 削除済みのお客様は_名前を_不明_にする() {
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan));
        givenCustomer("山田 花子", LocalDateTime.of(2026, 9, 1, 0, 0));
        when(myPlanService.buildPlannerView(plan)).thenReturn(view);

        assertThat(service.findDetail(PLANNER_ID, PLAN_ID).customerName()).isEqualTo("（不明）");
    }

    @Test
    void 削除されたプランナーは_PLANNER_IDが一致しても404の例外にし_中身を読まない() {
        when(userRepository.findByUserIdAndRoleAndDeletedAtIsNull(PLANNER_ID, UserRole.PLANNER))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.findDetail(PLANNER_ID, PLAN_ID))
                .isInstanceOf(PlanNotFoundException.class);
        verify(myPlanService, never()).buildView(any());
        verify(conversationLogService, never()).readContent(any());
    }

    @Test
    void findSummaryは_担当プランの顧客名と状態だけを返し_重い材料は読まない() {
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan));
        givenCustomer("山田 花子", null);

        var summary = service.findSummary(PLANNER_ID, PLAN_ID);

        assertThat(summary.planId()).isEqualTo(PLAN_ID);
        assertThat(summary.customerName()).isEqualTo("山田 花子");
        assertThat(summary.statusLabel()).isEqualTo("お客様がAI提案を確認中");
        verify(myPlanService, never()).buildView(any());
        verify(aiChatService, never()).findAnswerItems(any());
        verify(aiChatService, never()).findHistory(any());
        verify(conversationLogService, never()).readContent(any());
    }

    @Test
    void 担当外のプランは_404の例外にして_中身を読まない() {
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan));

        assertThatThrownBy(() -> service.findDetail(OTHER_PLANNER_ID, PLAN_ID))
                .isInstanceOf(PlanNotFoundException.class);
        verify(myPlanService, never()).buildPlannerView(any());
        verify(userRepository, never()).findById(any());
        verify(conversationLogService, never()).readContent(any());
        verify(similarCaseService, never()).findForPlan(any());
    }

    @Test
    void 存在しないプランは_404の例外にする() {
        when(planRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.findDetail(PLANNER_ID, 99L))
                .isInstanceOf(PlanNotFoundException.class);
        verify(myPlanService, never()).buildPlannerView(any());
    }

    @Test
    void 担当未定のプランは_plannerIdがnullでも_404の例外にする() {
        plan.setPlannerId(null);
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan));

        assertThatThrownBy(() -> service.findDetail(PLANNER_ID, PLAN_ID))
                .isInstanceOf(PlanNotFoundException.class);
        verify(myPlanService, never()).buildPlannerView(any());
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
    void 会話は_深掘りかどうかを持ち_飛ばした質問は飛ばしたと書く() {
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan));
        givenCustomer("山田 花子", null);
        when(myPlanService.buildPlannerView(plan)).thenReturn(view);
        LocalDateTime ask = LocalDateTime.of(2026, 10, 1, 9, 0);
        LocalDateTime skipped = LocalDateTime.of(2026, 10, 1, 9, 1);
        LocalDateTime question = LocalDateTime.of(2026, 10, 1, 9, 2);
        AiChatMessage deepDiveSkip = chat(AiChatMessage.ROLE_USER, AiChatService.SKIP_TEXT, skipped);
        deepDiveSkip.setMode(AiChatMessage.MODE_DEEPDIVE);
        AiChatMessage deepDiveAsk = chat(AiChatMessage.ROLE_AI, "挙式の雰囲気は？", ask);
        deepDiveAsk.setMode(AiChatMessage.MODE_DEEPDIVE);
        when(aiChatService.findHistory(CUSTOMER_ID)).thenReturn(List.of(
                deepDiveAsk, deepDiveSkip, chat(AiChatMessage.ROLE_USER, "式場の雰囲気を知りたいです", question)));

        PlannerPlanDetail detail = service.findDetail(PLANNER_ID, PLAN_ID);

        assertThat(detail.messages()).containsExactly(
                new PlannerChatMessageView("AI", ask, "挙式の雰囲気は？", true),
                new PlannerChatMessageView("お客様", skipped, "（この質問は飛ばした）", true),
                new PlannerChatMessageView("お客様", question, "式場の雰囲気を知りたいです", false));
    }

    @Test
    void 担当のプランは_そのお客様のかんたん質問の答えを読んで返す() {
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan));
        givenCustomer("山田 花子", null);
        when(myPlanService.buildPlannerView(plan)).thenReturn(view);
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
        when(myPlanService.buildPlannerView(plan)).thenReturn(view);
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
        when(myPlanService.buildPlannerView(plan)).thenReturn(view);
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
        when(myPlanService.buildPlannerView(plan)).thenReturn(view);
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

    @Test
    void 準備中の担当プランは_3項目を作業中の版と詳細プランに保存し_更新日時を入れる() {
        plan.setStatus(PlanStatus.PLANNER_PREPARING);
        plan.setAiDraft("お客様に見せている大枠");
        plan.setValueSummary("お客様に見せている価値観の要点");
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan));

        service.save(PLANNER_ID, PLAN_ID, new PlanEditInput(validDraftJson(), validValuesJson(), "  詳細プランです  "));

        verify(planRepository).save(plan);
        assertThat(plan.getPlannerPlan()).isEqualTo("詳細プランです");
        assertThat(draftJson.readDraft(plan.getEditingAiDraft()).items()).hasSize(11);
        assertThat(draftJson.readValues(plan.getEditingValueSummary()).important()).hasSize(1);
        assertThat(plan.getUpdatedAt()).isAfter(UPDATED_AT);
    }

    @Test
    void 保存しても_お客様に見せている大枠と価値観の要点は変えない() {
        plan.setStatus(PlanStatus.PLANNER_PREPARING);
        plan.setAiDraft("お客様に見せている大枠");
        plan.setValueSummary("お客様に見せている価値観の要点");
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan));

        service.save(PLANNER_ID, PLAN_ID, validInput());

        assertThat(plan.getAiDraft()).isEqualTo("お客様に見せている大枠");
        assertThat(plan.getValueSummary()).isEqualTo("お客様に見せている価値観の要点");
    }

    @Test
    void 二回目の保存では_作業中の版と比べて修正履歴を記録する() {
        plan.setStatus(PlanStatus.PLANNER_PREPARING);
        plan.setAiDraft("お客様に見せている大枠");
        plan.setValueSummary("お客様に見せている価値観の要点");
        plan.setEditingAiDraft(savedDraftJson());
        plan.setEditingValueSummary("前に保存した価値観の要点");
        plan.setPlannerPlan("詳細プラン");
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan));

        service.save(PLANNER_ID, PLAN_ID, validInput());

        // 大枠は作業中の版と同じなので記録しない。価値観の要点は、作業中の版からの変化として記録する
        List<PlanRevision> revisions = savedRevisions();
        assertThat(revisions).hasSize(1);
        assertThat(revisions.get(0).getFieldName()).isEqualTo("VALUE_SUMMARY");
        assertThat(revisions.get(0).getBeforeText()).isEqualTo("前に保存した価値観の要点");
        assertThat(revisions.get(0).getAfterText()).isEqualTo(savedValuesJson());
    }

    @Test
    void 詳細プランが空なら_空として保存する() {
        plan.setStatus(PlanStatus.PLANNER_PREPARING);
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan));

        service.save(PLANNER_ID, PLAN_ID, new PlanEditInput(validDraftJson(), validValuesJson(), "   "));

        assertThat(plan.getPlannerPlan()).isNull();
        verify(planRepository).save(plan);
    }

    @Test
    void 担当外のプランは_404の例外にして_保存の処理を呼ばない() {
        plan.setStatus(PlanStatus.PLANNER_PREPARING);
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan));

        assertThatThrownBy(() -> service.save(OTHER_PLANNER_ID, PLAN_ID, validInput()))
                .isInstanceOf(PlanNotFoundException.class);
        verify(planRepository, never()).save(any());
    }

    @Test
    void 存在しないプランは_404の例外にして_保存の処理を呼ばない() {
        when(planRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.save(PLANNER_ID, 99L, validInput()))
                .isInstanceOf(PlanNotFoundException.class);
        verify(planRepository, never()).save(any());
    }

    @Test
    void 準備中以外のプランは_保存せず_理由の例外にする() {
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan));
        for (PlanStatus status : List.of(PlanStatus.CREATING, PlanStatus.CUSTOMER_DRAFT_REVIEW,
                PlanStatus.PLANNER_ASSIGNING, PlanStatus.CUSTOMER_REVIEWING, PlanStatus.AGREED)) {
            plan.setStatus(status);

            assertThatThrownBy(() -> service.save(PLANNER_ID, PLAN_ID, validInput()))
                    .isInstanceOf(PlanEditException.class)
                    .hasMessage("担当プランナーが準備中のプランだけ編集できます");
        }
        verify(planRepository, never()).save(any());
    }

    @Test
    void 入力が上限を超えたら_保存せず_理由の例外にする() {
        plan.setStatus(PlanStatus.PLANNER_PREPARING);
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan));
        String tooLong = "あ".repeat(PlannerPlanDetailService.MAX_EDIT_LENGTH + 1);

        assertThatThrownBy(() -> service.save(PLANNER_ID, PLAN_ID,
                new PlanEditInput(validDraftJson(), validValuesJson(), tooLong)))
                .isInstanceOf(PlanEditException.class)
                .hasMessage("詳細プランは" + PlannerPlanDetailService.MAX_EDIT_LENGTH + "文字以内で入力してください");
        verify(planRepository, never()).save(any());
    }

    @Test
    void 上限ちょうどの詳細プランは_保存できる() {
        plan.setStatus(PlanStatus.PLANNER_PREPARING);
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan));
        String exact = "あ".repeat(PlannerPlanDetailService.MAX_EDIT_LENGTH);

        service.save(PLANNER_ID, PLAN_ID, new PlanEditInput(validDraftJson(), validValuesJson(), exact));

        assertThat(plan.getPlannerPlan()).isEqualTo(exact);
        verify(planRepository).save(plan);
    }

    @Test
    void 大枠のJSONが読めないときは_保存せず_理由の例外にする() {
        plan.setStatus(PlanStatus.PLANNER_PREPARING);
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan));

        assertThatThrownBy(() -> service.save(PLANNER_ID, PLAN_ID,
                new PlanEditInput("{読めない", validValuesJson(), "")))
                .isInstanceOf(PlanEditException.class)
                .hasMessageStartingWith("プランの大枠の形が正しくありません");
        assertThatThrownBy(() -> service.save(PLANNER_ID, PLAN_ID,
                new PlanEditInput("{\"items\":[]}", validValuesJson(), "")))
                .isInstanceOf(PlanEditException.class)
                .hasMessageStartingWith("プランの大枠の形が正しくありません");
        verify(planRepository, never()).save(any());
    }

    @Test
    void 価値観の要点のJSONが読めないときは_保存せず_理由の例外にする() {
        plan.setStatus(PlanStatus.PLANNER_PREPARING);
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan));

        assertThatThrownBy(() -> service.save(PLANNER_ID, PLAN_ID,
                new PlanEditInput(validDraftJson(), "{\"important\":[]}", "")))
                .isInstanceOf(PlanEditException.class)
                .hasMessageStartingWith("お客様の価値観の要点の形が正しくありません");
        verify(planRepository, never()).save(any());
    }

    @Test
    void 大枠と価値観の要点が空のときは_保存せず_理由の例外にする() {
        plan.setStatus(PlanStatus.PLANNER_PREPARING);
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan));

        assertThatThrownBy(() -> service.save(PLANNER_ID, PLAN_ID, new PlanEditInput("", validValuesJson(), "")))
                .isInstanceOf(PlanEditException.class)
                .hasMessage("プランの大枠を入力してください");
        assertThatThrownBy(() -> service.save(PLANNER_ID, PLAN_ID, new PlanEditInput(validDraftJson(), null, "")))
                .isInstanceOf(PlanEditException.class)
                .hasMessage("お客様の価値観の要点を入力してください");
        verify(planRepository, never()).save(any());
    }

    @Test
    void 編集欄は_準備中のときだけ_編集できると返し_保存されている文字を出す() {
        plan.setStatus(PlanStatus.PLANNER_PREPARING);
        plan.setAiDraft("{\"a\":1}");
        plan.setValueSummary("{\"b\":2}");
        plan.setPlannerPlan("詳細です");
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan));

        PlanEditView edit = service.findEdit(PLANNER_ID, PLAN_ID);

        assertThat(edit).isEqualTo(new PlanEditView(PLAN_ID, true, "{\"a\":1}", "{\"b\":2}", "詳細です"));
    }

    @Test
    void 編集欄は_作業中の版があれば_それを出す() {
        plan.setStatus(PlanStatus.PLANNER_PREPARING);
        plan.setAiDraft("{\"a\":1}");
        plan.setValueSummary("{\"b\":2}");
        plan.setEditingAiDraft("{\"a\":9}");
        plan.setEditingValueSummary("{\"b\":9}");
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan));

        PlanEditView edit = service.findEdit(PLANNER_ID, PLAN_ID);

        assertThat(edit.aiDraft()).isEqualTo("{\"a\":9}");
        assertThat(edit.valueSummary()).isEqualTo("{\"b\":9}");
    }

    @Test
    void 準備中以外の編集欄は_編集できないと返す() {
        plan.setStatus(PlanStatus.CUSTOMER_REVIEWING);
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan));

        assertThat(service.findEdit(PLANNER_ID, PLAN_ID).editable()).isFalse();
    }

    @Test
    void 担当外のプランは_編集欄も読まない() {
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan));

        assertThatThrownBy(() -> service.findEdit(OTHER_PLANNER_ID, PLAN_ID))
                .isInstanceOf(PlanNotFoundException.class);
    }

    @Test
    void 変わった項目だけ_修正履歴を1行記録する() {
        plan.setStatus(PlanStatus.PLANNER_PREPARING);
        plan.setAiDraft(savedDraftJson());
        plan.setValueSummary(savedValuesJson());
        plan.setPlannerPlan("旧い詳細プラン");
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan));

        service.save(PLANNER_ID, PLAN_ID, new PlanEditInput(validDraftJson(), validValuesJson(), "新しい詳細プラン"));

        List<PlanRevision> revisions = savedRevisions();
        assertThat(revisions).hasSize(1);
        PlanRevision revision = revisions.get(0);
        assertThat(revision.getPlanId()).isEqualTo(PLAN_ID);
        assertThat(revision.getEditorId()).isEqualTo(PLANNER_ID);
        assertThat(revision.getFieldName()).isEqualTo("PLANNER_PLAN");
        assertThat(revision.getBeforeText()).isEqualTo("旧い詳細プラン");
        assertThat(revision.getAfterText()).isEqualTo("新しい詳細プラン");
        assertThat(revision.getEditedAt()).isEqualTo(plan.getUpdatedAt());
    }

    @Test
    void 何も変わらなければ_修正履歴を記録しない() {
        plan.setStatus(PlanStatus.PLANNER_PREPARING);
        plan.setAiDraft(savedDraftJson());
        plan.setValueSummary(savedValuesJson());
        plan.setPlannerPlan("同じ詳細プラン");
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan));

        service.save(PLANNER_ID, PLAN_ID, new PlanEditInput(validDraftJson(), validValuesJson(), " 同じ詳細プラン "));

        verify(planRepository).save(plan);
        verify(planRevisionRepository, never()).saveAll(any());
    }

    @Test
    void 空の詳細プランと_NULLは同じとみなし_修正履歴を記録しない() {
        plan.setStatus(PlanStatus.PLANNER_PREPARING);
        plan.setAiDraft(savedDraftJson());
        plan.setValueSummary(savedValuesJson());
        plan.setPlannerPlan(null);
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan));

        service.save(PLANNER_ID, PLAN_ID, new PlanEditInput(validDraftJson(), validValuesJson(), "   "));

        assertThat(plan.getPlannerPlan()).isNull();
        verify(planRevisionRepository, never()).saveAll(any());
    }

    @Test
    void 詳細プランを空にしたときは_修正後の内容をNULLで記録する() {
        plan.setStatus(PlanStatus.PLANNER_PREPARING);
        plan.setAiDraft(savedDraftJson());
        plan.setValueSummary(savedValuesJson());
        plan.setPlannerPlan("消す詳細プラン");
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan));

        service.save(PLANNER_ID, PLAN_ID, new PlanEditInput(validDraftJson(), validValuesJson(), ""));

        List<PlanRevision> revisions = savedRevisions();
        assertThat(revisions).hasSize(1);
        assertThat(revisions.get(0).getFieldName()).isEqualTo("PLANNER_PLAN");
        assertThat(revisions.get(0).getBeforeText()).isEqualTo("消す詳細プラン");
        assertThat(revisions.get(0).getAfterText()).isNull();
    }

    @Test
    void 三つの項目とも変わったら_項目の順に三行記録する() {
        plan.setStatus(PlanStatus.PLANNER_PREPARING);
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan));

        service.save(PLANNER_ID, PLAN_ID, validInput());

        List<PlanRevision> revisions = savedRevisions();
        assertThat(revisions).extracting(PlanRevision::getFieldName)
                .containsExactly("AI_DRAFT", "VALUE_SUMMARY", "PLANNER_PLAN");
        assertThat(revisions).extracting(PlanRevision::getBeforeText).containsOnlyNulls();
        assertThat(revisions.get(0).getAfterText()).isEqualTo(savedDraftJson());
        assertThat(revisions.get(1).getAfterText()).isEqualTo(savedValuesJson());
        assertThat(revisions.get(2).getAfterText()).isEqualTo("詳細プラン");
    }

    @Test
    void 担当外のプランは_修正履歴も記録しない() {
        plan.setStatus(PlanStatus.PLANNER_PREPARING);
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan));

        assertThatThrownBy(() -> service.save(OTHER_PLANNER_ID, PLAN_ID, validInput()))
                .isInstanceOf(PlanNotFoundException.class);
        verify(planRevisionRepository, never()).saveAll(any());
    }

    @Test
    void 準備中以外のプランは_修正履歴も記録しない() {
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan));
        plan.setStatus(PlanStatus.CUSTOMER_REVIEWING);

        assertThatThrownBy(() -> service.save(PLANNER_ID, PLAN_ID, validInput()))
                .isInstanceOf(PlanEditException.class);
        verify(planRepository, never()).save(any());
        verify(planRevisionRepository, never()).saveAll(any());
    }

    @Test
    void 入力が正しくないときは_修正履歴も記録しない() {
        plan.setStatus(PlanStatus.PLANNER_PREPARING);
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan));

        assertThatThrownBy(() -> service.save(PLANNER_ID, PLAN_ID,
                new PlanEditInput("{読めない", validValuesJson(), "詳細プラン")))
                .isInstanceOf(PlanEditException.class);
        verify(planRepository, never()).save(any());
        verify(planRevisionRepository, never()).saveAll(any());
    }

    @Test
    void 準備中の担当プランは_提出すると_条件付きの更新で確認中にする() {
        plan.setStatus(PlanStatus.PLANNER_PREPARING);
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan));
        when(planRepository.submitIfPreparing(eq(PLAN_ID), eq(PLANNER_ID), eq(PlanStatus.PLANNER_PREPARING),
                eq(PlanStatus.CUSTOMER_REVIEWING), any())).thenReturn(1);

        service.submit(PLANNER_ID, PLAN_ID);

        verify(planRepository).submitIfPreparing(eq(PLAN_ID), eq(PLANNER_ID), eq(PlanStatus.PLANNER_PREPARING),
                eq(PlanStatus.CUSTOMER_REVIEWING), any());
    }

    @Test
    void 準備中以外のプランは_提出せず_理由の例外にする() {
        plan.setStatus(PlanStatus.CUSTOMER_REVIEWING);
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan));

        assertThatThrownBy(() -> service.submit(PLANNER_ID, PLAN_ID))
                .isInstanceOf(PlanEditException.class)
                .hasMessage(PlannerPlanDetailService.NOT_SUBMITTABLE_MESSAGE);
        verify(planRepository, never()).submitIfPreparing(any(), any(), any(), any(), any());
    }

    @Test
    void 確かめたあとに状態が変わっていたら_理由の例外にする() {
        // 二重に押した・同時に押したときは、条件付きの更新が 0 件になる
        plan.setStatus(PlanStatus.PLANNER_PREPARING);
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan));
        when(planRepository.submitIfPreparing(any(), any(), any(), any(), any())).thenReturn(0);

        assertThatThrownBy(() -> service.submit(PLANNER_ID, PLAN_ID))
                .isInstanceOf(PlanEditException.class)
                .hasMessage(PlannerPlanDetailService.NOT_SUBMITTABLE_MESSAGE);
    }

    @Test
    void 担当外のプランは_404の例外にして_提出しない() {
        plan.setStatus(PlanStatus.PLANNER_PREPARING);
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan));

        assertThatThrownBy(() -> service.submit(OTHER_PLANNER_ID, PLAN_ID))
                .isInstanceOf(PlanNotFoundException.class);
        verify(planRepository, never()).submitIfPreparing(any(), any(), any(), any(), any());
    }

    @Test
    void 存在しないプランは_404の例外にして_提出しない() {
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.submit(PLANNER_ID, PLAN_ID))
                .isInstanceOf(PlanNotFoundException.class);
        verify(planRepository, never()).submitIfPreparing(any(), any(), any(), any(), any());
    }

    /** 保存されたときの修正履歴の一覧（1回の保存で1回だけ saveAll される）。 */
    private List<PlanRevision> savedRevisions() {
        verify(planRevisionRepository).saveAll(revisionsCaptor.capture());
        return revisionsCaptor.getValue();
    }

    /** 保存後の大枠の JSON（保存のたびに読み直して書き直すため、その形）。 */
    private String savedDraftJson() {
        return draftJson.toDraftJson(draftJson.readDraft(validDraftJson()));
    }

    /** 保存後の価値観の要点の JSON（保存のたびに読み直して書き直すため、その形）。 */
    private String savedValuesJson() {
        return draftJson.toValuesJson(draftJson.readValues(validValuesJson()));
    }

    private PlanEditInput validInput() {
        return new PlanEditInput(validDraftJson(), validValuesJson(), "詳細プラン");
    }

    /** 11項目そろった、読める大枠の JSON。 */
    private String validDraftJson() {
        List<PlanDraft.Item> items = Arrays.stream(PlanItem.values())
                .map(item -> new PlanDraft.Item(item, "提案です", "理由です"))
                .toList();
        return draftJson.toDraftJson(new PlanDraft(items));
    }

    /** 大事にしていること1件・削ってよい順1件の、読める価値観の要点の JSON。 */
    private String validValuesJson() {
        return draftJson.toValuesJson(new ValueSummary(
                List.of(new ValueSummary.Point("写真", "思い出を残したい")), List.of(), List.of("引出物")));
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
