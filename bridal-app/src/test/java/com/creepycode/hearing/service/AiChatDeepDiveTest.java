package com.creepycode.hearing.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataAccessResourceFailureException;

import com.creepycode.common.ai.AiAttachment;
import com.creepycode.common.ai.AiClient;
import com.creepycode.common.ai.ChatTurn;
import com.creepycode.common.exception.AiException;
import com.creepycode.hearing.entity.AiChatMessage;
import com.creepycode.hearing.entity.ArchetypeMaster;
import com.creepycode.hearing.entity.OnboardingAnswer;
import com.creepycode.hearing.repository.AiChatMessageRepository;
import com.creepycode.hearing.repository.ArchetypeMasterRepository;
import com.creepycode.hearing.repository.OnboardingAnswerRepository;
import com.creepycode.hearing.service.AiChatService.DeepDiveState;
import com.creepycode.plan.dto.MyPlanView;
import com.creepycode.plan.entity.Plan;
import com.creepycode.plan.entity.PlanStatus;
import com.creepycode.plan.service.MyPlanService;

/**
 * 深掘りモード（回の状態・1問目・答えへの次の質問・次の質問へ・まとめ・ダミーの固定の質問・AI への指示）のテスト。
 * DB は使わず、リポジトリと AI はテスト用の偽物にする。
 */
class AiChatDeepDiveTest {

