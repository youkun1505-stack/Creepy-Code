package com.creepycode.chat.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.creepycode.auth.entity.UserRole;
import com.creepycode.auth.service.LoginUser;
import com.creepycode.chat.dto.ChatMessageRow;
import com.creepycode.chat.dto.ChatScreen;
import com.creepycode.chat.entity.MessageType;
import com.creepycode.chat.service.ChatInputException;
import com.creepycode.chat.service.ChatPlanNotFoundException;
import com.creepycode.chat.service.ChatPlannerNotAssignedException;
import com.creepycode.chat.service.ChatService;
import com.creepycode.common.config.SecurityConfig;

/**
 * 顧客のチャット画面（P-14）の Controller のテスト。DB は使わず、Service は偽物にする。
 */
@WebMvcTest(ChatController.class)
@Import(SecurityConfig.class)
class ChatControllerTest {

    private static final String PATH = "/chat";
    private static final String SEND_PATH = "/chat/messages";
    private static final LoginUser CUSTOMER =
            new LoginUser(1L, "customer@example.com", null, "テスト 顧客", UserRole.CUSTOMER);
    private static final LoginUser PLANNER =
            new LoginUser(2L, "planner@example.com", null, "テスト プランナー", UserRole.PLANNER);
    private static final LoginUser ADMIN =
            new LoginUser(3L, "admin@example.com", null, "テスト 管理者", UserRole.ADMIN);
    private static final LocalDateTime SENT_AT = LocalDateTime.of(2026, 11, 20, 9, 0);

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ChatService chatService;

    @MockitoBean
    private UserDetailsService userDetailsService;

    @BeforeEach
    void setUp() throws Exception {
        when(chatService.findScreenForCustomer(1L)).thenReturn(new ChatScreen(true, List.of(
                new ChatMessageRow(true, "テスト 顧客", "よろしくお願いします", SENT_AT),
                new ChatMessageRow(false, "担当 太郎", "承知しました", SENT_AT.plusMinutes(1)))));
    }

    // ---- 表示 ----

    @Test
    void ログインしていないとログイン画面へ送り_一覧は読まない() throws Exception {
        mockMvc.perform(get(PATH))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/auth/login"));
        verify(chatService, never()).findScreenForCustomer(any());
    }

    @Test
    void プランナーと管理者は開けず_403になる() throws Exception {
        mockMvc.perform(get(PATH).with(user(PLANNER))).andExpect(status().isForbidden());
        mockMvc.perform(get(PATH).with(user(ADMIN))).andExpect(status().isForbidden());
        verify(chatService, never()).findScreenForCustomer(any());
    }

    @Test
    void 顧客は開けて_自分のプランのメッセージ一覧と入力欄と最新を表示のボタンを出す() throws Exception {
        mockMvc.perform(get(PATH).with(user(CUSTOMER)))
                .andExpect(status().isOk())
                .andExpect(view().name("chat/customer-chat"))
                .andExpect(model().attribute("maxLength", 2000))
                .andExpect(content().string(containsString("よろしくお願いします")))
                .andExpect(content().string(containsString("承知しました")))
                .andExpect(content().string(containsString("2026/11/20 09:00")))
                .andExpect(content().string(containsString("action=\"/chat/messages?_csrf=")))
                .andExpect(content().string(containsString("最新を表示")));
        verify(chatService).findScreenForCustomer(1L);
    }

