package com.creepycode.hearing.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.creepycode.auth.entity.UserRole;
import com.creepycode.auth.service.LoginUser;
import com.creepycode.common.ai.AiAttachment;
import com.creepycode.common.config.SecurityConfig;
import com.creepycode.common.exception.AiException;
import com.creepycode.hearing.service.AiChatService;
import com.creepycode.hearing.service.AiChatService.DeepDiveState;
import com.creepycode.hearing.service.ChatReply;
import com.creepycode.plan.dto.MyPlanView;
import com.creepycode.plan.entity.Plan;
import com.creepycode.plan.entity.PlanStatus;
import com.creepycode.plan.service.MyPlanService;

/**
 * AI相談（P-10）の深掘りモードと質問モードのテスト。
 * 画面の出し分け（モード・回の状態）と、深掘りの各 POST（答え・次の質問へ・1問目）の応答と失敗の数え方を確かめる。
 * DB は使わず、Service は偽物にする。ログインは顧客（USER_ID は 1）。
 */
@WebMvcTest(DeepDiveController.class)
@Import(SecurityConfig.class)
class DeepDiveModeControllerTest {

    private static final String PAGE = "/hearing/deepdive";
    private static final String ANSWERS = "/hearing/deepdive/answers";
    private static final String SKIP = "/hearing/deepdive/skip";
    private static final String START = "/hearing/deepdive/start";
    private static final String NO_PLAN_REASON = "プランができると使えます";
    // 種類の印（先頭のバイト）だけを持つ、ダミーの中身
    private static final byte[] PNG_DATA = { (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 1, 2 };
    private static final LoginUser CUSTOMER =
            new LoginUser(1L, "customer@example.com", null, "テスト 顧客", UserRole.CUSTOMER);

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AiChatService aiChatService;

    @MockitoBean
    private MyPlanService myPlanService;

    // SecurityConfig が使う（このテストではログインの確かめはしないので、偽物でよい）
    @MockitoBean
    private UserDetailsService userDetailsService;

    @BeforeEach
    void setUp() {
        when(aiChatService.findHistory(anyLong())).thenReturn(List.of());
    }

    // ---- 画面の出し分け ----

    @Test
    void プランがあれば_モードの指定が無いとき深掘りモードで開き_回が無いので1問目を頼む() throws Exception {
        givenPlanReadable();
        when(aiChatService.deepDiveState(1L)).thenReturn(DeepDiveState.NONE);

        mockMvc.perform(get(PAGE).with(user(CUSTOMER)))
                .andExpect(status().isOk())
                .andExpect(model().attribute("deepMode", true))
                .andExpect(model().attribute("canDeepDive", true))
                .andExpect(model().attribute("needsFirstQuestion", true))
                .andExpect(model().attribute("deepFinished", false))
                .andExpect(content().string(containsString("data-mode=\"deepdive\"")))
                .andExpect(content().string(containsString("data-needs-first=\"true\"")))
                .andExpect(content().string(containsString("id=\"chatSkip\"")));
    }

    @Test
    void 回の途中なら_1問目は頼まず_続きから() throws Exception {
        givenPlanReadable();
        when(aiChatService.deepDiveState(1L)).thenReturn(DeepDiveState.IN_PROGRESS);

        mockMvc.perform(get(PAGE).with(user(CUSTOMER)))
                .andExpect(model().attribute("deepMode", true))
                .andExpect(model().attribute("needsFirstQuestion", false))
                .andExpect(model().attribute("deepFinished", false))
                .andExpect(content().string(containsString("data-needs-first=\"false\"")));
    }

    @Test
    void 回が終わっていれば_まとめのあとの欄を出し_入力欄は隠す() throws Exception {
        givenPlanReadable();
        when(aiChatService.deepDiveState(1L)).thenReturn(DeepDiveState.FINISHED);

        mockMvc.perform(get(PAGE).with(user(CUSTOMER)))
                .andExpect(model().attribute("deepFinished", true))
                .andExpect(model().attribute("needsFirstQuestion", false))
                .andExpect(content().string(containsString("id=\"chatRestart\"")))
                .andExpect(content().string(containsString("deepdive-chat__input d-none")))
                .andExpect(content().string(containsString("id=\"chatFinish\"")));
    }

    @Test
    void 回が終わって反映できるときは_まとめのあとの欄に反映のボタンを出し_もう一度は枠で出す() throws Exception {
        givenPlanReadable();
        when(aiChatService.deepDiveState(1L)).thenReturn(DeepDiveState.FINISHED);

        mockMvc.perform(get(PAGE).with(user(CUSTOMER)))
                .andExpect(model().attribute("canReflect", true))
                .andExpect(content().string(containsString("id=\"reflectForm\"")))
                .andExpect(content().string(containsString("form=\"reflectForm\" class=\"deepdive-chat__submit\" id=\"chatReflect\"")))
                .andExpect(content().string(containsString("class=\"deepdive-chat__restart\" id=\"chatRestart\"")))
                .andExpect(content().string(containsString("id=\"chatFinish\"")));
    }

    @Test
    void 回が終わっていても_反映できない状態なら_まとめのあとの欄に反映のボタンは出さない() throws Exception {
        Plan plan = new Plan();
        plan.setStatus(PlanStatus.CREATING);
        plan.setAiDraft("{}");
        when(myPlanService.findPlan(1L)).thenReturn(Optional.of(plan));
        when(myPlanService.buildView(plan)).thenReturn(new MyPlanView("作成中", true,
                List.of(new MyPlanView.Item("concept", "コンセプト", "森の中のガーデンで、ゆったりと", "理由")),
                List.of(), List.of(), List.of(), false, LocalDateTime.of(2026, 12, 9, 10, 0)));
        when(aiChatService.deepDiveState(1L)).thenReturn(DeepDiveState.FINISHED);

        mockMvc.perform(get(PAGE).with(user(CUSTOMER)))
                .andExpect(model().attribute("canReflect", false))
                .andExpect(content().string(not(containsString("id=\"reflectForm\""))))
                .andExpect(content().string(not(containsString("id=\"chatReflect\""))))
                .andExpect(content().string(containsString("id=\"chatRestart\"")));
    }

    @Test
    void 質問モードを指定したら_プランがあっても質問モードで開き_回の状態は見ない() throws Exception {
        givenPlanReadable();

        mockMvc.perform(get(PAGE).param("mode", "question").with(user(CUSTOMER)))
                .andExpect(model().attribute("deepMode", false))
                .andExpect(model().attribute("canDeepDive", true))
                .andExpect(content().string(containsString("data-mode=\"question\"")))
                .andExpect(content().string(not(containsString("id=\"chatSkip\""))));

        verify(aiChatService, never()).deepDiveState(anyLong());
    }

    @Test
    void プランが無ければ_深掘りモードを押せず理由を出し_質問モードで開く() throws Exception {
        mockMvc.perform(get(PAGE).with(user(CUSTOMER)))
                .andExpect(status().isOk())
                .andExpect(model().attribute("deepMode", false))
                .andExpect(model().attribute("canDeepDive", false))
                .andExpect(model().attribute("planReason", NO_PLAN_REASON))
                .andExpect(content().string(containsString("aria-disabled=\"true\"")))
                .andExpect(content().string(containsString(NO_PLAN_REASON)))
                .andExpect(content().string(containsString("data-mode=\"question\"")));

        verify(aiChatService, never()).deepDiveState(anyLong());
    }

    @Test
    void プランが無いのに深掘りモードを指定しても_質問モードで開く() throws Exception {
        mockMvc.perform(get(PAGE).param("mode", "deepdive").with(user(CUSTOMER)))
                .andExpect(model().attribute("deepMode", false))
                .andExpect(content().string(containsString(NO_PLAN_REASON)));
    }

    @Test
    void 画面に_質問の番号の2_5は出さない() throws Exception {
        givenPlanReadable();
        when(aiChatService.deepDiveState(1L)).thenReturn(DeepDiveState.IN_PROGRESS);

        mockMvc.perform(get(PAGE).with(user(CUSTOMER)))
                .andExpect(content().string(not(containsString("2/5"))))
                .andExpect(content().string(not(containsString("2 / 5"))));
    }

    @Test
    void プランに反映のボタンは_回の状態によらず従来の条件のまま() throws Exception {
        givenPlanReadable();
        when(aiChatService.deepDiveState(1L)).thenReturn(DeepDiveState.NONE);

        mockMvc.perform(get(PAGE).with(user(CUSTOMER)))
                .andExpect(content().string(containsString("action=\"/plan/generating/reflect\"")));
    }

    @Test
    void 画像の頼み方は_質問モードの画面に入力欄の箱の外で出し_深掘りモードには出さない() throws Exception {
        givenPlanReadable();

        String question = mockMvc.perform(get(PAGE).param("mode", "question").with(user(CUSTOMER)))
                .andExpect(content().string(containsString("id=\"chatImagePrompt\"")))
                .andReturn().getResponse().getContentAsString();
        // 箱（chatForm）より前にある＝スマホで画面の下に付いてくる箱の中に入っていない
        assertThat(question.indexOf("id=\"chatImagePrompt\"")).isLessThan(question.indexOf("id=\"chatForm\""));

        when(aiChatService.deepDiveState(1L)).thenReturn(DeepDiveState.IN_PROGRESS);
        mockMvc.perform(get(PAGE).with(user(CUSTOMER)))
                .andExpect(content().string(not(containsString("chatImagePrompt"))));
    }

    @Test
    void 冒頭の文は_深掘りモードと質問モードで出し分ける() throws Exception {
        givenPlanReadable();
        when(aiChatService.deepDiveState(1L)).thenReturn(DeepDiveState.IN_PROGRESS);

        mockMvc.perform(get(PAGE).with(user(CUSTOMER)))
                .andExpect(content().string(containsString("AIがいくつか質問します。思ったことを、そのまま答えてください。")))
                .andExpect(content().string(not(containsString("結婚式で気になることを、気軽に聞いてください。"))));

        mockMvc.perform(get(PAGE).param("mode", "question").with(user(CUSTOMER)))
                .andExpect(content().string(containsString("結婚式で気になることを、気軽に聞いてください。")))
                .andExpect(content().string(not(containsString("AIがいくつか質問します。"))));
    }

    // ---- 会員ホームへの入口・モードの説明・「この質問を飛ばす」（F-1） ----

    @Test
    void 会員ホームへの戻る入口は_見出しの上に出し_リンク先はトップ() throws Exception {
        givenPlanReadable();

        String html = mockMvc.perform(get(PAGE).with(user(CUSTOMER)))
                .andExpect(content().string(containsString("class=\"deepdive-back__link\"")))
                .andExpect(content().string(containsString("<span class=\"icon icon--back\">会員ホームに戻る</span>")))
                .andReturn().getResponse().getContentAsString();

        // 見出し（h1）より前にある
        assertThat(html.indexOf("会員ホームに戻る")).isLessThan(html.indexOf("<h1 class=\"page-title\">"));
        // 戻る先は / で、リンクの中の文字として出している
        assertThat(html).containsPattern("<a href=\"/\"[^>]*class=\"deepdive-back__link\">");
    }

    @Test
    void 戻るの帯は_見出しより前の固定の帯に入り_送信と添付にアイコンを付け_やり直すには付けない() throws Exception {
        givenPlanReadable();

        String html = mockMvc.perform(get(PAGE).with(user(CUSTOMER)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        // 戻るの帯（back-bar）が見出し（h1）より前にある
        assertThat(html.indexOf("class=\"back-bar\"")).isGreaterThan(-1);
        assertThat(html.indexOf("class=\"back-bar\"")).isLessThan(html.indexOf("<h1 class=\"page-title\">"));
        // 送信と添付のボタンに、同じ種類のアイコンを付ける
        assertThat(html).contains("class=\"deepdive-chat__submit icon icon--send\" id=\"chatSubmit\"");
        assertThat(html).contains("class=\"deepdive-chat__attach-button icon icon--attach\" for=\"chatFile\"");
        // 送信でないボタン（やり直す）には、アイコンを付けない
        assertThat(html).contains("class=\"deepdive-chat__submit deepdive-chat__retry\" id=\"chatRetry\"");
    }

    @Test
    void モードの説明は_深掘りでも質問でも出し_プランが無くても出す() throws Exception {
        givenPlanReadable();
        when(aiChatService.deepDiveState(1L)).thenReturn(DeepDiveState.NONE);

        mockMvc.perform(get(PAGE).with(user(CUSTOMER)))
                .andExpect(content().string(containsString("深掘りモード：今のプランについて、AIが5つ質問します")))
                .andExpect(content().string(containsString("質問モード：あなたから、AIに自由に質問できます")));

        mockMvc.perform(get(PAGE).param("mode", "question").with(user(CUSTOMER)))
                .andExpect(content().string(containsString("深掘りモード：今のプランについて、AIが5つ質問します")))
                .andExpect(content().string(containsString("質問モード：あなたから、AIに自由に質問できます")));

        // プランが無いとき（深掘りを押せないとき）も、両方の説明を出す
        mockMvc.perform(get(PAGE).with(user(new LoginUser(2L, "noplan@example.com", null, "プランなし", UserRole.CUSTOMER))))
                .andExpect(content().string(containsString(NO_PLAN_REASON)))
                .andExpect(content().string(containsString("深掘りモード：今のプランについて、AIが5つ質問します")))
                .andExpect(content().string(containsString("質問モード：あなたから、AIに自由に質問できます")));
    }

    @Test
    void 深掘りの回の途中は_この質問を飛ばすと_説明をボタンにつなぐ() throws Exception {
        givenPlanReadable();
        when(aiChatService.deepDiveState(1L)).thenReturn(DeepDiveState.IN_PROGRESS);

        mockMvc.perform(get(PAGE).with(user(CUSTOMER)))
                .andExpect(content().string(containsString("id=\"chatSkip\"")))
                .andExpect(content().string(containsString("aria-describedby=\"chatSkipNote\"")))
                .andExpect(content().string(containsString("この質問を飛ばす")))
                .andExpect(content().string(containsString("id=\"chatSkipNote\"")))
                .andExpect(content().string(containsString("答えずに、別の話題の質問に変えます")))
                .andExpect(content().string(not(containsString("次の質問へ"))));
    }

    @Test
    void 質問モードの画面には_この質問を飛ばすも_その説明も出さない() throws Exception {
        givenPlanReadable();

        mockMvc.perform(get(PAGE).param("mode", "question").with(user(CUSTOMER)))
                .andExpect(content().string(not(containsString("この質問を飛ばす"))))
                .andExpect(content().string(not(containsString("chatSkipNote"))))
                .andExpect(content().string(not(containsString("答えずに、別の話題の質問に変えます"))));
    }

    // ---- 深掘りの答え（JSON と添付つき） ----

    @Test
    void 答えを受けると_次の質問を返し_回が終わったら_doneがtrue() throws Exception {
        when(aiChatService.answerDeepDive(eq(1L), anyString(), any())).thenReturn(new ChatReply("まとめです。", true));
        when(aiChatService.deepDiveState(1L)).thenReturn(DeepDiveState.FINISHED);

        sendJson(ANSWERS, "{\"content\":\"式は秋がいいです\"}", null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ok").value(true))
                .andExpect(jsonPath("$.reply").value("まとめです。"))
                .andExpect(jsonPath("$.done").value(true));

        verify(aiChatService).answerDeepDive(1L, "式は秋がいいです", null);
    }

    @Test
    void 答えのあとも回の途中なら_doneはfalse() throws Exception {
        when(aiChatService.answerDeepDive(eq(1L), anyString(), any())).thenReturn(new ChatReply("次の質問です。", true));
        when(aiChatService.deepDiveState(1L)).thenReturn(DeepDiveState.IN_PROGRESS);

        sendJson(ANSWERS, "{\"content\":\"はい\"}", null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reply").value("次の質問です。"))
                .andExpect(jsonPath("$.done").value(false));
    }

    @Test
    void 答えが空なら_AIを呼ばず400と理由を返す() throws Exception {
        when(aiChatService.answerDeepDive(anyLong(), anyString(), any()))
                .thenThrow(new IllegalArgumentException("発言を入力してください。"));

        sendJson(ANSWERS, "{\"content\":\"\"}", null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.ok").value(false))
                .andExpect(jsonPath("$.message").value("発言を入力してください。"));
    }

    @Test
    void 答えに添付がつくと_ファイルを受け取って深掘りの答えとして送る() throws Exception {
        when(aiChatService.answerDeepDive(eq(1L), eq("写真です"), any(AiAttachment.class)))
                .thenReturn(new ChatReply("写真を見ました。", true));
        when(aiChatService.deepDiveState(1L)).thenReturn(DeepDiveState.IN_PROGRESS);

        mockMvc.perform(multipart(ANSWERS).file(new MockMultipartFile("file", "photo.png", "image/png", PNG_DATA))
                        .param("content", "写真です")
                        .with(user(CUSTOMER)).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reply").value("写真を見ました。"))
                .andExpect(jsonPath("$.done").value(false));

        verify(aiChatService).answerDeepDive(eq(1L), eq("写真です"), any(AiAttachment.class));
    }

    @Test
    void 添付が2件のときは_AIを呼ばず400を返す() throws Exception {
        mockMvc.perform(multipart(ANSWERS)
                        .file(new MockMultipartFile("file", "a.png", "image/png", PNG_DATA))
                        .file(new MockMultipartFile("file", "b.png", "image/png", PNG_DATA))
                        .param("content", "写真です")
                        .with(user(CUSTOMER)).with(csrf()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.ok").value(false));

        verify(aiChatService, never()).answerDeepDive(anyLong(), anyString(), any());
    }

    // ---- 状態が合わないとき（回の途中でない・回の途中で1問目を頼む） ----

    @Test
    void 回の途中でないのに答えが来たら_409と読み直しの案内を返し_失敗の回数には数えない() throws Exception {
        when(aiChatService.answerDeepDive(anyLong(), anyString(), any()))
                .thenThrow(new IllegalStateException("深掘りの回の途中ではありません。"));
        MockHttpSession session = new MockHttpSession();

        sendJson(ANSWERS, "{\"content\":\"はい\"}", session)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.ok").value(false))
                .andExpect(jsonPath("$.message").value("画面を読み込み直してください。"));

        // 次に AI が失敗しても、1回目として数えられる（giveUp は false のまま）
        doThrow(new AiException("時間切れ")).when(aiChatService).answerDeepDive(anyLong(), anyString(), any());
        sendJson(ANSWERS, "{\"content\":\"はい\"}", session)
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.giveUp").value(false));
    }

    @Test
    void 回の途中で1問目を頼んだら_409を返す() throws Exception {
        when(aiChatService.startDeepDive(1L)).thenThrow(new IllegalStateException("深掘りの回の途中なので、1問目は作りません。"));

        sendJson(START, "", null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("画面を読み込み直してください。"));
    }

    // ---- 次の質問へ・1問目 ----

    @Test
    void 次の質問へは_飛ばす処理を呼び_返事を200で返す() throws Exception {
        when(aiChatService.skipDeepDiveQuestion(1L)).thenReturn(new ChatReply("別の話題ですが、会場は？", true));
        when(aiChatService.deepDiveState(1L)).thenReturn(DeepDiveState.IN_PROGRESS);

        mockMvc.perform(post(SKIP).with(user(CUSTOMER)).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ok").value(true))
                .andExpect(jsonPath("$.reply").value("別の話題ですが、会場は？"))
                .andExpect(jsonPath("$.done").value(false));

        verify(aiChatService).skipDeepDiveQuestion(1L);
    }

    @Test
    void もう一度深掘りするは_開始の処理を呼び_新しい回の1問目を返す() throws Exception {
        when(aiChatService.startDeepDive(1L)).thenReturn(new ChatReply("1問目です。", true));
        when(aiChatService.deepDiveState(1L)).thenReturn(DeepDiveState.IN_PROGRESS);

        mockMvc.perform(post(START).with(user(CUSTOMER)).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reply").value("1問目です。"))
                .andExpect(jsonPath("$.done").value(false));

        verify(aiChatService).startDeepDive(1L);
    }

    @Test
    void 保存できなかったときは_返事と案内を返し_失敗の回数は変えない() throws Exception {
        when(aiChatService.skipDeepDiveQuestion(1L)).thenReturn(new ChatReply("次の質問です。", false));
        when(aiChatService.deepDiveState(1L)).thenReturn(DeepDiveState.IN_PROGRESS);

        mockMvc.perform(post(SKIP).with(user(CUSTOMER)).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reply").value("次の質問です。"))
                .andExpect(jsonPath("$.saved").value(false))
                .andExpect(jsonPath("$.notice").exists());
    }

    @Test
    void 回の状態が読めなくても_返事は200で返し_doneはfalse() throws Exception {
        when(aiChatService.startDeepDive(1L)).thenReturn(new ChatReply("1問目です。", true));
        when(aiChatService.deepDiveState(1L)).thenThrow(new DataAccessResourceFailureException("DB 停止"));

        mockMvc.perform(post(START).with(user(CUSTOMER)).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reply").value("1問目です。"))
                .andExpect(jsonPath("$.done").value(false));
    }

    // ---- 失敗の数え方（深掘りの各 POST も、質問モードと同じ） ----

    @Test
    void 深掘りのAIの失敗は_502と_giveUpを返し_3回続くとtrueになる() throws Exception {
        when(aiChatService.startDeepDive(1L)).thenThrow(new AiException("時間切れ"));
        MockHttpSession session = new MockHttpSession();

        sendJson(START, "", session).andExpect(status().isBadGateway()).andExpect(jsonPath("$.giveUp").value(false));
        sendJson(START, "", session).andExpect(status().isBadGateway()).andExpect(jsonPath("$.giveUp").value(false));
        sendJson(START, "", session).andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.ok").value(false))
                .andExpect(jsonPath("$.giveUp").value(true));
    }

    @Test
    void 深掘りの答えが成功すると_失敗の数えどおりに数え直す() throws Exception {
        when(aiChatService.answerDeepDive(anyLong(), anyString(), any())).thenThrow(new AiException("時間切れ"));
        MockHttpSession session = new MockHttpSession();
        sendJson(ANSWERS, "{\"content\":\"はい\"}", session).andExpect(status().isBadGateway());
        sendJson(ANSWERS, "{\"content\":\"はい\"}", session).andExpect(status().isBadGateway());

        doReturn(new ChatReply("次です。", true)).when(aiChatService).answerDeepDive(anyLong(), anyString(), any());
        sendJson(ANSWERS, "{\"content\":\"はい\"}", session).andExpect(status().isOk());

        doThrow(new AiException("時間切れ")).when(aiChatService).answerDeepDive(anyLong(), anyString(), any());
        sendJson(ANSWERS, "{\"content\":\"はい\"}", session)
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.giveUp").value(false));
    }

    @Test
    void 深掘りの履歴の読み出しがDBの失敗なら_502と案内を返し_中の例外は出さない() throws Exception {
        when(aiChatService.skipDeepDiveQuestion(1L)).thenThrow(new DataAccessResourceFailureException("DB 停止"));

        mockMvc.perform(post(SKIP).with(user(CUSTOMER)).with(csrf()))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.ok").value(false))
                .andExpect(jsonPath("$.message").value(containsString("読み込めませんでした")))
                .andExpect(jsonPath("$.giveUp").value(false));
    }

    // ---- 右の列の折りたたみ（F-2：992px 未満で閉じる。HTML は開いた状態で出す） ----

    @Test
    void 右の列の2つの折りたたみは_HTMLでは開いて出し_見出しはsummaryの中にid付きで残す() throws Exception {
        givenPlanReadable();
        when(aiChatService.deepDiveState(1L)).thenReturn(DeepDiveState.NONE);

        String html = mockMvc.perform(get(PAGE).with(user(CUSTOMER)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        // 両方の details は、JS が動かなくても開いた状態で出す
        assertThat(html).containsPattern("<details[^>]*id=\"planDetails\"[^>]* open>");
        assertThat(html).containsPattern("<details[^>]*id=\"answersDetails\"[^>]* open>");
        // 見出しは summary の中にあり、id と aria-labelledby のつながりを保つ
        assertThat(html).containsPattern("<summary[^>]*>\\s*<h2[^>]*id=\"planTitle\"[^>]*>いまのプラン</h2>\\s*</summary>");
        assertThat(html).containsPattern("<summary[^>]*>\\s*<h2[^>]*id=\"answersTitle\"[^>]*>かんたん質問の答え</h2>\\s*</summary>");
        assertThat(html).contains("aria-labelledby=\"planTitle\"");
        assertThat(html).contains("aria-labelledby=\"answersTitle\"");
    }

    @Test
    void 反映のボタンと_マイプランでくわしく見るは_いまのプランの折りたたみの外に置く() throws Exception {
        givenPlanReadable();
        when(aiChatService.deepDiveState(1L)).thenReturn(DeepDiveState.FINISHED);

        String html = mockMvc.perform(get(PAGE).with(user(CUSTOMER)))
                .andExpect(model().attribute("canReflect", true))
                .andReturn().getResponse().getContentAsString();

        // 最初の </details> は、いまのプランの折りたたみの終わり（プランは右の列の最初に出る）
        int planFoldEnd = html.indexOf("</details>");
        assertThat(html.indexOf("id=\"planDetails\"")).isLessThan(planFoldEnd);
        assertThat(html.indexOf("class=\"deepdive-plan__reflect\"")).isGreaterThan(planFoldEnd);
        assertThat(html.indexOf("class=\"deepdive-plan__link\"")).isGreaterThan(planFoldEnd);
        // 反映のボタン（プランの欄の form）は、折りたたみの外で押せる
        assertThat(html.indexOf("class=\"btn deepdive-plan__button\"")).isGreaterThan(planFoldEnd);
    }

    @Test
    void 右の列の折りたたみに_JSが閉じる仕組みと_広い画面で開く仕組みを置く() throws Exception {
        givenPlanReadable();
        when(aiChatService.deepDiveState(1L)).thenReturn(DeepDiveState.NONE);

        mockMvc.perform(get(PAGE).with(user(CUSTOMER)))
                .andExpect(content().string(containsString("/js/deepdive.js")));

        String js = java.nio.file.Files.readString(
                java.nio.file.Path.of("src/main/resources/static/js/deepdive.js"));
        assertThat(js).contains("window.matchMedia('(max-width: 991.98px)')");
        assertThat(js).contains("sideNarrow.addEventListener('change', applySideFolds)");
    }

    @Test
    void 答えの候補は_吹き出しの中に文字列でボタンを作り_回が終わったあとは出さず_読み込み直しでも出し直す() throws Exception {
        String js = java.nio.file.Files.readString(
                java.nio.file.Path.of("src/main/resources/static/js/deepdive.js"));
        // 候補の文字は textContent で入れ、「自分で書く」は入力欄にカーソルを移すだけで送らない
        assertThat(js).contains("button.textContent = text;");
        assertThat(js).contains("own.textContent = '自分で書く';");
        assertThat(js).contains("input.focus();");
        // 候補を押すと、その文字を POST /answers の content として送る（入力欄には触らない）
        assertThat(js).contains("JSON.stringify({ content: text }), true);");
        // 回が終わった返事には候補を出さず、multiple が true のときはいくつか選ぶ形で出す（F-5）
        assertThat(js).contains("if (result.done !== true) {");
        assertThat(js).contains("attachChoices(reply, result.choices);");
        assertThat(js).contains("choices.multiple === true");
        // 読み込んだときは #chatChoicesInit から履歴の最後の AI の吹き出しに出し直す
        assertThat(js).contains("document.getElementById('chatChoicesInit')");
        assertThat(js).contains("showInitialChoices();");
        // 送信中は候補（「自分で書く」以外）を押せない
        assertThat(js).contains("log.querySelectorAll('.deepdive-choices__option')");
    }

    @Test
    void いくつか選ぶ候補は_aria_pressedで選びと解除をし_送るボタンは1つ以上選ぶまで押せず_表示の順に読点でつないで送る() throws Exception {
        String js = java.nio.file.Files.readString(
                java.nio.file.Path.of("src/main/resources/static/js/deepdive.js"));
        // 候補は aria-pressed で選んだ・選んでいないを表し、押しても送らない（選ぶ・外すだけ）
        assertThat(js).contains("button.setAttribute('aria-pressed', 'false');");
        assertThat(js).contains("button.setAttribute('aria-pressed', pressed ? 'true' : 'false');");
        // 「選んだ答えで送る」は最初は押せず、送信中と未選択のときは押せない。送信は1つの文として sendChoice に渡す
        assertThat(js).contains("send.textContent = '選んだ答えで送る';");
        assertThat(js).contains("send.disabled = true;");
        assertThat(js).contains("send.disabled = on || pickedTexts(send.parentNode).length === 0;");
        assertThat(js).contains("sendChoice(picked.join('、'));");
        // 選んだ文字は表示の順（DOM の順）に集める
        assertThat(js).contains("area.querySelectorAll('.deepdive-choices__option')");
        // ヒント（いくつか選ぶ用）と、候補の文字は textContent で入れる
        assertThat(js).contains("'当てはまるものを選んで、送ってください。'");
        assertThat(js).contains("button.textContent = text;");
    }

    // ---- 補助 ----

    /** 完了した AI 提案のプラン（読める状態）を、ログインした顧客のプランとして用意する。 */
    private void givenPlanReadable() {
        Plan plan = new Plan();
        plan.setStatus(PlanStatus.CUSTOMER_DRAFT_REVIEW);
        plan.setAiDraft("{}");
        when(myPlanService.findPlan(1L)).thenReturn(Optional.of(plan));
        when(myPlanService.buildView(plan)).thenReturn(new MyPlanView("AI提案確認中", true,
                List.of(new MyPlanView.Item("concept", "コンセプト", "森の中のガーデンで、ゆったりと", "理由")),
                List.of(), List.of(), List.of(), false, LocalDateTime.of(2026, 12, 9, 10, 0)));
    }

    private ResultActions sendJson(String path, String json, MockHttpSession session) throws Exception {
        MockHttpServletRequestBuilder request = post(path)
                .with(user(CUSTOMER))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(json);
        if (session != null) {
            request.session(session);
        }
        return mockMvc.perform(request);
    }
}
