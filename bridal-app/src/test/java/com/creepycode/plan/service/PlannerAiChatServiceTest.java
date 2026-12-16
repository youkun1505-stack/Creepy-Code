package com.creepycode.plan.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.creepycode.auth.entity.User;
import com.creepycode.auth.entity.UserRole;
import com.creepycode.auth.repository.UserRepository;
import com.creepycode.common.ai.AiClient;
import com.creepycode.common.ai.ChatTurn;
import com.creepycode.common.exception.AiException;
import com.creepycode.hearing.dto.HearingAnswerItemView;
import com.creepycode.hearing.entity.AiChatMessage;
import com.creepycode.hearing.service.AiChatService;
import com.creepycode.plan.entity.Plan;
import com.creepycode.plan.entity.PlanStatus;
import com.creepycode.plan.repository.PlanRepository;

/**
 * プランナー向けの AI チャットの Service のテスト。DB は使わず、Repository と AI は偽物にする。
 * 担当の確かめは、実物の PlanAccessService を通して確かめる。
 */
class PlannerAiChatServiceTest {

    private static final Long PLANNER_ID = 2L;
    private static final Long OTHER_PLANNER_ID = 9L;
    private static final Long PLAN_ID = 10L;
    private static final Long CUSTOMER_ID = 1L;

    private final PlanRepository planRepository = mock(PlanRepository.class);
    private final UserRepository userRepository = mock(UserRepository.class);
    private final AiClient aiClient = mock(AiClient.class);
    private final AiChatService aiChatService = mock(AiChatService.class);

    private final PlanAccessService planAccessService = new PlanAccessService(planRepository, userRepository);

    private final PlannerAiChatService service = new PlannerAiChatService(planAccessService, aiClient,
            aiChatService);

    @BeforeEach
    void setUp() {
        User activePlanner = new User();
        activePlanner.setRole(UserRole.PLANNER);
        when(userRepository.findByUserIdAndRoleAndDeletedAtIsNull(PLANNER_ID, UserRole.PLANNER))
                .thenReturn(Optional.of(activePlanner));
        // 既定では、かんたん質問の回答は無い
        when(aiChatService.findAnswerItems(CUSTOMER_ID)).thenReturn(List.of());
    }

    @Test
    void 担当プランナーの発言にAIの返事を返し会話は保存しない() {
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(assignedPlan(PLANNER_ID)));
        when(aiClient.generateReply(anyString(), anyList())).thenReturn("  返事です  ");

        String reply = service.sendMessage(PLANNER_ID, PLAN_ID, "提案を考えたいです", List.of());

