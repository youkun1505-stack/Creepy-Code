package com.creepycode.plan.controller;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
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
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.creepycode.auth.entity.UserRole;
import com.creepycode.auth.service.LoginUser;
import com.creepycode.common.config.SecurityConfig;
import com.creepycode.hearing.dto.HearingAnswerItemView;
import com.creepycode.plan.dto.MyPlanView;
import com.creepycode.plan.dto.PlanEditForm;
import com.creepycode.plan.dto.PlanEditForm.ItemRow;
import com.creepycode.plan.dto.PlanEditInput;
import com.creepycode.plan.dto.PlanEditView;
import com.creepycode.plan.dto.PlannerChatMessageView;
import com.creepycode.plan.dto.PlannerPlanDetail;
import com.creepycode.plan.dto.SimilarCaseResult;
import com.creepycode.plan.dto.SimilarCaseView;
import com.creepycode.plan.service.PlanDraft;
import com.creepycode.plan.service.PlanDraftJson;
import com.creepycode.plan.service.PlanEditException;
import com.creepycode.plan.service.PlanEditFormConverter;
import com.creepycode.plan.service.PlanItem;
import com.creepycode.plan.service.PlanNotFoundException;
import com.creepycode.plan.service.PlannerPlanDetailService;
import com.creepycode.plan.service.ValueSummary;

/**
 * プランナー用のプラン詳細（P-16）の Controller のテスト。DB は使わず、Service は偽物にする。
 * 見る画面（/planner/plans/{id}）と、編集画面（/planner/plans/{id}/edit）を両方確かめる。
 */
@WebMvcTest(PlannerPlanDetailController.class)
@Import({SecurityConfig.class, PlanEditFormConverter.class, PlanDraftJson.class})
class PlannerPlanDetailControllerTest {

    private static final String PATH = "/planner/plans/10";
    private static final String OTHER_PATH = "/planner/plans/99";
    private static final String EDIT_PATH = "/planner/plans/10/edit";
    private static final String OTHER_EDIT_PATH = "/planner/plans/99/edit";
    private static final String NOT_EDITABLE_MESSAGE = "担当プランナーが準備中のプランだけ編集できます";
    private static final LoginUser PLANNER =
            new LoginUser(2L, "planner@example.com", null, "テスト プランナー", UserRole.PLANNER);
    private static final LoginUser CUSTOMER =
            new LoginUser(1L, "customer@example.com", null, "テスト 顧客", UserRole.CUSTOMER);
    private static final LoginUser ADMIN =
            new LoginUser(3L, "admin@example.com", null, "テスト 管理者", UserRole.ADMIN);
    private static final LocalDateTime UPDATED_AT = LocalDateTime.of(2026, 10, 30, 10, 0);
    /** a 要素の（開始タグの属性部分, 文言）を取り出す。文言は要素の中身が文字だけのものに使う。 */
    private static final Pattern ANCHOR = Pattern.compile("<a\\b([^>]*)>([^<]*)</a>");
    private static final Pattern CLASS_ATTRIBUTE = Pattern.compile("class=\"([^\"]*)\"");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private PlanDraftJson draftJson;

    @MockitoBean
    private PlannerPlanDetailService plannerPlanDetailService;

    @MockitoBean
    private UserDetailsService userDetailsService;

    @BeforeEach
    void setUp() {
        MyPlanView draft = new MyPlanView("AI提案確認中", true,
                List.of(new MyPlanView.Item("concept", "コンセプト", "森の中の小さな式", "自然が好きだから")),
                List.of(new MyPlanView.Point("写真", "思い出を残したい")),
                List.of(new MyPlanView.Point("引出物", "")),
                List.of("引出物"), false, UPDATED_AT);
        when(plannerPlanDetailService.findDetail(2L, 10L))
                .thenReturn(new PlannerPlanDetail(10L, "山田 花子", "AI提案確認中", UPDATED_AT, draft,
                        List.of(new HearingAnswerItemView("理想のカップル像", "ナチュラル（やさしい雰囲気）"))));
        // 既定は準備中（編集できる）。準備中以外のテストは、この上から書き換える
        when(plannerPlanDetailService.findEdit(2L, 10L))
                .thenReturn(new PlanEditView(10L, true, "{}", "{}", "詳細"));
    }

    @Test
    void ログインしていないとログイン画面へ送り_詳細は読まない() throws Exception {
        mockMvc.perform(get(PATH))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/auth/login"));
        verify(plannerPlanDetailService, never()).findDetail(any(), any());
    }

