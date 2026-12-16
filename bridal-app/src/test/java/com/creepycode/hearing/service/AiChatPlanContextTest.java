package com.creepycode.hearing.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.dao.DataAccessResourceFailureException;

import com.creepycode.auth.entity.User;
import com.creepycode.auth.entity.UserRole;
import com.creepycode.auth.repository.UserRepository;
import com.creepycode.common.ai.AiClient;
import com.creepycode.hearing.entity.OnboardingAnswer;
import com.creepycode.hearing.repository.AiChatMessageRepository;
import com.creepycode.hearing.repository.ArchetypeMasterRepository;
import com.creepycode.hearing.repository.OnboardingAnswerRepository;
import com.creepycode.plan.dto.MyPlanView;
import com.creepycode.plan.entity.Plan;
import com.creepycode.plan.entity.PlanStatus;
import com.creepycode.plan.repository.PlanRepository;
import com.creepycode.plan.service.MyPlanService;
import com.creepycode.plan.service.PlanAccessService;
import com.creepycode.plan.service.PlanDraftJson;
import com.creepycode.plan.service.PlanUserLock;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * 顧客の AI 相談に渡すプランの中身のテスト（#234）。
 * プランの状態ごとに、AI への指示に入る中身が #170 の決定どおりに変わることを、偽の AI が受け取った指示で確かめる。
 * <pre>
 * AI提案確認中・担当プランナーを決めています → AI の大枠と価値観の要点
 * 担当プランナーが準備中・作成中・プランが無い → 渡さない
 * プランナーの提案を確認中・合意済み → 詳細プラン（上限つき）
 * </pre>
 */
@ExtendWith(OutputCaptureExtension.class)
class AiChatPlanContextTest {

    private static final Long USER_ID = 1L;
    private static final Long OTHER_USER_ID = 2L;

    // 指示に入ったかを見分けるための、それぞれの中身の目印
    private static final String DRAFT_MARK = "DRAFT-MARK-森のガーデン";
    private static final String VALUES_MARK = "VALUES-MARK-家族との時間";
    private static final String PLANNER_PLAN_MARK = "PLANNER-PLAN-MARK-詳細プラン";
    private static final String OTHER_MARK = "OTHER-CUSTOMER-MARK";
    private static final String REPLY_MARK = "AI-REPLY-MARK";

    private final AiClient aiClient = mock(AiClient.class);
    private final AiChatMessageRepository chatRepository = mock(AiChatMessageRepository.class);
    private final OnboardingAnswerRepository answerRepository = mock(OnboardingAnswerRepository.class);
    private final ArchetypeMasterRepository archetypeRepository = mock(ArchetypeMasterRepository.class);
    private final HearingVisualService visualService = mock(HearingVisualService.class);
    private final MyPlanService myPlanService = mock(MyPlanService.class);

    private final AiChatService service = new AiChatService(aiClient, chatRepository, answerRepository,
            archetypeRepository, visualService, myPlanService, "dummy");

    private final List<String> sentInstructions = new ArrayList<>();

    @BeforeEach
    void setUp() {
        when(answerRepository.findFirstByUserIdOrderByCreatedAtDesc(anyLong())).thenReturn(Optional.empty());
        when(myPlanService.findPlan(anyLong())).thenReturn(Optional.empty());
        when(aiClient.generateReply(anyString(), anyList())).thenAnswer(invocation -> {
            sentInstructions.add(invocation.getArgument(0));
            return REPLY_MARK;
        });
    }

    @ParameterizedTest
    @EnumSource(value = PlanStatus.class, names = { "CUSTOMER_DRAFT_REVIEW", "PLANNER_ASSIGNING" })
    void AI提案確認中と担当を決めているあいだは_AIの大枠と価値観の要点だけを渡す(PlanStatus status) {
        givenOwnPlan(status, PLANNER_PLAN_MARK);

        service.sendMessage(USER_ID, "相談です");

        assertThat(lastInstructions())
                .contains("【今のプラン（AI が作った提案）】", DRAFT_MARK, VALUES_MARK)
                .doesNotContain(PLANNER_PLAN_MARK, "【今のプラン（担当プランナーの詳細プラン）】");
    }

    @ParameterizedTest
    @EnumSource(value = PlanStatus.class, names = { "CUSTOMER_REVIEWING", "AGREED" })
    void プランナーの提案を確認中と合意済みは_詳細プランだけを渡す(PlanStatus status) {
        givenOwnPlan(status, PLANNER_PLAN_MARK);

        service.sendMessage(USER_ID, "相談です");

        assertThat(lastInstructions())
                .contains("【今のプラン（担当プランナーの詳細プラン）】", PLANNER_PLAN_MARK)
                .doesNotContain(DRAFT_MARK, VALUES_MARK, "【今のプラン（AI が作った提案）】");
        // 詳細プランを渡すときは、大枠の読み込みもしない
        verify(myPlanService, never()).buildView(any());
    }

