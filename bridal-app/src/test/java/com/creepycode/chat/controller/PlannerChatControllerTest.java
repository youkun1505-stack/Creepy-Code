package com.creepycode.chat.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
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
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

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
import com.creepycode.chat.dto.PlannerChatScreen;
import com.creepycode.chat.entity.MessageType;
import com.creepycode.chat.service.ChatInputException;
import com.creepycode.chat.service.ChatPlanNotFoundException;
import com.creepycode.chat.service.ChatService;
import com.creepycode.common.config.SecurityConfig;

/**
 * プランナーのチャット画面（P-17）の Controller のテスト。DB は使わず、Service は偽物にする。
 */
@WebMvcTest(PlannerChatController.class)
@Import(SecurityConfig.class)
class PlannerChatControllerTest {

    private static final String PATH = "/planner/plans/10/chat";
    private static final String SEND_PATH = "/planner/plans/10/chat/messages";
    private static final String OTHER_PATH = "/planner/plans/99/chat";
    private static final LoginUser PLANNER =
            new LoginUser(2L, "planner@example.com", null, "テスト プランナー", UserRole.PLANNER);
    private static final LoginUser CUSTOMER =
            new LoginUser(1L, "customer@example.com", null, "テスト 顧客", UserRole.CUSTOMER);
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
    void setUp() {
        when(chatService.findScreenForPlanner(2L, 10L)).thenReturn(new PlannerChatScreen("山田 花子", List.of(
                new ChatMessageRow(false, "山田 花子", "よろしくお願いします", SENT_AT),
                new ChatMessageRow(true, "テスト プランナー", "承知しました", SENT_AT.plusMinutes(1)))));
    }

    // ---- 表示 ----

    @Test
    void ログインしていないとログイン画面へ送り_一覧は読まない() throws Exception {
        mockMvc.perform(get(PATH))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/auth/login"));
        verify(chatService, never()).findScreenForPlanner(any(), any());
    }

    @Test
    void お客様と管理者は開けず_403になる() throws Exception {
        mockMvc.perform(get(PATH).with(user(CUSTOMER))).andExpect(status().isForbidden());
        mockMvc.perform(get(PATH).with(user(ADMIN))).andExpect(status().isForbidden());
        verify(chatService, never()).findScreenForPlanner(any(), any());
    }

    @Test
    void 担当プランナーは開けて_お客様の名前と一覧と入力欄と最新を表示のボタンを出す() throws Exception {
        mockMvc.perform(get(PATH).with(user(PLANNER)))
                .andExpect(status().isOk())
                .andExpect(view().name("chat/planner-chat"))
                .andExpect(model().attribute("planId", 10L))
                .andExpect(model().attribute("maxLength", 2000))
                .andExpect(content().string(containsString("お客様：")))
                .andExpect(content().string(containsString("山田 花子")))
                .andExpect(content().string(containsString("よろしくお願いします")))
                .andExpect(content().string(containsString("承知しました")))
                .andExpect(content().string(containsString("2026/11/20 09:00")))
                .andExpect(content().string(containsString("action=\"/planner/plans/10/chat/messages?_csrf=")))
                .andExpect(content().string(containsString("href=\"/planner/plans/10/chat\"")))
                .andExpect(content().string(containsString("最新を表示")))
                .andExpect(content().string(containsString("href=\"/planner/dashboard\"")));
        verify(chatService).findScreenForPlanner(2L, 10L);
    }

    @Test
    void プラン詳細へ戻るリンクと_担当プラン一覧へ戻るリンクを出す() throws Exception {
        mockMvc.perform(get(PATH).with(user(PLANNER)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("プラン詳細に戻る")))
                .andExpect(content().string(containsString("href=\"/planner/plans/10\"")))
                .andExpect(content().string(containsString("担当プラン一覧に戻る")));
    }