    @Test
    void お客様と管理者は開けず_403になる() throws Exception {
        mockMvc.perform(get(PATH).with(user(CUSTOMER))).andExpect(status().isForbidden());
        mockMvc.perform(get(PATH).with(user(ADMIN))).andExpect(status().isForbidden());
        verify(plannerPlanDetailService, never()).findDetail(any(), any());
    }

    @Test
    void 担当プランナーは開けて_詳細を画面に渡す() throws Exception {
        mockMvc.perform(get(PATH).with(user(PLANNER)))
                .andExpect(status().isOk())
                .andExpect(view().name("plan/planner-plan-detail"))
                .andExpect(model().attributeExists("detail"));
        verify(plannerPlanDetailService).findDetail(2L, 10L);
    }

    @Test
    void お客様の名前とステータスと更新日時と大枠を出す() throws Exception {
        mockMvc.perform(get(PATH).with(user(PLANNER)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("山田 花子")))
                .andExpect(content().string(containsString("AI提案確認中")))
                .andExpect(content().string(containsString("2026/10/30 10:00")))
                .andExpect(content().string(containsString("コンセプト")))
                .andExpect(content().string(containsString("森の中の小さな式")))
                .andExpect(content().string(containsString("自然が好きだから")))
                .andExpect(content().string(containsString("写真")))
                .andExpect(content().string(containsString("思い出を残したい")))
                .andExpect(content().string(containsString("削ってよい順")));
    }

    @Test
    void 類似事例の要約と質問案は文字として表示しHTMLは実行できない() throws Exception {
        PlannerPlanDetail original = new PlannerPlanDetail(10L, "山田 花子", "AI提案確認中", UPDATED_AT,
                unreadableView(), List.of(), List.of(), "",
                new SimilarCaseResult(true, "", List.of(new SimilarCaseView(
                        "<script>alert(1)</script>要約", List.of("<img src=x onerror=alert(1)>質問")))));
        when(plannerPlanDetailService.findDetail(2L, 10L)).thenReturn(original);

        mockMvc.perform(get(PATH).with(user(PLANNER)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("似た条件の事例")))
                .andExpect(content().string(containsString("&lt;script&gt;alert(1)&lt;/script&gt;要約")))
                .andExpect(content().string(containsString("&lt;img src=x onerror=alert(1)&gt;質問")))
                .andExpect(content().string(not(containsString("<script>alert(1)</script>"))))
                .andExpect(content().string(not(containsString("<img src=x onerror=alert(1)>"))));
    }

    @Test
    void チャットへのリンクと_担当プラン一覧へ戻るリンクを出す() throws Exception {
        mockMvc.perform(get(PATH).with(user(PLANNER)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("href=\"/planner/plans/10/chat\"")))
                .andExpect(content().string(containsString("href=\"/planner/dashboard\"")));
    }