    @ParameterizedTest
    @EnumSource(value = PlanStatus.class, names = { "PLANNER_PREPARING", "CREATING" })
    void 担当プランナーが準備中と作成中は_プランを渡さない(PlanStatus status) {
        givenOwnPlan(status, PLANNER_PLAN_MARK);

        service.sendMessage(USER_ID, "相談です");

        assertThat(lastInstructions())
                .doesNotContain("【今のプラン", DRAFT_MARK, VALUES_MARK, PLANNER_PLAN_MARK);
        verify(myPlanService, never()).buildView(any());
    }

    @Test
    void プランが無いときは_プランを渡さず_仮のプランも作らない() {
        service.sendMessage(USER_ID, "相談です");

        assertThat(lastInstructions()).doesNotContain("【今のプラン");
    }

    @Test
    void 確認中でも詳細プランが空なら_プランを渡さない() {
        givenOwnPlan(PlanStatus.CUSTOMER_REVIEWING, "   ");

        service.sendMessage(USER_ID, "相談です");

        assertThat(lastInstructions()).doesNotContain("【今のプラン", DRAFT_MARK);
    }

    @Test
    void 画像の頼み方でも_状態に合わせた同じ中身を渡す() {
        givenOwnPlan(PlanStatus.PLANNER_PREPARING, PLANNER_PLAN_MARK);

        service.createImagePrompt(USER_ID);

        assertThat(lastInstructions()).doesNotContain("【今のプラン", DRAFT_MARK, PLANNER_PLAN_MARK);
    }

    @Test
    void 詳細プランが上限を超えたら_上限の字数で切って_切ったことを書き添える() {
        String head = "あ".repeat(AiChatService.MAX_PLANNER_PLAN_CHARS);
        givenOwnPlan(PlanStatus.AGREED, head + "上限を超えた部分");

        service.sendMessage(USER_ID, "相談です");

        assertThat(lastInstructions())
                .contains(head + "\n" + AiChatService.PLANNER_PLAN_CUT_NOTE)
                .doesNotContain("上限を超えた部分");
    }

    @Test
    void 詳細プランが上限ちょうどなら_切らない() {
        String exact = "い".repeat(AiChatService.MAX_PLANNER_PLAN_CHARS);
        givenOwnPlan(PlanStatus.AGREED, exact);

        service.sendMessage(USER_ID, "相談です");

        assertThat(lastInstructions()).contains(exact).doesNotContain(AiChatService.PLANNER_PLAN_CUT_NOTE);
    }

    @Test
    void 上限は文字で数え_絵文字のような2つ分の文字も1字として切る() {
        // 「😀」は Java の char では2つ分。途中で切って壊れた文字にならないことを確かめる
        String head = "😀".repeat(AiChatService.MAX_PLANNER_PLAN_CHARS);

        String text = AiChatService.describePlannerPlan(head + "末尾");

        assertThat(text).contains(head + "\n" + AiChatService.PLANNER_PLAN_CUT_NOTE).doesNotContain("末尾");
    }

    // ---- 本人の確かめ（PlanAccessService）を本物で通すテスト ----
    // MyPlanService と PlanAccessService は本物にし、DB に当たる PlanRepository・UserRepository だけを偽物にする。
    // 偽物の表には、他のお客様のプランと、氏名・メールアドレスの入った利用者の行を置いておく。

    private static final String CUSTOMER_NAME = "山田花子-NAME-MARK";
    private static final String CUSTOMER_EMAIL = "hanako-mark@example.com";

    private final PlanRepository planRepository = mock(PlanRepository.class);
    private final UserRepository userRepository = mock(UserRepository.class);

    /** 本物の MyPlanService（中で本物の PlanAccessService を通る）を使う AiChatService。 */
    private AiChatService serviceWithRealAccessCheck() {
        PlanAccessService planAccessService = new PlanAccessService(planRepository, userRepository);
        MyPlanService realMyPlanService = new MyPlanService(planAccessService, planRepository, answerRepository,
                new PlanDraftJson(new ObjectMapper()), new PlanUserLock());
        return new AiChatService(aiClient, chatRepository, answerRepository, archetypeRepository, visualService,
                realMyPlanService, "dummy");
    }

    /** 削除されていない顧客の行（氏名・メールアドレス入り）を、偽物の利用者の表に置く。 */
    private void givenActiveCustomer(Long userId) {
        User user = new User();
        user.setName(CUSTOMER_NAME);
        user.setEmail(CUSTOMER_EMAIL);
        user.setRole(UserRole.CUSTOMER);
        when(userRepository.findByUserIdAndRoleAndDeletedAtIsNull(userId, UserRole.CUSTOMER))
                .thenReturn(Optional.of(user));
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
    }