    @Test
    void 戻る帯は_見出しより前の固定の帯に入り_送ると添付にアイコンを付け_古い戻るは出さない() throws Exception {
        String html = mockMvc.perform(get(PATH).with(user(CUSTOMER)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        // 戻る帯（back-bar）が見出し（h1）より前にあり、行き先は / のまま
        assertThat(html.indexOf("class=\"back-bar\"")).isGreaterThan(-1);
        assertThat(html.indexOf("class=\"back-bar\"")).isLessThan(html.indexOf("<h1 class=\"chat-title\">"));
        assertThat(html).contains("<a href=\"/\" class=\"back-bar__button\"><span class=\"icon icon--back\">トップに戻る</span></a>");
        // 画面の下に出していた古い戻る（chat-back）は無い
        assertThat(html).doesNotContain("class=\"chat-back\"");
        // 送るボタンと添付の見出しに、同じ種類のアイコンを付ける
        assertThat(html).contains("class=\"chat-button chat-button--primary icon icon--send\">送る</button>");
        assertThat(html).contains("class=\"chat-form__label icon icon--attach\" for=\"chatFile\">添付ファイル（任意）</label>");
    }

    @Test
    void 担当が未定なら_入力欄を出さず_説明を出す() throws Exception {
        when(chatService.findScreenForCustomer(1L)).thenReturn(new ChatScreen(false, List.of()));

        mockMvc.perform(get(PATH).with(user(CUSTOMER)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("担当プランナーが決まるとチャットを使えます")))
                .andExpect(content().string(not(containsString("action=\"/chat/messages\""))));
    }

    @Test
    void プランが無いときは_500や404にせず_説明を出す() throws Exception {
        when(chatService.findScreenForCustomer(1L)).thenThrow(new ChatPlanNotFoundException());

        mockMvc.perform(get(PATH).with(user(CUSTOMER)))
                .andExpect(status().isOk())
                .andExpect(view().name("chat/customer-chat"))
                .andExpect(content().string(containsString("チャットは、プランができるとご利用いただけます。")))
                .andExpect(content().string(not(containsString("action=\"/chat/messages\""))));
    }

    // ---- プランの合意（Issue #124） ----

    @Test
    void 合意できるときだけ_このプランで合意するのリンクを出す() throws Exception {
        when(chatService.findScreenForCustomer(1L)).thenReturn(new ChatScreen(true, List.of(), true, false));
        mockMvc.perform(get(PATH).with(user(CUSTOMER)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("href=\"/chat/agree\"")))
                .andExpect(content().string(containsString("このプランで合意する")))
                .andExpect(content().string(not(containsString("このプランは合意済みです"))));

        when(chatService.findScreenForCustomer(1L)).thenReturn(new ChatScreen(true, List.of(), false, false));
        mockMvc.perform(get(PATH).with(user(CUSTOMER)))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("href=\"/chat/agree\""))));
    }

    @Test
    void 合意済みなら_合意のリンクは出さず_満足度評価への案内を出す() throws Exception {
        when(chatService.findScreenForCustomer(1L)).thenReturn(new ChatScreen(true, List.of(), false, true));

        mockMvc.perform(get(PATH).with(user(CUSTOMER)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("このプランは合意済みです")))
                .andExpect(content().string(containsString("href=\"/evaluation/planner\"")))
                .andExpect(content().string(not(containsString("href=\"/chat/agree\""))));
    }

    // ---- 送信 ----

    @Test
    void 顧客の送信は_本文を渡して_チャットへ戻す() throws Exception {
        mockMvc.perform(post(SEND_PATH).with(user(CUSTOMER)).with(csrf())
                        .param("content", "式場の希望日について相談です"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl(PATH));
        verify(chatService).sendByCustomer(1L, "式場の希望日について相談です", null);
    }

    @Test
    void 空の送信は_理由を画面に返して_チャットへ戻す() throws Exception {
        doThrow(new ChatInputException("メッセージを入力してください"))
                .when(chatService).sendByCustomer(eq(1L), any(), any());

        mockMvc.perform(post(SEND_PATH).with(user(CUSTOMER)).with(csrf()).param("content", "  "))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl(PATH))
                .andExpect(flash().attribute("errorMessage", "メッセージを入力してください"));
    }

    @Test
    void 長すぎる送信は_理由を画面に返す() throws Exception {
        doThrow(new ChatInputException("メッセージは2000文字以内で入力してください"))
                .when(chatService).sendByCustomer(eq(1L), any(), any());

        mockMvc.perform(post(SEND_PATH).with(user(CUSTOMER)).with(csrf()).param("content", "あ"))
                .andExpect(redirectedUrl(PATH))
                .andExpect(flash().attribute("errorMessage", "メッセージは2000文字以内で入力してください"));
    }

    @Test
    void 担当未定の送信は_説明を画面に返して_500にしない() throws Exception {
        doThrow(new ChatPlannerNotAssignedException())
                .when(chatService).sendByCustomer(eq(1L), any(), any());

        mockMvc.perform(post(SEND_PATH).with(user(CUSTOMER)).with(csrf()).param("content", "こんにちは"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl(PATH))
                .andExpect(flash().attribute("errorMessage", "担当プランナーが決まるとチャットを使えます"));
    }

    @Test
    void プランが無い顧客の送信も_説明を画面に返して_500にしない() throws Exception {
        doThrow(new ChatPlanNotFoundException())
                .when(chatService).sendByCustomer(anyLong(), any(), any());

        mockMvc.perform(post(SEND_PATH).with(user(CUSTOMER)).with(csrf()).param("content", "こんにちは"))
                .andExpect(redirectedUrl(PATH))
                .andExpect(flash().attribute("errorMessage", "チャットは、プランができるとご利用いただけます。"));
    }

    @Test
    void CSRFの値が無い送信は断り_保存しない() throws Exception {
        mockMvc.perform(post(SEND_PATH).with(user(CUSTOMER))
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED).param("content", "こんにちは"))
                .andExpect(status().isForbidden());
        verify(chatService, never()).sendByCustomer(any(), any(), any());
    }

    @Test
    void プランナーと管理者の送信は_403になり_保存しない() throws Exception {
        mockMvc.perform(post(SEND_PATH).with(user(PLANNER)).with(csrf()).param("content", "こんにちは"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post(SEND_PATH).with(user(ADMIN)).with(csrf()).param("content", "こんにちは"))
                .andExpect(status().isForbidden());
        verify(chatService, never()).sendByCustomer(any(), any(), any());
    }

    // ---- 現在のプランを送る ----

    @Test
    void 顧客の現在のプラン送信は_自分のプランの要点を送って_チャットへ戻す() throws Exception {
        mockMvc.perform(post("/chat/plan").with(user(CUSTOMER)).with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl(PATH));
        verify(chatService).sendPlanByCustomer(1L);
    }

    @Test
    void 担当未定の現在のプラン送信は_本文の送信と同じ説明を返して_500にしない() throws Exception {
        doThrow(new ChatPlannerNotAssignedException()).when(chatService).sendPlanByCustomer(1L);

        mockMvc.perform(post("/chat/plan").with(user(CUSTOMER)).with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl(PATH))
                .andExpect(flash().attribute("errorMessage", "担当プランナーが決まるとチャットを使えます"));
    }

    @Test
    void プランが無い顧客の現在のプラン送信は_説明を返して_500にしない() throws Exception {
        doThrow(new ChatPlanNotFoundException()).when(chatService).sendPlanByCustomer(1L);

        mockMvc.perform(post("/chat/plan").with(user(CUSTOMER)).with(csrf()))
                .andExpect(redirectedUrl(PATH))
                .andExpect(flash().attribute("errorMessage", "チャットは、プランができるとご利用いただけます。"));
    }

    @Test
    void CSRFの値が無い現在のプラン送信は断り_保存しない() throws Exception {
        mockMvc.perform(post("/chat/plan").with(user(CUSTOMER)))
                .andExpect(status().isForbidden());
        verify(chatService, never()).sendPlanByCustomer(anyLong());
    }

    @Test
    void プランナーと管理者の現在のプラン送信は_403になり_保存しない() throws Exception {
        mockMvc.perform(post("/chat/plan").with(user(PLANNER)).with(csrf())).andExpect(status().isForbidden());
        mockMvc.perform(post("/chat/plan").with(user(ADMIN)).with(csrf())).andExpect(status().isForbidden());
        verify(chatService, never()).sendPlanByCustomer(anyLong());
    }

    @Test
    void 現在のプランを送るボタンは_担当が未定でも出す() throws Exception {
        when(chatService.findScreenForCustomer(1L)).thenReturn(new ChatScreen(false, List.of()));

        mockMvc.perform(get(PATH).with(user(CUSTOMER)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("現在のプランを送る")))
                // CSRF の値はアドレスに付けず、同じフォームの中の隠し項目で送る
                .andExpect(content().string(not(containsString("action=\"/chat/plan?_csrf="))))
                .andExpect(content().string(matchesPattern(
                        "(?s).*action=\"/chat/plan\"[^>]*>(?:(?!</form>).)*name=\"_csrf\".*")));
    }

    @Test
    void 送ったプランのメッセージは_プランの見出しと_お客様のプランの画面へのリンクを出す() throws Exception {
        when(chatService.findScreenForCustomer(1L)).thenReturn(new ChatScreen(true, List.of(
                new ChatMessageRow(10L, true, "テスト 顧客", "現在のプランの状態：検討中", SENT_AT,
                        null, null, false, MessageType.PLAN))));

        mockMvc.perform(get(PATH).with(user(CUSTOMER)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("chat-item--plan")))
                .andExpect(content().string(containsString("<p class=\"chat-plan__title\">プラン</p>")))
                .andExpect(content().string(containsString("現在のプランの状態：検討中")))
                .andExpect(content().string(containsString("href=\"/plan/myplan\">プランの画面を見る</a>")));
    }

    @Test
    void 普通の文章には_プランの見出しもリンクも出さない() throws Exception {
        mockMvc.perform(get(PATH).with(user(CUSTOMER)))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("chat-plan__title"))))
                .andExpect(content().string(not(containsString("chat-plan__link"))))
                .andExpect(content().string(not(containsString("chat-item--plan"))));
    }
}