        assertThat(reply).isEqualTo("返事です");
        List<ChatTurn> turns = capturedTurns();
        assertThat(turns).containsExactly(new ChatTurn(AiChatMessage.ROLE_USER, "提案を考えたいです"));
        // 会話は保存しない（プランも書き換えない）
        verify(planRepository, never()).save(any());
    }

    @Test
    void 担当外のプランはAIを呼ばずにPlanNotFoundExceptionになる() {
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(assignedPlan(OTHER_PLANNER_ID)));

        assertThatThrownBy(() -> service.sendMessage(PLANNER_ID, PLAN_ID, "相談", List.of()))
                .isInstanceOf(PlanNotFoundException.class);
        verifyNoInteractions(aiClient);
    }

    @Test
    void 存在しないプランはAIを呼ばずにPlanNotFoundExceptionになる() {
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.sendMessage(PLANNER_ID, PLAN_ID, "相談", List.of()))
                .isInstanceOf(PlanNotFoundException.class);
        verifyNoInteractions(aiClient);
    }

    @Test
    void 担当未定のプランはAIを呼ばずにPlanNotFoundExceptionになる() {
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(assignedPlan(null)));

        assertThatThrownBy(() -> service.sendMessage(PLANNER_ID, PLAN_ID, "相談", List.of()))
                .isInstanceOf(PlanNotFoundException.class);
        verifyNoInteractions(aiClient);
    }

    @Test
    void 削除されたプランナーはPLANNER_IDが一致してもAIを呼ばずにPlanNotFoundExceptionになる() {
        when(userRepository.findByUserIdAndRoleAndDeletedAtIsNull(PLANNER_ID, UserRole.PLANNER))
                .thenReturn(Optional.empty());
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(assignedPlan(PLANNER_ID)));

        assertThatThrownBy(() -> service.sendMessage(PLANNER_ID, PLAN_ID, "相談", List.of()))
                .isInstanceOf(PlanNotFoundException.class);
        verifyNoInteractions(aiClient);
    }

    @Test
    void プランナーのIDが無いときはAIを呼ばずにPlanNotFoundExceptionになる() {
        assertThatThrownBy(() -> service.sendMessage(null, PLAN_ID, "相談", List.of()))
                .isInstanceOf(PlanNotFoundException.class);
        verifyNoInteractions(aiClient);
    }

    @Test
    void 指示文にプランの材料と状態が入り空のものはまだありませんになる() {
        Plan plan = assignedPlan(PLANNER_ID);
        plan.setAiDraft("{\"draft\":\"大枠テスト\"}");
        plan.setValueSummary("");
        plan.setPlannerPlan(null);
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan));
        when(aiChatService.findAnswerItems(CUSTOMER_ID)).thenReturn(List.of(
                new HearingAnswerItemView("希望日程", "2027年5月1日"),
                new HearingAnswerItemView("好きな雰囲気", "STYLE-SECRET-VALUE")));
        when(aiClient.generateReply(anyString(), anyList())).thenReturn("返事");

        service.sendMessage(PLANNER_ID, PLAN_ID, "相談", List.of());

        String instructions = capturedInstructions();
        assertThat(instructions)
                .contains("今の状態：" + PlanStatus.PLANNER_PREPARING.getPlannerLabel())
                .contains("AI 雛形の大枠：{\"draft\":\"大枠テスト\"}")
                .contains("お客様の価値観の要点：" + PlannerAiChatService.NONE_YET)
                .contains("詳細プラン（担当プランナーの作成中の案）：" + PlannerAiChatService.NONE_YET)
                .contains("希望日程：2027年5月1日");
    }

    @Test
    void 作業中の版があれば_お客様に見せている版ではなく作業中の版を指示文に入れる() {
        Plan plan = assignedPlan(PLANNER_ID);
        plan.setAiDraft("CUSTOMER-DRAFT");
        plan.setValueSummary("CUSTOMER-VALUES");
        plan.setEditingAiDraft("EDITING-DRAFT");
        plan.setEditingValueSummary("EDITING-VALUES");
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan));
        when(aiClient.generateReply(anyString(), anyList())).thenReturn("返事");

        service.sendMessage(PLANNER_ID, PLAN_ID, "相談", List.of());

        assertThat(capturedInstructions())
                .contains("AI 雛形の大枠：EDITING-DRAFT")
                .contains("お客様の価値観の要点：EDITING-VALUES")
                .doesNotContain("CUSTOMER-DRAFT", "CUSTOMER-VALUES");
    }

    @Test
    void 好きな雰囲気はAIの指示文に入らない() {
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(assignedPlan(PLANNER_ID)));
        when(aiChatService.findAnswerItems(CUSTOMER_ID)).thenReturn(List.of(
                new HearingAnswerItemView("好きな雰囲気", "STYLE-SECRET-VALUE")));
        when(aiClient.generateReply(anyString(), anyList())).thenReturn("返事");

        service.sendMessage(PLANNER_ID, PLAN_ID, "相談", List.of());

        assertThat(capturedInstructions())
                .doesNotContain("STYLE-SECRET-VALUE")
                .doesNotContain("好きな雰囲気");
    }

    @Test
    void かんたん質問の回答が無いときはまだありませんと書く() {
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(assignedPlan(PLANNER_ID)));
        when(aiClient.generateReply(anyString(), anyList())).thenReturn("返事");

        service.sendMessage(PLANNER_ID, PLAN_ID, "相談", List.of());

        assertThat(capturedInstructions()).contains("【お客様のかんたん質問の回答】\n" + PlannerAiChatService.NONE_YET + "\n");
    }

    @Test
    void 顧客の氏名とメールは読まず指示文にも入らない() {
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(assignedPlan(PLANNER_ID)));
        when(aiClient.generateReply(anyString(), anyList())).thenReturn("返事");

        service.sendMessage(PLANNER_ID, PLAN_ID, "相談", List.of());

        // 利用者の表を読むのは、担当プランナーが有効かの確かめ（PlanAccessService）の1回だけ。顧客の行は読まない
        verify(userRepository).findByUserIdAndRoleAndDeletedAtIsNull(PLANNER_ID, UserRole.PLANNER);
        verifyNoMoreInteractions(userRepository);
        assertThat(capturedInstructions()).doesNotContain("@");
    }

    @Test
    void 発言が空や空白だけのときはAIを呼ばずにIllegalArgumentExceptionになる() {
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(assignedPlan(PLANNER_ID)));

        assertThatThrownBy(() -> service.sendMessage(PLANNER_ID, PLAN_ID, null, List.of()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.sendMessage(PLANNER_ID, PLAN_ID, "   ", List.of()))
                .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(aiClient);
    }

    @Test
    void 発言が1000字を超えるときはAIを呼ばずにIllegalArgumentExceptionになる() {
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(assignedPlan(PLANNER_ID)));
        String tooLong = "あ".repeat(AiChatService.MAX_LENGTH + 1);

        assertThatThrownBy(() -> service.sendMessage(PLANNER_ID, PLAN_ID, tooLong, List.of()))
                .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(aiClient);
    }

    @Test
    void 発言がちょうど1000字なら受け付ける() {
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(assignedPlan(PLANNER_ID)));
        when(aiClient.generateReply(anyString(), anyList())).thenReturn("返事");
        String exact = "あ".repeat(AiChatService.MAX_LENGTH);

        assertThat(service.sendMessage(PLANNER_ID, PLAN_ID, exact, List.of())).isEqualTo("返事");
    }

    @Test
    void 役割がUSERとAI以外の会話はAIを呼ばずにIllegalArgumentExceptionになる() {
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(assignedPlan(PLANNER_ID)));
        List<ChatTurn> history = List.of(new ChatTurn("ADMIN", "こんにちは"));

        assertThatThrownBy(() -> service.sendMessage(PLANNER_ID, PLAN_ID, "相談", history))
                .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(aiClient);
    }

    @Test
    void 役割が無い会話もAIを呼ばずにIllegalArgumentExceptionになる() {
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(assignedPlan(PLANNER_ID)));
        List<ChatTurn> history = List.of(new ChatTurn(null, "こんにちは"));

        assertThatThrownBy(() -> service.sendMessage(PLANNER_ID, PLAN_ID, "相談", history))
                .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(aiClient);
    }

    @Test
    void それまでの会話は新しい順に最大20件だけ渡す() {
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(assignedPlan(PLANNER_ID)));
        when(aiClient.generateReply(anyString(), anyList())).thenReturn("返事");
        List<ChatTurn> history = new ArrayList<>();
        for (int i = 0; i < 25; i++) {
            history.add(new ChatTurn(i % 2 == 0 ? AiChatMessage.ROLE_USER : AiChatMessage.ROLE_AI, "発言" + i));
        }

        service.sendMessage(PLANNER_ID, PLAN_ID, "今回", history);

        List<ChatTurn> turns = capturedTurns();
        // 直近20件（発言5〜発言24）と今回の発言
        assertThat(turns).hasSize(21);
        assertThat(turns.get(0).content()).isEqualTo("発言5");
        assertThat(turns.get(19).content()).isEqualTo("発言24");
        assertThat(turns.get(20)).isEqualTo(new ChatTurn(AiChatMessage.ROLE_USER, "今回"));
    }

    @Test
    void それまでの会話は合計8000字までに収まる分だけ渡す() {
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(assignedPlan(PLANNER_ID)));
        when(aiClient.generateReply(anyString(), anyList())).thenReturn("返事");
        List<ChatTurn> history = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            // 1000字ずつ。先頭の字で何番目かを見分ける
            history.add(new ChatTurn(AiChatMessage.ROLE_USER, String.valueOf((char) ('a' + i)).repeat(1000)));
        }

        service.sendMessage(PLANNER_ID, PLAN_ID, "今回", history);

        List<ChatTurn> turns = capturedTurns();
        // 新しい8件（1000字×8＝8000字）と今回の発言。9件目（c）より古いものは渡さない
        assertThat(turns).hasSize(9);
        assertThat(turns.get(0).content().charAt(0)).isEqualTo('c');
        assertThat(turns.get(7).content().charAt(0)).isEqualTo('j');
        assertThat(turns.get(8).content()).isEqualTo("今回");
    }

    @Test
    void AIが失敗したときはAiExceptionを投げる() {
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(assignedPlan(PLANNER_ID)));
        when(aiClient.generateReply(anyString(), anyList())).thenThrow(new AiException("ダミーの失敗"));

        assertThatThrownBy(() -> service.sendMessage(PLANNER_ID, PLAN_ID, "相談", List.of()))
                .isInstanceOf(AiException.class);
    }

    @Test
    void AIの返事が空のときはAiExceptionを投げる() {
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(assignedPlan(PLANNER_ID)));
        when(aiClient.generateReply(anyString(), anyList())).thenReturn("   ");

        assertThatThrownBy(() -> service.sendMessage(PLANNER_ID, PLAN_ID, "相談", List.of()))
                .isInstanceOf(AiException.class);
    }

    private static Plan assignedPlan(Long plannerId) {
        Plan plan = new Plan();
        plan.setPlanId(PLAN_ID);
        plan.setUserId(CUSTOMER_ID);
        plan.setPlannerId(plannerId);
        plan.setStatus(PlanStatus.PLANNER_PREPARING);
        plan.setAiDraft("大枠テスト");
        plan.setValueSummary("価値観テスト");
        plan.setPlannerPlan("詳細プラン テスト");
        return plan;
    }

    private String capturedInstructions() {
        ArgumentCaptor<String> instructions = ArgumentCaptor.forClass(String.class);
        verify(aiClient).generateReply(instructions.capture(), anyList());
        return instructions.getValue();
    }

    @SuppressWarnings("unchecked")
    private List<ChatTurn> capturedTurns() {
        ArgumentCaptor<List<ChatTurn>> turns = ArgumentCaptor.forClass(List.class);
        verify(aiClient).generateReply(anyString(), turns.capture());
        return turns.getValue();
    }
}