    @Test
    void 担当外や存在しないプランは_404になる() throws Exception {
        when(chatService.findScreenForPlanner(2L, 99L)).thenThrow(new ChatPlanNotFoundException());

        mockMvc.perform(get(OTHER_PATH).with(user(PLANNER)))
                .andExpect(status().isNotFound());
    }

    @Test
    void エラーの理由が引き継がれていれば_画面に出す() throws Exception {
        mockMvc.perform(get(PATH).with(user(PLANNER))
                        .flashAttr("errorMessage", "メッセージは2000文字以内で入力してください")
                        .flashAttr("draft", "下書きの文"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("メッセージは2000文字以内で入力してください")))
                .andExpect(content().string(containsString("下書きの文")));
    }

    @Test
    void 本文のスクリプトは_そのまま出さず_文字として出す() throws Exception {
        when(chatService.findScreenForPlanner(2L, 10L)).thenReturn(new PlannerChatScreen("山田 花子", List.of(
                new ChatMessageRow(false, "山田 花子", "<script>alert1</script>", SENT_AT))));

        mockMvc.perform(get(PATH).with(user(PLANNER)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("&lt;script&gt;alert1&lt;/script&gt;")))
                .andExpect(content().string(not(containsString("<script>alert1</script>"))));
    }

    @Test
    void 入力欄のフォームには_CSRFの隠し項目を入れる() throws Exception {
        mockMvc.perform(get(PATH).with(user(PLANNER)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("name=\"_csrf\"")))
                // 送信先の URL にも CSRF の値を付ける（10MB 超えで本文が読めなくても検査が通るように）
                .andExpect(content().string(containsString("action=\"/planner/plans/10/chat/messages?_csrf=")));
    }

    // ---- 送信 ----

    @Test
    void 担当プランナーの送信は_本文を渡して_同じプランのチャットへ戻す() throws Exception {
        mockMvc.perform(post(SEND_PATH).with(user(PLANNER)).with(csrf())
                        .param("content", "お見積もりを送ります"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl(PATH));
        verify(chatService).sendByPlanner(2L, 10L, "お見積もりを送ります", null);
    }

    @Test
    void 空の送信は_理由を画面に返して_同じプランのチャットへ戻す() throws Exception {
        doThrow(new ChatInputException("メッセージを入力してください"))
                .when(chatService).sendByPlanner(eq(2L), eq(10L), any(), any());

        mockMvc.perform(post(SEND_PATH).with(user(PLANNER)).with(csrf()).param("content", "  "))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl(PATH))
                .andExpect(flash().attribute("errorMessage", "メッセージを入力してください"));
    }

    @Test
    void 担当外のプランへの送信は_404になり_保存しない() throws Exception {
        doThrow(new ChatPlanNotFoundException())
                .when(chatService).sendByPlanner(eq(2L), eq(99L), any(), any());

        mockMvc.perform(post("/planner/plans/99/chat/messages").with(user(PLANNER)).with(csrf())
                        .param("content", "こんにちは"))
                .andExpect(status().isNotFound());
    }