    /** 偽物のプランの表に、そのお客様の合意済みのプラン（詳細プラン入り）を置く。 */
    private void givenAgreedPlanInTable(Long userId, String plannerPlan) {
        Plan plan = new Plan();
        plan.setUserId(userId);
        plan.setStatus(PlanStatus.AGREED);
        plan.setPlannerPlan(plannerPlan);
        when(planRepository.findFirstByUserIdOrderByCreatedAtDesc(userId)).thenReturn(Optional.of(plan));
    }

    @Test
    void 他のお客様のプランの文字は_AIに渡る材料に入らない() {
        givenActiveCustomer(USER_ID);
        givenActiveCustomer(OTHER_USER_ID);
        givenAgreedPlanInTable(USER_ID, PLANNER_PLAN_MARK);
        givenAgreedPlanInTable(OTHER_USER_ID, OTHER_MARK);

        serviceWithRealAccessCheck().sendMessage(USER_ID, "相談です");

        assertThat(lastInstructions()).contains(PLANNER_PLAN_MARK).doesNotContain(OTHER_MARK);
        // プランの表は、ログイン中のお客様本人の ID でだけ読む
        verify(planRepository, never()).findFirstByUserIdOrderByCreatedAtDesc(OTHER_USER_ID);
    }

    @Test
    void 本人の確かめを通らないお客様には_表にプランがあってもAIに渡さない() {
        // 削除済み・顧客以外の利用者（findByUserIdAndRoleAndDeletedAtIsNull が空）は、PlanAccessService が断る
        when(userRepository.findByUserIdAndRoleAndDeletedAtIsNull(USER_ID, UserRole.CUSTOMER))
                .thenReturn(Optional.empty());
        givenAgreedPlanInTable(USER_ID, PLANNER_PLAN_MARK);

        serviceWithRealAccessCheck().sendMessage(USER_ID, "相談です");

        assertThat(lastInstructions()).doesNotContain("【今のプラン", PLANNER_PLAN_MARK);
        verify(planRepository, never()).findFirstByUserIdOrderByCreatedAtDesc(any());
    }

    @Test
    void 氏名とメールアドレスは_利用者の表にあってもAIへの指示に入らない() {
        // 材料（かんたん質問の回答と、詳細プラン）をすべてそろえ、利用者の表には氏名・メールアドレスを置いた状態で確かめる
        givenActiveCustomer(USER_ID);
        givenAgreedPlanInTable(USER_ID, PLANNER_PLAN_MARK);
        OnboardingAnswer answer = new OnboardingAnswer();
        answer.setUserId(USER_ID);
        answer.setDesiredDate(LocalDate.of(2027, 5, 1));
        answer.setBudget(3000000);
        when(answerRepository.findFirstByUserIdOrderByCreatedAtDesc(USER_ID)).thenReturn(Optional.of(answer));

        serviceWithRealAccessCheck().sendMessage(USER_ID, "相談です");

        assertThat(lastInstructions())
                .contains(PLANNER_PLAN_MARK)
                .doesNotContain(CUSTOMER_NAME, CUSTOMER_EMAIL, "@");
    }

    @Test
    void AIの返事とプランの本文は_ログに出ない(CapturedOutput output) {
        // 保存に失敗したとき（ログを書く道）も含めて、返事・プラン・発言の本文がログに出ないことを確かめる
        givenOwnPlan(PlanStatus.AGREED, PLANNER_PLAN_MARK);
        when(chatRepository.saveAll(anyList())).thenThrow(new DataAccessResourceFailureException("DB に接続できません"));

        service.sendMessage(USER_ID, "USER-MESSAGE-MARK");

        assertThat(output.getAll())
                .contains("AI相談の発言と返事を保存できませんでした")
                .doesNotContain(REPLY_MARK, PLANNER_PLAN_MARK, "USER-MESSAGE-MARK");
    }

    /** お客様本人のプランを用意する。大枠を読むと、目印入りの大枠と価値観の要点を返す。 */
    private void givenOwnPlan(PlanStatus status, String plannerPlan) {
        Plan plan = new Plan();
        plan.setUserId(USER_ID);
        plan.setStatus(status);
        plan.setAiDraft("{}");
        plan.setValueSummary("{}");
        plan.setPlannerPlan(plannerPlan);
        when(myPlanService.findPlan(USER_ID)).thenReturn(Optional.of(plan));
        when(myPlanService.buildView(plan)).thenReturn(new MyPlanView(status.getLabel(), true,
                List.of(new MyPlanView.Item("concept", "コンセプト", DRAFT_MARK, "理由")),
                List.of(new MyPlanView.Point(VALUES_MARK, "理由")), List.of(), List.of(), false,
                LocalDateTime.of(2026, 12, 16, 10, 0)));
    }

    private String lastInstructions() {
        assertThat(sentInstructions).isNotEmpty();
        return sentInstructions.get(sentInstructions.size() - 1);
    }
}