    @Test
    void 担当プラン一覧へ戻るリンクは_枠のボタンで出す() throws Exception {
        String html = mockMvc.perform(get(PATH).with(user(PLANNER)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        枠のボタンの文言を確かめる(html, "担当プラン一覧に戻る", 1);
    }

    /** 文言が一致する a 要素を全部取り出し、件数と、どれも枠のボタンの class を持つことを確かめる（属性の順番には頼らない）。 */
    private static void 枠のボタンの文言を確かめる(String html, String 文言, int 件数) {
        Matcher anchor = ANCHOR.matcher(html);
        List<String> attributes = new ArrayList<>();
        while (anchor.find()) {
            if (anchor.group(2).equals(文言)) {
                attributes.add(anchor.group(1));
            }
        }
        assertEquals(件数, attributes.size(), "「" + 文言 + "」のリンクの件数");
        for (String attribute : attributes) {
            Matcher classAttribute = CLASS_ATTRIBUTE.matcher(attribute);
            assertTrue(classAttribute.find(), "class が無い: " + attribute);
            List<String> classes = List.of(classAttribute.group(1).trim().split("\\s+"));
            assertTrue(classes.containsAll(List.of("btn", "plan-button", "plan-button--secondary")),
                    "「" + 文言 + "」が枠のボタンではない: " + attribute);
        }
    }

    @Test
    void 見る画面は_ボタンの下に大枠を出し_大枠の見出しをかんたん質問と会話より前に置く() throws Exception {
        String html = mockMvc.perform(get(PATH).with(user(PLANNER)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        int draft = html.indexOf("id=\"planDraftTitle\"");
        assertTrue(draft >= 0, "大枠の見出しが出ていない");
        assertTrue(html.indexOf("href=\"/planner/plans/10/chat\"") < draft, "ボタンが大枠より後ろにある");
        assertTrue(draft < html.indexOf("id=\"planAnswersTitle\""), "大枠がかんたん質問の答えより後ろにある");
        assertTrue(draft < html.indexOf("id=\"planHistoryTitle\""), "大枠が会話の見出しより後ろにある");
    }

    @Test
    void 読めないプランのお知らせは_かんたん質問の答えより前に出す() throws Exception {
        when(plannerPlanDetailService.findDetail(2L, 10L))
                .thenReturn(new PlannerPlanDetail(10L, "山田 花子", "AI提案確認中", UPDATED_AT, unreadableView(),
                        List.of()));

        String html = mockMvc.perform(get(PATH).with(user(PLANNER)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        int notice = html.indexOf("プランを表示できませんでした");
        assertTrue(notice >= 0, "お知らせが出ていない");
        assertTrue(notice < html.indexOf("id=\"planAnswersTitle\""), "お知らせがかんたん質問の答えより後ろにある");
    }

    @Test
    void 読めないプランは_表示できませんと出し_画面は壊れない() throws Exception {
        MyPlanView unreadable = new MyPlanView("AI提案確認中", false, List.of(), List.of(), List.of(), List.of(),
                false, UPDATED_AT);
        when(plannerPlanDetailService.findDetail(2L, 10L))
                .thenReturn(new PlannerPlanDetail(10L, "山田 花子", "AI提案確認中", UPDATED_AT, unreadable,
                        List.of()));

        mockMvc.perform(get(PATH).with(user(PLANNER)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("プランを表示できませんでした")))
                .andExpect(content().string(containsString("href=\"/planner/plans/10/chat\"")))
                .andExpect(content().string(not(containsString("プランの大枠"))));
    }

    @Test
    void 担当外や存在しないプランは_404になり_中身を出さない() throws Exception {
        doThrow(new PlanNotFoundException()).when(plannerPlanDetailService).findDetail(2L, 99L);

        mockMvc.perform(get(OTHER_PATH).with(user(PLANNER)))
                .andExpect(status().isNotFound())
                .andExpect(content().string(not(containsString("山田 花子"))));
    }

    @Test
    void かんたん質問の答えの欄に_6項目の答えを出し_好きな雰囲気の細かい好みは1件ずつ別の行にする() throws Exception {
        when(plannerPlanDetailService.findDetail(2L, 10L)).thenReturn(new PlannerPlanDetail(10L, "山田 花子",
                "AI提案確認中", UPDATED_AT, unreadableView(), List.of(
                        new HearingAnswerItemView("理想のカップル像", "ナチュラル（やさしい雰囲気）"),
                        new HearingAnswerItemView("好きな雰囲気", "「ナチュラル」と「モダン」が好きなようです",
                                List.of("なかでも「和」寄りです", "「和モダン」寄りです")),
                        new HearingAnswerItemView("希望日程", "2027-05-01"),
                        new HearingAnswerItemView("予算", "3,000,000円"),
                        new HearingAnswerItemView("決められないこと", "料理"),
                        new HearingAnswerItemView("こだわりたいこと", "写真・映像"))));

        mockMvc.perform(get(PATH).with(user(PLANNER)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("かんたん質問の答え")))
                .andExpect(content().string(containsString("理想のカップル像")))
                .andExpect(content().string(containsString("ナチュラル（やさしい雰囲気）")))
                .andExpect(content().string(containsString("好きな雰囲気")))
                .andExpect(content().string(containsString("「ナチュラル」と「モダン」が好きなようです")))
                .andExpect(content().string(containsString("<li class=\"plan-answers__detail\">なかでも「和」寄りです</li>")))
                .andExpect(content().string(containsString("<li class=\"plan-answers__detail\">「和モダン」寄りです</li>")))
                .andExpect(content().string(containsString("希望日程")))
                .andExpect(content().string(containsString("2027-05-01")))
                .andExpect(content().string(containsString("予算")))
                .andExpect(content().string(containsString("3,000,000円")))
                .andExpect(content().string(containsString("決められないこと")))
                .andExpect(content().string(containsString("料理")))
                .andExpect(content().string(containsString("こだわりたいこと")))
                .andExpect(content().string(containsString("写真・映像")))
                .andExpect(content().string(not(containsString("まだ答えていません"))));
    }

    @Test
    void 回答が無いときは_まだ答えていませんと出し_画面は壊れない() throws Exception {
        when(plannerPlanDetailService.findDetail(2L, 10L)).thenReturn(new PlannerPlanDetail(10L, "山田 花子",
                "AI提案確認中", UPDATED_AT, unreadableView(), List.of()));

        mockMvc.perform(get(PATH).with(user(PLANNER)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("かんたん質問の答え")))
                .andExpect(content().string(containsString("まだ答えていません")))
                .andExpect(content().string(containsString("href=\"/planner/plans/10/chat\"")));
    }

    @Test
    void 会話の欄に_深掘りと相談の印を出す() throws Exception {
        when(plannerPlanDetailService.findDetail(2L, 10L)).thenReturn(new PlannerPlanDetail(10L, "山田 花子",
                "AI提案確認中", UPDATED_AT, unreadableView(), List.of(), List.of(
                        new PlannerChatMessageView("AI", LocalDateTime.of(2026, 10, 1, 9, 0), "挙式の雰囲気は？", true),
                        new PlannerChatMessageView("お客様", LocalDateTime.of(2026, 10, 1, 9, 1), "（この質問は飛ばした）", true),
                        new PlannerChatMessageView("お客様", LocalDateTime.of(2026, 10, 1, 9, 2), "式場を探しています"))));

        mockMvc.perform(get(PATH).with(user(PLANNER)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("plan-history__mode--deepdive\">深掘り</span>")))
                .andExpect(content().string(containsString("plan-history__mode--question\">相談</span>")))
                .andExpect(content().string(containsString("（この質問は飛ばした）")));
    }

    @Test
    void 会話の欄に_発言を古い順にお客様とAIの表示名で出す() throws Exception {
        when(plannerPlanDetailService.findDetail(2L, 10L)).thenReturn(new PlannerPlanDetail(10L, "山田 花子",
                "AI提案確認中", UPDATED_AT, unreadableView(), List.of(), List.of(
                        new PlannerChatMessageView("お客様", LocalDateTime.of(2026, 10, 1, 9, 0), "式場を探しています"),
                        new PlannerChatMessageView("AI", LocalDateTime.of(2026, 10, 1, 9, 1), "ナチュラルな式場が合いそうです"))));

        mockMvc.perform(get(PATH).with(user(PLANNER)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("お客様と AI の会話")))
                .andExpect(content().string(containsString("2026/10/01 09:00")))
                .andExpect(content().string(containsString("式場を探しています")))
                .andExpect(content().string(containsString("ナチュラルな式場が合いそうです")))
                .andExpect(content().string(containsString("plan-history__speaker\">お客様</span>")))
                .andExpect(content().string(containsString("plan-history__speaker\">AI</span>")))
                .andExpect(content().string(not(containsString("会話はまだありません"))));
    }

    @Test
    void 会話が無いときは_会話はまだありませんと出す() throws Exception {
        when(plannerPlanDetailService.findDetail(2L, 10L)).thenReturn(new PlannerPlanDetail(10L, "山田 花子",
                "AI提案確認中", UPDATED_AT, unreadableView(), List.of(), List.of()));

        mockMvc.perform(get(PATH).with(user(PLANNER)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("お客様と AI の会話")))
                .andExpect(content().string(containsString("会話はまだありません")));
    }

    @Test
    void 会話の本文は_scriptを含んでも文字としてエスケープして出す() throws Exception {
        String malicious = "<script>alert('x')</script>こんにちは";
        when(plannerPlanDetailService.findDetail(2L, 10L)).thenReturn(new PlannerPlanDetail(10L, "山田 花子",
                "AI提案確認中", UPDATED_AT, unreadableView(), List.of(), List.of(
                        new PlannerChatMessageView("お客様", LocalDateTime.of(2026, 10, 1, 9, 0), malicious))));

        mockMvc.perform(get(PATH).with(user(PLANNER)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("&lt;script&gt;alert(&#39;x&#39;)&lt;/script&gt;こんにちは")))
                .andExpect(content().string(not(containsString("<script>alert"))));
    }

    @Test
    void 会話履歴mdは文字としてエスケープし改行を残して出す() throws Exception {
        String markdown = "# 履歴\n<script>alert('x')</script>\n2行目";
        when(plannerPlanDetailService.findDetail(2L, 10L)).thenReturn(new PlannerPlanDetail(10L, "山田 花子",
                "AI提案確認中", UPDATED_AT, unreadableView(), List.of(), List.of(), markdown));

        mockMvc.perform(get(PATH).with(user(PLANNER)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(
                        "<pre class=\"plan-conversation-log__content\"># 履歴\n&lt;script&gt;alert(&#39;x&#39;)&lt;/script&gt;\n2行目</pre>")))
                .andExpect(content().string(not(containsString("<script>alert"))));
    }

    /** 回答の欄のテスト用。大枠は出さない（読めない形）にして、欄だけを見る。 */
    private MyPlanView unreadableView() {
        return new MyPlanView("AI提案確認中", false, List.of(), List.of(), List.of(), List.of(), false, UPDATED_AT);
    }

    @Test
    void 見る画面は_準備中のプランだけ_プランを編集するボタンを枠で出す() throws Exception {
        String html = mockMvc.perform(get(PATH).with(user(PLANNER)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("href=\"/planner/plans/10/edit\"")))
                .andReturn().getResponse().getContentAsString();

        枠のボタンの文言を確かめる(html, "プランを編集する", 1);
    }

    @Test
    void 準備中以外のプランは_見る画面に_プランを編集するボタンを出さない() throws Exception {
        when(plannerPlanDetailService.findEdit(2L, 10L))
                .thenReturn(new PlanEditView(10L, false, "{}", "{}", "詳細"));

        mockMvc.perform(get(PATH).with(user(PLANNER)))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("プランを編集する"))))
                .andExpect(content().string(not(containsString("/planner/plans/10/edit"))));
    }

    // ---- ［お客様に提出する］（Issue #203） ----

    private static final String SUBMIT_PATH = "/planner/plans/10/submit";
    private static final String OTHER_SUBMIT_PATH = "/planner/plans/99/submit";

    @Test
    void 見る画面は_準備中のプランだけ_提出のフォームをCSRFの印つきで塗りのボタンで出す() throws Exception {
        String html = mockMvc.perform(get(PATH).with(user(PLANNER)).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("action=\"/planner/plans/10/submit\"")))
                .andExpect(content().string(containsString("name=\"_csrf\"")))
                .andReturn().getResponse().getContentAsString();

        Matcher button = Pattern.compile("<button\\b([^>]*)>お客様に提出する</button>").matcher(html);
        assertTrue(button.find(), "提出のボタンがある");
        assertTrue(button.group(1).contains("plan-button--primary"), "提出は塗りのボタン");
        // 提出すると編集できなくなるので、送る前に確認を出す
        assertTrue(html.contains("window.confirm("), "送る前に確認を出す");
    }

    @Test
    void 準備中以外のプランは_見る画面に_提出のフォームを出さない() throws Exception {
        when(plannerPlanDetailService.findEdit(2L, 10L))
                .thenReturn(new PlanEditView(10L, false, "{}", "{}", "詳細"));

        mockMvc.perform(get(PATH).with(user(PLANNER)))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("お客様に提出する"))))
                .andExpect(content().string(not(containsString("/planner/plans/10/submit"))));
    }

    @Test
    void 提出すると_見る画面に戻して提出しましたと出す() throws Exception {
        mockMvc.perform(post(SUBMIT_PATH).with(user(PLANNER)).with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl(PATH))
                .andExpect(flash().attribute("submitted", true));

        verify(plannerPlanDetailService).submit(2L, 10L);
    }

    @Test
    void 提出したあとの見る画面に_提出しましたと出す() throws Exception {
        mockMvc.perform(get(PATH).with(user(PLANNER)).flashAttr("submitted", true))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("お客様に提出しました")));
    }

    @Test
    void 準備中以外や二重に押したときは_何もせず見る画面に理由を出す() throws Exception {
        doThrow(new PlanEditException("担当プランナーが準備中のプランだけ提出できます"))
                .when(plannerPlanDetailService).submit(2L, 10L);

        mockMvc.perform(post(SUBMIT_PATH).with(user(PLANNER)).with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl(PATH))
                .andExpect(flash().attribute("errorMessage", "担当プランナーが準備中のプランだけ提出できます"))
                .andExpect(flash().attributeCount(1));
    }

    @Test
    void 担当外や存在しないプランの提出は_404になる() throws Exception {
        doThrow(new PlanNotFoundException()).when(plannerPlanDetailService).submit(2L, 99L);

        mockMvc.perform(post(OTHER_SUBMIT_PATH).with(user(PLANNER)).with(csrf()))
                .andExpect(status().isNotFound());
    }

    @Test
    void CSRFの印が無い提出は_403になり_提出しない() throws Exception {
        mockMvc.perform(post(SUBMIT_PATH).with(user(PLANNER)))
                .andExpect(status().isForbidden());

        verify(plannerPlanDetailService, never()).submit(any(), any());
    }

    @Test
    void 提出は_ログインと役割を守り_お客様と管理者は403で提出しない() throws Exception {
        mockMvc.perform(post(SUBMIT_PATH).with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/auth/login"));
        mockMvc.perform(post(SUBMIT_PATH).with(user(CUSTOMER)).with(csrf())).andExpect(status().isForbidden());
        mockMvc.perform(post(SUBMIT_PATH).with(user(ADMIN)).with(csrf())).andExpect(status().isForbidden());

        verify(plannerPlanDetailService, never()).submit(any(), any());
    }

    @Test
    void 見る画面には_入力欄も保存ボタンも出さない() throws Exception {
        mockMvc.perform(get(PATH).with(user(PLANNER)))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("name=\"aiDraft\""))))
                .andExpect(content().string(not(containsString("保存する"))));
    }

    @Test
    void 編集画面は_ログインと役割を守り_お客様と管理者は403になる() throws Exception {
        mockMvc.perform(get(EDIT_PATH))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/auth/login"));
        mockMvc.perform(get(EDIT_PATH).with(user(CUSTOMER))).andExpect(status().isForbidden());
        mockMvc.perform(get(EDIT_PATH).with(user(ADMIN))).andExpect(status().isForbidden());
        verify(plannerPlanDetailService, never()).findEdit(any(), any());
    }

    @Test
    void 編集画面は_準備中のプランの入力欄と保存ボタンを出す() throws Exception {
        when(plannerPlanDetailService.findEdit(2L, 10L))
                .thenReturn(new PlanEditView(10L, true, "{}", "{}", "詳細プランの文字"));

        mockMvc.perform(get(EDIT_PATH).with(user(PLANNER)))
                .andExpect(status().isOk())
                .andExpect(view().name("plan/planner-plan-edit"))
                .andExpect(model().attributeExists("detail", "form"))
                .andExpect(content().string(containsString("<h1 class=\"plan-title\">プランを編集する</h1>")))
                .andExpect(content().string(containsString("山田 花子")))
                .andExpect(content().string(containsString("AI提案確認中")))
                .andExpect(content().string(containsString("name=\"items[0].proposal\"")))
                .andExpect(content().string(containsString("name=\"items[10].reason\"")))
                .andExpect(content().string(containsString("name=\"important[0].item\"")))
                .andExpect(content().string(containsString("name=\"removable[0].reason\"")))
                .andExpect(content().string(containsString("name=\"removalOrder[0]\"")))
                .andExpect(content().string(containsString("name=\"plannerPlan\"")))
                .andExpect(content().string(containsString("詳細プランの文字")))
                .andExpect(content().string(containsString("保存する")))
                .andExpect(content().string(containsString("action=\"/planner/plans/10/edit\"")));
    }

    @Test
    void 編集画面は_保存されている大枠と要点を_項目ごとの欄に入れて出す() throws Exception {
        when(plannerPlanDetailService.findEdit(2L, 10L)).thenReturn(new PlanEditView(10L, true,
                draftJson.toDraftJson(draftWithAllItems()),
                draftJson.toValuesJson(new ValueSummary(List.of(new ValueSummary.Point("写真", "思い出を残したい")),
                        List.of(), List.of("引出物"))),
                "詳細"));

        mockMvc.perform(get(EDIT_PATH).with(user(PLANNER)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(">提案0</textarea>")))
                .andExpect(content().string(containsString(">理由10</textarea>")))
                .andExpect(content().string(containsString("value=\"写真\"")))
                .andExpect(content().string(containsString("value=\"思い出を残したい\"")))
                .andExpect(content().string(containsString("value=\"引出物\"")))
                .andExpect(content().string(not(containsString("保存されている大枠を読めなかった"))));
    }

    @Test
    void 保存されている大枠が読めないときは_空の欄で開き_読めなかったことを出す() throws Exception {
        mockMvc.perform(get(EDIT_PATH).with(user(PLANNER)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("保存されている大枠を読めなかったため、空の欄を出しています")))
                .andExpect(content().string(containsString("保存されている要点を読めなかったため、空の欄を出しています")));
    }

    @Test
    void 編集画面の保存フォームには_CSRFの印を入れる() throws Exception {
        mockMvc.perform(get(EDIT_PATH).with(user(PLANNER)).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("name=\"_csrf\"")));
    }

    @Test
    void 編集画面の保存は_塗りが1つ_プラン詳細に戻るは枠のボタンで出す() throws Exception {
        String html = mockMvc.perform(get(EDIT_PATH).with(user(PLANNER)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertEquals(1, html.split("plan-button--primary", -1).length - 1, "塗りのボタンの数");
        枠のボタンの文言を確かめる(html, "プラン詳細に戻る", 1);
    }

    @Test
    void 編集画面に_保存できなかった理由と入力した欄の中身を出す() throws Exception {
        PlanEditForm form = new PlanEditForm();
        ItemRow row = new ItemRow();
        row.setLabel("会場");
        row.setProposal("入力した提案");
        row.setReason("入力した理由");
        form.setItems(List.of(row));
        form.setPlannerPlan("入力した詳細");

        mockMvc.perform(get(EDIT_PATH).with(user(PLANNER))
                        .flashAttr("errorMessage", "理由の文です")
                        .flashAttr("form", form))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("理由の文です")))
                .andExpect(content().string(containsString(">入力した提案</textarea>")))
                .andExpect(content().string(containsString(">入力した理由</textarea>")))
                .andExpect(content().string(containsString("入力した詳細")));
    }

    @Test
    void 準備中以外のプランは_編集画面を開かず_見る画面に理由を出して戻す() throws Exception {
        when(plannerPlanDetailService.findEdit(2L, 10L))
                .thenReturn(new PlanEditView(10L, false, "{}", "{}", "詳細"));

        mockMvc.perform(get(EDIT_PATH).with(user(PLANNER)))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl(PATH))
                .andExpect(flash().attribute("errorMessage", NOT_EDITABLE_MESSAGE));
        verify(plannerPlanDetailService, never()).findDetail(any(), any());
    }

    @Test
    void 担当外や存在しないプランは_編集画面も404になる() throws Exception {
        doThrow(new PlanNotFoundException()).when(plannerPlanDetailService).findEdit(2L, 99L);

        mockMvc.perform(get(OTHER_EDIT_PATH).with(user(PLANNER)))
                .andExpect(status().isNotFound())
                .andExpect(content().string(not(containsString("山田 花子"))));
    }

    @Test
    void 担当プランナーの保存は_項目ごとの欄を今までの形のJSONにして渡し_見る画面に戻り_保存しましたを出す() throws Exception {
        ArgumentCaptor<PlanEditInput> captor = ArgumentCaptor.forClass(PlanEditInput.class);

        mockMvc.perform(全部の欄を送る(post(EDIT_PATH).with(csrf()).with(user(PLANNER))))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl(PATH))
                .andExpect(flash().attribute("saved", true));

        verify(plannerPlanDetailService).save(eq(2L), eq(10L), captor.capture());
        PlanEditInput saved = captor.getValue();
        assertTrue(saved.aiDraft().startsWith("{\"items\":[{\"key\":\"concept\",\"proposal\":\"提案0\",\"reason\":\"理由0\"},"));
        assertTrue(saved.aiDraft().contains("{\"key\":\"budget\",\"proposal\":\"提案10\",\"reason\":\"理由10\"}"));
        assertEquals("{\"important\":[{\"item\":\"写真\",\"reason\":\"思い出を残したい\"}],"
                + "\"removable\":[{\"item\":\"引出物\",\"reason\":\"\"}],\"removalOrder\":[\"引出物\"]}", saved.valueSummary());
        assertEquals("詳細", saved.plannerPlan());
        assertEquals(11, draftJson.readDraft(saved.aiDraft()).items().size());
        assertEquals(1, draftJson.readValues(saved.valueSummary()).important().size());
    }

    @Test
    void 入力の誤りは_何も保存せず_理由と入力した欄を付けて編集画面に戻す() throws Exception {
        MvcResult result = mockMvc.perform(全部の欄を送る(post(EDIT_PATH).with(csrf()).with(user(PLANNER)), 2))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl(EDIT_PATH))
                .andExpect(flash().attribute("errorMessage", "会場の提案を入力してください"))
                .andReturn();

        verify(plannerPlanDetailService, never()).save(any(), any(), any());
        PlanEditForm form = (PlanEditForm) result.getFlashMap().get("form");
        assertEquals("提案0", form.getItems().get(0).getProposal());
        assertEquals("コンセプト", form.getItems().get(0).getLabel());
        assertEquals("詳細", form.getPlannerPlan());
    }

    @Test
    void 保存のときに_サービスが上限などで断ったら_理由と入力した欄を付けて編集画面に戻す() throws Exception {
        doThrow(new PlanEditException("プランの大枠は10000文字以内で入力してください"))
                .when(plannerPlanDetailService).save(eq(2L), eq(10L), any(PlanEditInput.class));
        when(plannerPlanDetailService.findEdit(2L, 10L))
                .thenReturn(new PlanEditView(10L, true, "{}", "{}", ""));

        MvcResult result = mockMvc.perform(全部の欄を送る(post(EDIT_PATH).with(csrf()).with(user(PLANNER))))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl(EDIT_PATH))
                .andExpect(flash().attribute("errorMessage", "プランの大枠は10000文字以内で入力してください"))
                .andReturn();

        assertEquals("提案3", ((PlanEditForm) result.getFlashMap().get("form")).getItems().get(3).getProposal());
    }

    /** 11項目と要点と詳細プランを、画面の欄の名前どおりに送る（誤りの無い入力）。 */
    private static MockHttpServletRequestBuilder 全部の欄を送る(MockHttpServletRequestBuilder request) {
        return 全部の欄を送る(request, -1);
    }

    /** 同じ。blankIndex 番目の項目の提案だけ空で送る（-1 なら空にしない）。 */
    private static MockHttpServletRequestBuilder 全部の欄を送る(MockHttpServletRequestBuilder request, int blankIndex) {
        for (int i = 0; i < PlanItem.values().length; i++) {
            request.param("items[" + i + "].proposal", i == blankIndex ? "" : "提案" + i)
                    .param("items[" + i + "].reason", "理由" + i);
        }
        return request.param("important[0].item", "写真").param("important[0].reason", "思い出を残したい")
                .param("removable[0].item", "引出物").param("removable[0].reason", "")
                .param("removalOrder[0]", "引出物")
                .param("plannerPlan", "詳細");
    }

    /** 11項目の大枠（テスト用。各項目は「提案n」「理由n」）。 */
    private static PlanDraft draftWithAllItems() {
        List<PlanDraft.Item> items = new ArrayList<>();
        PlanItem[] all = PlanItem.values();
        for (int i = 0; i < all.length; i++) {
            items.add(new PlanDraft.Item(all[i], "提案" + i, "理由" + i));
        }
        return new PlanDraft(items);
    }

    @Test
    void 準備中以外のプランへの保存は_何も保存せず_見る画面に理由を出して戻す() throws Exception {
        when(plannerPlanDetailService.findEdit(2L, 10L))
                .thenReturn(new PlanEditView(10L, false, "古い大枠", "古い要点", "古い詳細"));

        mockMvc.perform(post(EDIT_PATH).with(csrf()).with(user(PLANNER))
                        .param("aiDraft", "大枠").param("valueSummary", "要点").param("plannerPlan", "詳細"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl(PATH))
                .andExpect(flash().attribute("errorMessage", NOT_EDITABLE_MESSAGE));
        verify(plannerPlanDetailService, never()).save(any(), any(), any());
    }

    @Test
    void 担当外や存在しないプランへの保存は_404になり_保存しない() throws Exception {
        doThrow(new PlanNotFoundException()).when(plannerPlanDetailService).findEdit(2L, 99L);

        mockMvc.perform(post(OTHER_EDIT_PATH).with(csrf()).with(user(PLANNER))
                        .param("aiDraft", "大枠").param("valueSummary", "要点").param("plannerPlan", "詳細"))
                .andExpect(status().isNotFound());
        verify(plannerPlanDetailService, never()).save(eq(2L), eq(99L), any(PlanEditInput.class));
    }

    @Test
    void お客様と管理者の保存は_403になり_保存しない() throws Exception {
        mockMvc.perform(post(EDIT_PATH).with(csrf()).with(user(CUSTOMER)).param("aiDraft", "大枠"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post(EDIT_PATH).with(csrf()).with(user(ADMIN)).param("aiDraft", "大枠"))
                .andExpect(status().isForbidden());
        verify(plannerPlanDetailService, never()).save(any(), any(), any());
    }

    @Test
    void ログインしていない保存は_ログイン画面へ送り_保存しない() throws Exception {
        mockMvc.perform(post(EDIT_PATH).with(csrf()).param("aiDraft", "大枠"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/auth/login"));
        verify(plannerPlanDetailService, never()).save(any(), any(), any());
    }

    @Test
    void CSRFの印の無い保存は_受け付けず_保存しない() throws Exception {
        mockMvc.perform(post(EDIT_PATH).with(user(PLANNER)).param("aiDraft", "大枠"))
                .andExpect(status().isForbidden());
        verify(plannerPlanDetailService, never()).save(any(), any(), any());
    }

    @Test
    void 保存しましたと_保存できなかった理由を_画面に出す() throws Exception {
        mockMvc.perform(get(PATH).with(user(PLANNER)).flashAttr("saved", true))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("保存しました")));
        mockMvc.perform(get(PATH).with(user(PLANNER)).flashAttr("errorMessage", "理由の文です"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("理由の文です")));
    }
}