    @Test
    void CSRFの値が無い送信は断り_保存しない() throws Exception {
        mockMvc.perform(post(SEND_PATH).with(user(PLANNER))
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED).param("content", "こんにちは"))
                .andExpect(status().isForbidden());
        verify(chatService, never()).sendByPlanner(any(), any(), any(), any());
    }

    @Test
    void お客様と管理者の送信は_403になり_保存しない() throws Exception {
        mockMvc.perform(post(SEND_PATH).with(user(CUSTOMER)).with(csrf()).param("content", "こんにちは"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post(SEND_PATH).with(user(ADMIN)).with(csrf()).param("content", "こんにちは"))
                .andExpect(status().isForbidden());
        verify(chatService, never()).sendByPlanner(any(), any(), any(), any());
    }

    // ---- 現在のプランを送る ----

    @Test
    void 担当プランナーの現在のプラン送信は_担当プランの要点を送って_同じプランのチャットへ戻す() throws Exception {
        mockMvc.perform(post("/planner/plans/10/chat/plan").with(user(PLANNER)).with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl(PATH));
        verify(chatService).sendPlanByPlanner(2L, 10L);
    }

    @Test
    void 担当外のプランへの現在のプラン送信は_404になり_保存しない() throws Exception {
        doThrow(new ChatPlanNotFoundException()).when(chatService).sendPlanByPlanner(2L, 99L);

        mockMvc.perform(post("/planner/plans/99/chat/plan").with(user(PLANNER)).with(csrf()))
                .andExpect(status().isNotFound());
    }

    @Test
    void CSRFの値が無い現在のプラン送信は断り_保存しない() throws Exception {
        mockMvc.perform(post("/planner/plans/10/chat/plan").with(user(PLANNER)))
                .andExpect(status().isForbidden());
        verify(chatService, never()).sendPlanByPlanner(any(), any());
    }

    @Test
    void お客様と管理者の現在のプラン送信は_403になり_保存しない() throws Exception {
        mockMvc.perform(post("/planner/plans/10/chat/plan").with(user(CUSTOMER)).with(csrf()))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/planner/plans/10/chat/plan").with(user(ADMIN)).with(csrf()))
                .andExpect(status().isForbidden());
        verify(chatService, never()).sendPlanByPlanner(any(), any());
    }

    @Test
    void 現在のプランを送るボタンを_入力欄の近くに出す() throws Exception {
        mockMvc.perform(get(PATH).with(user(PLANNER)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("現在のプランを送る")))
                // CSRF の値はアドレスに付けず、同じフォームの中の隠し項目で送る
                .andExpect(content().string(not(containsString("action=\"/planner/plans/10/chat/plan?_csrf="))))
                .andExpect(content().string(matchesPattern(
                        "(?s).*action=\"/planner/plans/10/chat/plan\"[^>]*>(?:(?!</form>).)*name=\"_csrf\".*")));
    }

    @Test
    void 送ったプランのメッセージは_プランの見出しと_プランの画面へのリンクを出す() throws Exception {
        when(chatService.findScreenForPlanner(2L, 10L)).thenReturn(new PlannerChatScreen("山田 花子", List.of(
                new ChatMessageRow(10L, true, "テスト プランナー", "現在のプランの状態：検討中", SENT_AT,
                        null, null, false, MessageType.PLAN))));

        mockMvc.perform(get(PATH).with(user(PLANNER)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("chat-item--plan")))
                .andExpect(content().string(containsString("<p class=\"chat-plan__title\">プラン</p>")))
                .andExpect(content().string(containsString("現在のプランの状態：検討中")))
                .andExpect(content().string(containsString("href=\"/planner/plans/10\">プランの画面を見る</a>")));
    }

    @Test
    void 普通の文章には_プランの見出しもリンクも出さない() throws Exception {
        mockMvc.perform(get(PATH).with(user(PLANNER)))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("chat-plan__title"))))
                .andExpect(content().string(not(containsString("chat-plan__link"))))
                .andExpect(content().string(not(containsString("chat-item--plan"))));
    }

    // ---- 枠のボタン（chat-button と chat-button--secondary） ----

    @Test
    void 戻るリンクの2つは_枠のボタンで出し_間の区切りを出さない() throws Exception {
        String html = mockMvc.perform(get(PATH).with(user(PLANNER)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertTrue(linkClasses(html, "プラン詳細に戻る").containsAll(Set.of("chat-button", "chat-button--secondary")));
        assertTrue(linkClasses(html, "担当プラン一覧に戻る").containsAll(Set.of("chat-button", "chat-button--secondary")));

        // 戻るのブロックの中には「／」を入れない（レイアウトの別の場所には使われているので、ブロックの中だけを見る）
        Matcher block = Pattern.compile("<p class=\"chat-back[^\"]*\">(.*?)</p>", Pattern.DOTALL).matcher(html);
        assertTrue(block.find(), "戻るのブロックが見つからない");
        assertFalse(block.group(1).contains("／"));
    }

    @Test
    void 会話の中のプランの画面を見るリンクは_枠のボタンで出す() throws Exception {
        when(chatService.findScreenForPlanner(2L, 10L)).thenReturn(new PlannerChatScreen("山田 花子", List.of(
                new ChatMessageRow(10L, true, "テスト プランナー", "現在のプランの状態：検討中", SENT_AT,
                        null, null, false, MessageType.PLAN))));

        String html = mockMvc.perform(get(PATH).with(user(PLANNER)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertTrue(linkClasses(html, "プランの画面を見る").containsAll(Set.of("chat-button", "chat-button--secondary")));
    }

    @Test
    void 戻るの帯は見出しより前にあり_戻るとアイコンを出し_下に古い戻るは無い() throws Exception {
        String html = mockMvc.perform(get(PATH).with(user(PLANNER)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        // 戻るの帯は、見出し（h1）より前にある（スクロールしても上に残る）
        Matcher bar = Pattern.compile("<p class=\"chat-back[^\"]*\\bback-bar\\b[^\"]*\">(.*?)</p>", Pattern.DOTALL).matcher(html);
        assertTrue(bar.find(), "戻るの帯が見つからない");
        int titleAt = html.indexOf("<h1 class=\"chat-title\">");
        assertTrue(titleAt >= 0, "見出しが見つからない");
        assertTrue(bar.start() < titleAt, "戻るの帯が見出しより後ろにある");

        // 戻るの2つは、帯の中にあり、アイコン（左向きの矢印）の class を持つ
        assertTrue(linkClasses(html, "プラン詳細に戻る").containsAll(Set.of("icon", "icon--back")));
        assertTrue(linkClasses(html, "担当プラン一覧に戻る").containsAll(Set.of("icon", "icon--back")));

        // 戻るは1回ずつだけ（画面の下に古い戻るが残っていない）
        assertTrue(html.indexOf("プラン詳細に戻る") < titleAt);
        assertTrue(html.indexOf("担当プラン一覧に戻る") < titleAt);
        assertEquals(1, countOf(html, "プラン詳細に戻る"));
        assertEquals(1, countOf(html, "担当プラン一覧に戻る"));
    }

    @Test
    void 送るボタンと添付の見出しに_共通のアイコンを付ける() throws Exception {
        String html = mockMvc.perform(get(PATH).with(user(PLANNER)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        Matcher send = Pattern.compile("<button\\s([^>]*)>送る</button>").matcher(html);
        assertTrue(send.find(), "「送る」のボタンが見つからない");
        assertTrue(classesOf(send.group(1)).containsAll(Set.of("chat-button", "icon", "icon--send")));

        Matcher attach = Pattern.compile("<label\\s([^>]*)>添付ファイル（任意）</label>").matcher(html);
        assertTrue(attach.find(), "添付ファイルの見出しが見つからない");
        assertTrue(classesOf(attach.group(1)).containsAll(Set.of("icon", "icon--attach")));
    }

    private static int countOf(String html, String text) {
        return html.split(Pattern.quote(text), -1).length - 1;
    }

    private static Set<String> classesOf(String attributes) {
        Matcher cls = Pattern.compile("class=\"([^\"]*)\"").matcher(attributes);
        assertTrue(cls.find(), "class が無い");
        return new HashSet<>(Arrays.asList(cls.group(1).trim().split("\\s+")));
    }

    /** 本文の中で、指定した文言の &lt;a&gt; を取り出し、その class を集合で返す（class の並び順には頼らない） */
    private static Set<String> linkClasses(String html, String text) {
        Matcher link = Pattern.compile("<a\\s([^>]*)>" + Pattern.quote(text) + "</a>").matcher(html);
        assertTrue(link.find(), "「" + text + "」のリンクが見つからない");
        Matcher cls = Pattern.compile("class=\"([^\"]*)\"").matcher(link.group(1));
        assertTrue(cls.find(), "「" + text + "」のリンクに class が無い");
        return new HashSet<>(Arrays.asList(cls.group(1).trim().split("\\s+")));
    }
}