    private static final Long USER_ID = 1L;
    private static final String DUMMY_MODE = "dummy";
    private static final String LIVE_MODE = "openai";
    // 種類の印（先頭のバイト）だけを持つ、ダミーの中身
    private static final byte[] PNG_DATA = { (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 1, 2 };

    private final AiClient aiClient = mock(AiClient.class);
    private final AiChatMessageRepository chatRepository = mock(AiChatMessageRepository.class);
    private final OnboardingAnswerRepository answerRepository = mock(OnboardingAnswerRepository.class);
    private final ArchetypeMasterRepository archetypeRepository = mock(ArchetypeMasterRepository.class);
    private final HearingVisualService visualService = mock(HearingVisualService.class);
    private final MyPlanService myPlanService = mock(MyPlanService.class);

    private AiChatService dummyService;
    private AiChatService liveService;

    @BeforeEach
    void setUp() {
        dummyService = newService(DUMMY_MODE);
        liveService = newService(LIVE_MODE);
        when(answerRepository.findFirstByUserIdOrderByCreatedAtDesc(anyLong())).thenReturn(Optional.empty());
        when(myPlanService.findPlan(anyLong())).thenReturn(Optional.empty());
    }

    private AiChatService newService(String mode) {
        return new AiChatService(aiClient, chatRepository, answerRepository, archetypeRepository, visualService,
                myPlanService, mode);
    }

    private void givenHistory(List<AiChatMessage> history) {
        when(chatRepository.findByUserIdOrderByCreatedAtAscMessageIdAsc(USER_ID))
                .thenReturn(new ArrayList<>(history));
    }

    // ---- 回の状態 ----

    @Test
    void 発言が無いときは回が無い() {
        givenHistory(List.of());

        assertThat(liveService.deepDiveState(USER_ID)).isEqualTo(DeepDiveState.NONE);
    }

    @Test
    void 質問モードの発言だけのときは回が無い() {
        givenHistory(List.of(msg(AiChatMessage.ROLE_USER, AiChatMessage.MODE_QUESTION, "質問"),
                msg(AiChatMessage.ROLE_AI, AiChatMessage.MODE_QUESTION, "返事")));

        assertThat(liveService.deepDiveState(USER_ID)).isEqualTo(DeepDiveState.NONE);
    }

    @Test
    void 質問の1問目だけのときは回の途中() {
        givenHistory(round(0));

        assertThat(liveService.deepDiveState(USER_ID)).isEqualTo(DeepDiveState.IN_PROGRESS);
    }

    @Test
    void 答えが4件までは回の途中で_5件目の答えのあとのまとめで回が終わる() {
        givenHistory(round(4));
        assertThat(liveService.deepDiveState(USER_ID)).isEqualTo(DeepDiveState.IN_PROGRESS);

        givenHistory(round(5));
        assertThat(liveService.deepDiveState(USER_ID)).isEqualTo(DeepDiveState.FINISHED);
    }

    @Test
    void 質問モードを挟むと_前の深掘りの回は数えず_回が無い扱いになる() {
        List<AiChatMessage> history = new ArrayList<>(round(5));
        history.add(msg(AiChatMessage.ROLE_USER, AiChatMessage.MODE_QUESTION, "質問"));
        history.add(msg(AiChatMessage.ROLE_AI, AiChatMessage.MODE_QUESTION, "返事"));
        givenHistory(history);

        assertThat(liveService.deepDiveState(USER_ID)).isEqualTo(DeepDiveState.NONE);
    }

    @Test
    void 質問モードのあとの新しい回は_1問目から数える() {
        List<AiChatMessage> history = new ArrayList<>(round(3));
        history.add(msg(AiChatMessage.ROLE_USER, AiChatMessage.MODE_QUESTION, "質問"));
        history.add(msg(AiChatMessage.ROLE_AI, AiChatMessage.MODE_QUESTION, "返事"));
        history.add(msg(AiChatMessage.ROLE_AI, AiChatMessage.MODE_DEEPDIVE, "新しい1問目"));
        givenHistory(history);

        assertThat(liveService.deepDiveState(USER_ID)).isEqualTo(DeepDiveState.IN_PROGRESS);
    }

    @Test
    void まとめのあとに新しい回が始まると_答えの数は新しい回から数える() {
        List<AiChatMessage> history = new ArrayList<>(round(5));
        history.add(msg(AiChatMessage.ROLE_AI, AiChatMessage.MODE_DEEPDIVE, "新しい1問目"));
        givenHistory(history);
        assertThat(liveService.deepDiveState(USER_ID)).isEqualTo(DeepDiveState.IN_PROGRESS);

        // 新しい回で答えを5件たてると、また終わる
        for (int i = 0; i < 4; i++) {
            history.add(msg(AiChatMessage.ROLE_USER, AiChatMessage.MODE_DEEPDIVE, "答え"));
            history.add(msg(AiChatMessage.ROLE_AI, AiChatMessage.MODE_DEEPDIVE, "次の質問"));
        }
        history.add(msg(AiChatMessage.ROLE_USER, AiChatMessage.MODE_DEEPDIVE, "答え"));
        history.add(msg(AiChatMessage.ROLE_AI, AiChatMessage.MODE_DEEPDIVE, "まとめ"));
        givenHistory(history);
        assertThat(liveService.deepDiveState(USER_ID)).isEqualTo(DeepDiveState.FINISHED);
    }

    // ---- 1問目 ----

    @Test
    void 回が無いときは1問目を_generateで作って保存する() {
        givenHistory(List.of());
        when(aiClient.generate(anyString(), anyString())).thenReturn("  はじめまして、最初の質問です。  ");

        var result = liveService.startDeepDive(USER_ID);

        assertThat(result.reply()).isEqualTo("はじめまして、最初の質問です。");
        assertThat(result.saved()).isTrue();
        List<AiChatMessage> saved = captureSaved();
        assertThat(saved).hasSize(1);
        assertThat(saved.get(0).getRole()).isEqualTo(AiChatMessage.ROLE_AI);
        assertThat(saved.get(0).getMode()).isEqualTo(AiChatMessage.MODE_DEEPDIVE);
        verify(aiClient, never()).generateReply(anyString(), anyList());
    }

    @Test
    void 回の途中では1問目を作らず_AIも呼ばない() {
        givenHistory(round(2));

        assertThatThrownBy(() -> liveService.startDeepDive(USER_ID)).isInstanceOf(IllegalStateException.class);

        verify(aiClient, never()).generate(anyString(), anyString());
        verify(chatRepository, never()).saveAll(anyList());
    }

    @Test
    void 回が終わったあとの_もう一度深掘りするでは_新しい回の1問目を作る() {
        givenHistory(round(5));
        when(aiClient.generate(anyString(), anyString())).thenReturn("新しい1問目");

        liveService.startDeepDive(USER_ID);

        assertThat(captureSaved()).extracting(AiChatMessage::getContent).containsExactly("新しい1問目");
    }

    @Test
    void 一問目のAIが失敗したら_何も保存しない() {
        givenHistory(List.of());
        when(aiClient.generate(anyString(), anyString())).thenThrow(new AiException("AI の呼び出しに失敗しました"));

        assertThatThrownBy(() -> liveService.startDeepDive(USER_ID)).isInstanceOf(AiException.class);

        verify(chatRepository, never()).saveAll(anyList());
    }

    // ---- 答えへの次の質問・まとめ ----

    @Test
    void 答えを受けると_次の質問をgenerateReplyで作り_答えと質問を深掘りとして保存する() {
        givenHistory(round(1));
        when(aiClient.generateReply(anyString(), anyList())).thenReturn("次の質問です");

        var result = liveService.answerDeepDive(USER_ID, "  予算は少し抑えたいです  ", null);

        assertThat(result.reply()).isEqualTo("次の質問です");
        assertThat(result.saved()).isTrue();
        List<AiChatMessage> saved = captureSaved();
        assertThat(saved).extracting(AiChatMessage::getRole)
                .containsExactly(AiChatMessage.ROLE_USER, AiChatMessage.ROLE_AI);
        assertThat(saved).extracting(AiChatMessage::getMode)
                .containsExactly(AiChatMessage.MODE_DEEPDIVE, AiChatMessage.MODE_DEEPDIVE);
        assertThat(saved.get(0).getContent()).isEqualTo("予算は少し抑えたいです");
    }

    @Test
    void 答えを送るときの指示は_1問ずつ_受け止めてから_聞き返し_聞き直さない_番号を出さないを含む() {
        givenHistory(round(1));
        List<String> instructions = captureInstructions("次の質問");

        liveService.answerDeepDive(USER_ID, "答え", null);

        assertThat(instructions).hasSize(1);
        assertThat(instructions.get(0)).contains("1問ずつ", "ひとこと受け止めてから", "聞き返し", "短く答えてから",
                "聞き直さない", "2/5");
    }

    @Test
    void 指示には前の回までの質問と答えが_会話の流れとして入る() {
        givenHistory(round(1));
        List<ChatTurn> sent = captureTurns("次の質問");

        liveService.answerDeepDive(USER_ID, "今回の答え", null);

        assertThat(sent).containsExactly(new ChatTurn(AiChatMessage.ROLE_AI, "質問1"),
                new ChatTurn(AiChatMessage.ROLE_USER, "答え1"), new ChatTurn(AiChatMessage.ROLE_AI, "質問2"),
                new ChatTurn(AiChatMessage.ROLE_USER, "今回の答え"));
    }

    @Test
    void 五件目の答えのあとは_まとめを作る指示になる() {
        givenHistory(round(4));
        List<String> instructions = captureInstructions("まとめです");

        var result = liveService.answerDeepDive(USER_ID, "最後の答え", null);

        assertThat(result.reply()).isEqualTo("まとめです");
        assertThat(instructions.get(0)).contains("短くまとめてください", "新しい質問はしないでください");
    }

    @Test
    void 回の途中でないときに答えを送ると_AIを呼ばず_保存もしない() {
        givenHistory(round(5));

        assertThatThrownBy(() -> liveService.answerDeepDive(USER_ID, "答え", null))
                .isInstanceOf(IllegalStateException.class);

        verify(aiClient, never()).generateReply(anyString(), anyList());
        verify(chatRepository, never()).saveAll(anyList());
    }

    @Test
    void 空の答えは_AIを呼ばず弾く() {
        givenHistory(round(1));

        assertThatThrownBy(() -> liveService.answerDeepDive(USER_ID, "  ", null))
                .isInstanceOf(IllegalArgumentException.class);

        verify(aiClient, never()).generateReply(anyString(), anyList());
    }

    @Test
    void 答えのAIが失敗したら_何も保存しない() {
        givenHistory(round(1));
        when(aiClient.generateReply(anyString(), anyList())).thenThrow(new AiException("AI の呼び出しに失敗しました"));

        assertThatThrownBy(() -> liveService.answerDeepDive(USER_ID, "答え", null)).isInstanceOf(AiException.class);

        verify(chatRepository, never()).saveAll(anyList());
    }

    @Test
    void 保存がDBの失敗なら_例外にせず_返事を返して_savedをfalseにする() {
        givenHistory(round(1));
        when(aiClient.generateReply(anyString(), anyList())).thenReturn("次の質問");
        doThrow(new DataAccessResourceFailureException("DB に接続できません")).when(chatRepository).saveAll(anyList());

        var result = liveService.answerDeepDive(USER_ID, "答え", null);

        assertThat(result.reply()).isEqualTo("次の質問");
        assertThat(result.saved()).isFalse();
    }

    // ---- 次の質問へ（飛ばす） ----

    @Test
    void 次の質問へは_決まった文を深掘りのお客様の発言として保存し_答え1件として数える() {
        givenHistory(round(1));
        when(aiClient.generateReply(anyString(), anyList())).thenReturn("別の話題の質問");

        var result = liveService.skipDeepDiveQuestion(USER_ID);

        assertThat(result.reply()).isEqualTo("別の話題の質問");
        List<AiChatMessage> saved = captureSaved();
        assertThat(saved.get(0).getRole()).isEqualTo(AiChatMessage.ROLE_USER);
        assertThat(saved.get(0).getMode()).isEqualTo(AiChatMessage.MODE_DEEPDIVE);
        assertThat(saved.get(0).getContent()).isEqualTo("（この質問は飛ばす）");
    }

    @Test
    void 次の質問へで5件目になったら_まとめを出す() {
        givenHistory(round(4));
        List<String> instructions = captureInstructions("まとめです");

        liveService.skipDeepDiveQuestion(USER_ID);

        assertThat(instructions.get(0)).contains("短くまとめてください");
    }

    @Test
    void 次の質問への指示は_同じ話題を聞かず_別の話題の質問を作る() {
        givenHistory(round(1));
        List<String> instructions = captureInstructions("別の質問");

        liveService.skipDeepDiveQuestion(USER_ID);

        assertThat(instructions.get(0)).contains("同じ話題は聞かず", "別の話題");
    }

    // ---- ダミーモード ----

    @Test
    void ダミーモードでは_AIを呼ばずに_固定の5問を順に出し_5問目のあとに固定のまとめを出す() {
        givenHistory(List.of());
        var first = dummyService.startDeepDive(USER_ID);
        assertThat(first.reply()).isEqualTo(DeepDiveScript.question(0));

        List<AiChatMessage> history = new ArrayList<>();
        history.add(msg(AiChatMessage.ROLE_AI, AiChatMessage.MODE_DEEPDIVE, first.reply()));
        for (int i = 1; i <= 4; i++) {
            givenHistory(history);
            var next = dummyService.answerDeepDive(USER_ID, "答え" + i, null);
            assertThat(next.reply()).isEqualTo(DeepDiveScript.question(i));
            history.add(msg(AiChatMessage.ROLE_USER, AiChatMessage.MODE_DEEPDIVE, "答え" + i));
            history.add(msg(AiChatMessage.ROLE_AI, AiChatMessage.MODE_DEEPDIVE, next.reply()));
        }
        givenHistory(history);
        var summary = dummyService.answerDeepDive(USER_ID, "答え5", null);

        assertThat(summary.reply()).isEqualTo(DeepDiveScript.summary());
        verify(aiClient, never()).generate(anyString(), anyString());
        verify(aiClient, never()).generateReply(anyString(), anyList());
    }

    @Test
    void ダミーモードの次の質問へも_固定の質問を順に出す() {
        givenHistory(List.of());
        var first = dummyService.startDeepDive(USER_ID);

        List<AiChatMessage> history = new ArrayList<>();
        history.add(msg(AiChatMessage.ROLE_AI, AiChatMessage.MODE_DEEPDIVE, first.reply()));
        givenHistory(history);
        var second = dummyService.skipDeepDiveQuestion(USER_ID);

        assertThat(second.reply()).isEqualTo(DeepDiveScript.question(1));
        verify(aiClient, never()).generateReply(anyString(), anyList());
    }

    // ---- プランと、質問モードの指示 ----

    @Test
    void プランがあれば_深掘りの指示に今のプランを入れる() {
        givenPlan();
        givenHistory(round(1));
        List<String> instructions = captureInstructions("次の質問");

        liveService.answerDeepDive(USER_ID, "答え", null);

        assertThat(instructions.get(0)).contains("【今のプラン（AI が作った提案）】", "料理：和食中心の提案",
                "大事にしていること：料理", "削ってよい順：装花・装飾");
    }

    @Test
    void 担当プランナーが準備中のときは_深掘りの指示にプランを入れない() {
        Plan plan = mock(Plan.class);
        when(plan.getStatus()).thenReturn(PlanStatus.PLANNER_PREPARING);
        when(myPlanService.findPlan(USER_ID)).thenReturn(Optional.of(plan));
        givenHistory(round(1));
        List<String> instructions = captureInstructions("次の質問");

        liveService.answerDeepDive(USER_ID, "答え", null);

        assertThat(instructions.get(0)).doesNotContain("今のプラン");
        verify(myPlanService, never()).buildView(any());
    }

    @Test
    void 合意済みのときは_深掘りの指示に詳細プランだけを入れる() {
        Plan plan = mock(Plan.class);
        when(plan.getStatus()).thenReturn(PlanStatus.AGREED);
        when(plan.getPlannerPlan()).thenReturn("担当プランナーの詳細プラン（深掘り）");
        when(myPlanService.findPlan(USER_ID)).thenReturn(Optional.of(plan));
        givenHistory(round(1));
        List<String> instructions = captureInstructions("次の質問");

        liveService.answerDeepDive(USER_ID, "答え", null);

        assertThat(instructions.get(0))
                .contains("【今のプラン（担当プランナーの詳細プラン）】", "担当プランナーの詳細プラン（深掘り）")
                .doesNotContain("【今のプラン（AI が作った提案）】");
        verify(myPlanService, never()).buildView(any());
    }

    @Test
    void プランが無ければ_深掘りの指示にプランを入れず_仮のプランも作らない() {
        givenHistory(round(1));
        List<String> instructions = captureInstructions("次の質問");

        liveService.answerDeepDive(USER_ID, "答え", null);

        assertThat(instructions.get(0)).doesNotContain("今のプラン");
    }

    @Test
    void 質問モードの指示にも今のプランを入れる() {
        givenPlan();
        givenHistory(List.of());
        List<String> instructions = captureInstructions("返事");

        liveService.sendMessage(USER_ID, "このプランの料理を変えたい");

        assertThat(instructions.get(0)).contains("【今のプラン（AI が作った提案）】", "料理：和食中心の提案");
    }

    @Test
    void 質問モードの指示は_プランが無ければ入れない() {
        givenHistory(List.of());
        List<String> instructions = captureInstructions("返事");

        liveService.sendMessage(USER_ID, "質問");

        assertThat(instructions.get(0)).doesNotContain("今のプラン");
    }

    @Test
    void 質問モードで保存する発言には_MODEにQUESTIONが入る() {
        givenHistory(List.of());
        when(aiClient.generateReply(anyString(), anyList())).thenReturn("返事");

        liveService.sendMessage(USER_ID, "質問");

        assertThat(captureSaved()).extracting(AiChatMessage::getMode)
                .containsExactly(AiChatMessage.MODE_QUESTION, AiChatMessage.MODE_QUESTION);
    }

    // ---- 指示と1問目の材料（事前ヒアリング・プラン・前の回） ----

    @Test
    void 回の1問目の指示に_事前ヒアリングの回答が入る() {
        givenAnswer();
        givenHistory(List.of());
        List<String> instructions = captureInstructions("1問目");

        liveService.startDeepDive(USER_ID);

        assertThat(instructions).hasSize(1);
        assertThat(instructions.get(0)).contains("【事前ヒアリングの回答】", "理想のカップル像：ナチュラル派（自然な雰囲気）",
                "希望日程：2027-03-20", "予算：3,000,000円", "決められないこと：料理", "こだわりたいこと：写真・映像");
    }

    @Test
    void 答えへの次の質問の指示にも_事前ヒアリングの回答が入る() {
        givenAnswer();
        givenHistory(round(1));
        List<String> instructions = captureInstructions("次の質問");

        liveService.answerDeepDive(USER_ID, "答え", null);

        assertThat(instructions.get(0)).contains("【事前ヒアリングの回答】", "予算：3,000,000円",
                "決められないこと：料理", "こだわりたいこと：写真・映像");
    }

    @Test
    void 回の1問目の指示に_今のプランが入る() {
        givenPlan();
        givenHistory(List.of());
        List<String> instructions = captureInstructions("1問目");

        liveService.startDeepDive(USER_ID);

        assertThat(instructions.get(0)).contains("【今のプラン（AI が作った提案）】", "料理：和食中心の提案",
                "大事にしていること：料理", "削ってよい順：装花・装飾");
    }

    @Test
    void 回の1問目の指示に_プランが無ければ入らず_事前ヒアリングも無ければ入らない() {
        givenHistory(List.of());
        List<String> instructions = captureInstructions("1問目");

        liveService.startDeepDive(USER_ID);

        assertThat(instructions.get(0)).doesNotContain("今のプラン", "事前ヒアリングの回答");
    }

    @Test
    void 回の1問目の材料に_質問モードの発言と_前の回の質問と答えが入る() {
        List<AiChatMessage> history = new ArrayList<>();
        history.add(msg(AiChatMessage.ROLE_USER, AiChatMessage.MODE_QUESTION, "質問モードの質問"));
        history.add(msg(AiChatMessage.ROLE_AI, AiChatMessage.MODE_QUESTION, "質問モードの返事"));
        history.addAll(round(5));
        givenHistory(history);
        List<String> inputs = new ArrayList<>();
        when(aiClient.generate(anyString(), anyString())).thenAnswer(invocation -> {
            inputs.add(invocation.getArgument(1));
            return "新しい1問目";
        });

        liveService.startDeepDive(USER_ID);

        assertThat(inputs).hasSize(1);
        assertThat(inputs.get(0)).contains("お客様：質問モードの質問", "AI：質問モードの返事",
                "AI：質問1", "お客様：答え1", "AI：質問2", "お客様：答え5", "AI：まとめ");
    }

    // ---- 深掘りの答えに添付を付けたとき（sendMessage と同じ決まり） ----

    @Test
    void 深掘りの答えに画像を付けると_AIには添付を渡し_履歴には添付の名前だけを残す() {
        givenHistory(round(1));
        when(aiClient.generateReply(anyString(), anyList(), any(AiAttachment.class))).thenReturn("次の質問");

        var result = liveService.answerDeepDive(USER_ID, "この会場はどうですか",
                new AiAttachment("photo.png", "image/png", PNG_DATA));

        assertThat(result.reply()).isEqualTo("次の質問");
        ArgumentCaptor<AiAttachment> sent = ArgumentCaptor.forClass(AiAttachment.class);
        verify(aiClient).generateReply(anyString(), anyList(), sent.capture());
        assertThat(sent.getValue().fileName()).isEqualTo("photo.png");
        assertThat(sent.getValue().mimeType()).isEqualTo("image/png");
        assertThat(sent.getValue().data()).isEqualTo(PNG_DATA);
        verify(aiClient, never()).generateReply(anyString(), anyList());

        List<AiChatMessage> saved = captureSaved();
        assertThat(saved).extracting(AiChatMessage::getContent)
                .containsExactly("この会場はどうですか\n（添付：photo.png）", "次の質問");
        assertThat(saved).extracting(AiChatMessage::getMode)
                .containsExactly(AiChatMessage.MODE_DEEPDIVE, AiChatMessage.MODE_DEEPDIVE);
    }

    @Test
    void 深掘りの答えの添付が種類違い_空_10MB超えのときは_AIを呼ばず_保存もしない() {
        givenHistory(round(1));
        byte[] tooLarge = new byte[AiChatService.MAX_ATTACHMENT_BYTES + 1];
        System.arraycopy(PNG_DATA, 0, tooLarge, 0, PNG_DATA.length);

        // 種類の名前は PNG だが、中身が文章の場合
        assertThatThrownBy(() -> liveService.answerDeepDive(USER_ID, "質問",
                new AiAttachment("memo.png", "image/png", "hello".getBytes(StandardCharsets.UTF_8))))
                .isInstanceOf(IllegalArgumentException.class);
        // 中身は PNG だが、種類の名前が text/plain の場合
        assertThatThrownBy(() -> liveService.answerDeepDive(USER_ID, "質問",
                new AiAttachment("photo.txt", "text/plain", PNG_DATA)))
                .isInstanceOf(IllegalArgumentException.class);
        // 空のファイル
        assertThatThrownBy(() -> liveService.answerDeepDive(USER_ID, "質問",
                new AiAttachment("empty.png", "image/png", new byte[0])))
                .isInstanceOf(IllegalArgumentException.class);
        // 10MB を超えるファイル
        assertThatThrownBy(() -> liveService.answerDeepDive(USER_ID, "質問",
                new AiAttachment("big.png", "image/png", tooLarge)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("10MB");

        verify(aiClient, never()).generateReply(anyString(), anyList());
        verify(aiClient, never()).generateReply(anyString(), anyList(), any(AiAttachment.class));
        verify(chatRepository, never()).saveAll(anyList());
    }

    // ---- 選択肢の印（AI への頼み方・ダミー・保存） ----

    @Test
    void 一問目の指示に_選択肢の印の形と決まりが入り_既存の見出しとJSONの決まりは残る() {
        givenHistory(List.of());
        List<String> instructions = captureInstructions("1問目");

        liveService.startDeepDive(USER_ID);

        assertThat(instructions.get(0)).contains(ChoiceReply.MARKER_ONE, ChoiceReply.MARKER_MANY,
                "3〜5個", "「・候補」", "自分で書く", "質問は1つのまま", "印と候補は返事の最後", "1つの候補は30字まで",
                "見出しや JSON は付けない");
    }

    @Test
    void 次の質問の指示と_飛ばしたあとの指示に_選択肢の印の形が入る() {
        givenHistory(round(1));
        List<String> answered = captureInstructions("次の質問");
        liveService.answerDeepDive(USER_ID, "答え", null);
        assertThat(answered.get(0)).contains(ChoiceReply.MARKER_ONE, ChoiceReply.MARKER_MANY);

        givenHistory(round(1));
        List<String> skipped = captureInstructions("別の質問");
        liveService.skipDeepDiveQuestion(USER_ID);
        assertThat(skipped.get(0)).contains(ChoiceReply.MARKER_ONE, ChoiceReply.MARKER_MANY);
    }

    @Test
    void 五件目のまとめの指示には_選択肢の印の指示を入れない() {
        givenHistory(round(4));
        List<String> instructions = captureInstructions("まとめです");

        liveService.answerDeepDive(USER_ID, "最後の答え", null);

        assertThat(instructions.get(0)).contains("短くまとめてください")
                .doesNotContain(ChoiceReply.MARKER_PREFIX, "自分で書く");
    }

    @Test
    void 印つきの返事は_そのまま本文として保存し_発言は利用者1件とAI1件のまま_回の状態も変わらない() {
        givenHistory(round(1));
        String raw = "  いい答えですね。次の質問です\n" + ChoiceReply.MARKER_ONE + "\n・はい\n・いいえ\n・わからない  ";
        when(aiClient.generateReply(anyString(), anyList())).thenReturn(raw);

        var result = liveService.answerDeepDive(USER_ID, "ふたりで相談したい", null);

        String stripped = raw.strip();
        assertThat(result.reply()).isEqualTo(stripped);
        assertThat(result.saved()).isTrue();
        List<AiChatMessage> saved = captureSaved();
        assertThat(saved).extracting(AiChatMessage::getRole)
                .containsExactly(AiChatMessage.ROLE_USER, AiChatMessage.ROLE_AI);
        assertThat(saved).extracting(AiChatMessage::getContent)
                .containsExactly("ふたりで相談したい", stripped);

        // 保存した AI の発言（印つき）を足しても、回は途中のまま（答えは2件）
        List<AiChatMessage> history = new ArrayList<>(round(1));
        history.addAll(saved);
        givenHistory(history);
        assertThat(liveService.deepDiveState(USER_ID)).isEqualTo(DeepDiveState.IN_PROGRESS);
    }

    @Test
    void 選んだ候補の文字は_答え1件として数え_5件目のあとはまとめになる() {
        givenHistory(round(4));
        when(aiClient.generateReply(anyString(), anyList())).thenReturn("まとめです");

        // 画面で選んだ候補の文字が、お客様の答えとして送られる想定
        liveService.answerDeepDive(USER_ID, "にぎやかで楽しい雰囲気", null);

        List<AiChatMessage> saved = captureSaved();
        assertThat(saved).extracting(AiChatMessage::getContent)
                .containsExactly("にぎやかで楽しい雰囲気", "まとめです");
        List<AiChatMessage> history = new ArrayList<>(round(4));
        history.addAll(saved);
        givenHistory(history);
        assertThat(liveService.deepDiveState(USER_ID)).isEqualTo(DeepDiveState.FINISHED);
    }

    @Test
    void ダミーの1問目と3問目は_選択肢として読め_ほかと最後のまとめは印なし() {
        ChoiceReply one = ChoiceReply.parse(DeepDiveScript.question(1));
        assertThat(one.hasChoices()).isTrue();
        assertThat(one.multiple()).isFalse();
        assertThat(one.options()).hasSizeBetween(ChoiceReply.MIN_OPTIONS, ChoiceReply.MAX_OPTIONS);
        assertThat(one.options()).allSatisfy(option -> assertThat(option.length()).isLessThanOrEqualTo(
                ChoiceReply.MAX_OPTION_LENGTH));
        assertThat(one.text()).doesNotContain(ChoiceReply.MARKER_PREFIX).startsWith("【ダミー】");

        ChoiceReply many = ChoiceReply.parse(DeepDiveScript.question(3));
        assertThat(many.hasChoices()).isTrue();
        assertThat(many.multiple()).isTrue();
        assertThat(many.options()).hasSizeBetween(ChoiceReply.MIN_OPTIONS, ChoiceReply.MAX_OPTIONS);
        assertThat(many.text()).doesNotContain(ChoiceReply.MARKER_PREFIX);

        for (String plain : List.of(DeepDiveScript.question(0), DeepDiveScript.question(2),
                DeepDiveScript.question(4), DeepDiveScript.summary())) {
            ChoiceReply reply = ChoiceReply.parse(plain);
            assertThat(reply.hasChoices()).isFalse();
            assertThat(reply.text()).isEqualTo(plain);
        }
    }

    // ---- 材料 ----

    /** 事前ヒアリングの回答（STEP1・STEP3・STEP4）を用意する。 */
    private void givenAnswer() {
        OnboardingAnswer answer = new OnboardingAnswer();
        answer.setUserId(USER_ID);
        answer.setArchetypeId(3L);
        answer.setDesiredDate(LocalDate.of(2027, 3, 20));
        answer.setBudget(3_000_000);
        answer.setUndecidedTags("料理");
        answer.setDecidedTags("写真・映像");
        ArchetypeMaster master = mock(ArchetypeMaster.class);
        when(master.getName()).thenReturn("ナチュラル派");
        when(master.getDescription()).thenReturn("自然な雰囲気");
        when(archetypeRepository.findById(3L)).thenReturn(Optional.of(master));
        when(answerRepository.findFirstByUserIdOrderByCreatedAtDesc(USER_ID)).thenReturn(Optional.of(answer));
    }

    private void givenPlan() {
        Plan plan = mock(Plan.class);
        // AI の大枠と価値観の要点を AI に渡す状態（AI提案確認中）にする（#234：渡す中身は状態で変わる）
        when(plan.getStatus()).thenReturn(PlanStatus.CUSTOMER_DRAFT_REVIEW);
        when(myPlanService.findPlan(USER_ID)).thenReturn(Optional.of(plan));
        MyPlanView view = new MyPlanView("AI提案の確認中", true,
                List.of(new MyPlanView.Item("food", "料理", "和食中心の提案", "季節の素材を使うため")),
                List.of(new MyPlanView.Point("料理", "食事を楽しみにしているため")),
                List.of(new MyPlanView.Point("装花・装飾", "予算をおさえたいため")),
                List.of("装花・装飾"), false, LocalDateTime.of(2026, 12, 9, 10, 0));
        when(myPlanService.buildView(plan)).thenReturn(view);
    }

    /**
     * 深掘りの回の発言を作る。最初は AI の1問目（質問1）、続けて答え i と、その次の AI の発言を並べる。
     * 答えが5件目のあとの AI の発言はまとめにする。
     */
    private static List<AiChatMessage> round(int answers) {
        List<AiChatMessage> list = new ArrayList<>();
        list.add(msg(AiChatMessage.ROLE_AI, AiChatMessage.MODE_DEEPDIVE, "質問1"));
        for (int i = 1; i <= answers; i++) {
            list.add(msg(AiChatMessage.ROLE_USER, AiChatMessage.MODE_DEEPDIVE, "答え" + i));
            String reply = i == AiChatService.ROUND_SIZE ? "まとめ" : "質問" + (i + 1);
            list.add(msg(AiChatMessage.ROLE_AI, AiChatMessage.MODE_DEEPDIVE, reply));
        }
        return list;
    }

    private static AiChatMessage msg(String role, String mode, String content) {
        AiChatMessage message = new AiChatMessage();
        message.setRole(role);
        message.setMode(mode);
        message.setContent(content);
        message.setCreatedAt(LocalDateTime.of(2026, 12, 9, 10, 0));
        return message;
    }

    @SuppressWarnings({ "unchecked", "rawtypes" })
    private List<AiChatMessage> captureSaved() {
        ArgumentCaptor<List<AiChatMessage>> captor = (ArgumentCaptor) ArgumentCaptor.forClass(List.class);
        verify(chatRepository).saveAll(captor.capture());
        return captor.getValue();
    }

    /** AI に渡した指示を集める（1問目の generate と、返事の generateReply の両方）。返事は reply にする。 */
    private List<String> captureInstructions(String reply) {
        List<String> instructions = new ArrayList<>();
        when(aiClient.generate(anyString(), anyString())).thenAnswer(invocation -> {
            instructions.add(invocation.getArgument(0));
            return reply;
        });
        when(aiClient.generateReply(anyString(), anyList())).thenAnswer(invocation -> {
            instructions.add(invocation.getArgument(0));
            return reply;
        });
        return instructions;
    }

    /** AI に渡した、やり取りの発言（generateReply の history）を集める。返事は reply にする。 */
    private List<ChatTurn> captureTurns(String reply) {
        List<ChatTurn> turns = new ArrayList<>();
        when(aiClient.generateReply(anyString(), anyList())).thenAnswer(invocation -> {
            turns.addAll(invocation.getArgument(1));
            return reply;
        });
        return turns;
    }
}
