package com.creepycode.plan.controller;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.creepycode.auth.entity.UserRole;
import com.creepycode.auth.service.LoginUser;
import com.creepycode.common.config.SecurityConfig;
import com.creepycode.plan.dto.PlannerPlanRow;
import com.creepycode.plan.service.PlannerDashboardService;

/**
 * プランナーダッシュボード（P-15）の Controller のテスト。DB は使わず、Service は偽物にする。
 */
@WebMvcTest(PlannerDashboardController.class)
@Import(SecurityConfig.class)
class PlannerDashboardControllerTest {

    private static final String PATH = "/planner/dashboard";
    /** a 要素の（開始タグの属性部分, 文言）を取り出す。文言は要素の中身が文字だけのものに使う。 */
    private static final Pattern ANCHOR = Pattern.compile("<a\\b([^>]*)>([^<]*)</a>");
    private static final Pattern CLASS_ATTRIBUTE = Pattern.compile("class=\"([^\"]*)\"");
    private static final LoginUser CUSTOMER =
            new LoginUser(1L, "customer@example.com", null, "テスト 顧客", UserRole.CUSTOMER);
    private static final LoginUser PLANNER =
            new LoginUser(2L, "planner@example.com", null, "テスト プランナー", UserRole.PLANNER);
    private static final LoginUser ADMIN =
            new LoginUser(3L, "admin@example.com", null, "テスト 管理者", UserRole.ADMIN);

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private PlannerDashboardService plannerDashboardService;

    @MockitoBean
    private UserDetailsService userDetailsService;

    @BeforeEach
    void setUp() {
        when(plannerDashboardService.findPlans(2L)).thenReturn(List.of(
                new PlannerPlanRow(10L, "山田 花子", "AI提案確認中", LocalDateTime.of(2026, 10, 30, 10, 0), false),
                new PlannerPlanRow(11L, "佐藤 健", "プラン作成中", LocalDateTime.of(2026, 10, 1, 9, 30), false)));
    }

    @Test
    void ログインしていないとログイン画面へ送る() throws Exception {
        mockMvc.perform(get(PATH))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/auth/login"));
        verify(plannerDashboardService, never()).findPlans(any());
    }

    @Test
    void お客様は開けず_403になる() throws Exception {
        mockMvc.perform(get(PATH).with(user(CUSTOMER)))
                .andExpect(status().isForbidden());
        verify(plannerDashboardService, never()).findPlans(any());
    }

    @Test
    void 管理者は開けず_403になる() throws Exception {
        mockMvc.perform(get(PATH).with(user(ADMIN)))
                .andExpect(status().isForbidden());
        verify(plannerDashboardService, never()).findPlans(any());
    }

    @Test
    void プランナーは開けて_担当の一覧を画面に渡す() throws Exception {
        mockMvc.perform(get(PATH).with(user(PLANNER)))
                .andExpect(status().isOk())
                .andExpect(view().name("plan/planner-dashboard"))
                .andExpect(model().attribute("plans", List.of(
                        new PlannerPlanRow(10L, "山田 花子", "AI提案確認中", LocalDateTime.of(2026, 10, 30, 10, 0), false),
                        new PlannerPlanRow(11L, "佐藤 健", "プラン作成中", LocalDateTime.of(2026, 10, 1, 9, 30), false))));
        verify(plannerDashboardService).findPlans(2L);
    }

    @Test
    void 一覧にお客様の名前とステータスと更新日時を出す() throws Exception {
        mockMvc.perform(get(PATH).with(user(PLANNER)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("お客様の名前")))
                .andExpect(content().string(containsString("ステータス")))
                .andExpect(content().string(containsString("更新日時")))
                .andExpect(content().string(containsString("山田 花子")))
                .andExpect(content().string(containsString("AI提案確認中")))
                .andExpect(content().string(containsString("2026/10/30 10:00")))
                .andExpect(content().string(containsString("佐藤 健")))
                .andExpect(content().string(not(containsString("担当のプランはまだありません"))));
    }

    @Test
    void 一覧の各行から_そのプランのチャットへ移るリンクを出す() throws Exception {
        mockMvc.perform(get(PATH).with(user(PLANNER)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("チャット")))
                .andExpect(content().string(containsString("href=\"/planner/plans/10/chat\"")))
                .andExpect(content().string(containsString("href=\"/planner/plans/11/chat\"")));
    }

    @Test
    void 一覧の各行から_プラン詳細へ移るリンクを出す() throws Exception {
        mockMvc.perform(get(PATH).with(user(PLANNER)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("href=\"/planner/plans/10\"")))
                .andExpect(content().string(containsString("href=\"/planner/plans/11\"")));
    }

    @Test
    void 一覧の2つのリンクは_どちらも枠のボタンで出す() throws Exception {
        String html = mockMvc.perform(get(PATH).with(user(PLANNER)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        枠のボタンの文言を確かめる(html, "プラン詳細を見る", 2);
        枠のボタンの文言を確かめる(html, "チャットを開く", 2);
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
    void 担当のプランが無ければ_まだありませんと出す() throws Exception {
        when(plannerDashboardService.findPlans(2L)).thenReturn(List.of());

        mockMvc.perform(get(PATH).with(user(PLANNER)))
                .andExpect(status().isOk())
                .andExpect(view().name("plan/planner-dashboard"))
                .andExpect(content().string(containsString("担当のプランはまだありません")))
                .andExpect(content().string(not(containsString("山田 花子"))));
    }

    @Test
    void 担当のプランは表ではなく_1プラン1枚のカードで出す() throws Exception {
        mockMvc.perform(get(PATH).with(user(PLANNER)))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("<table"))))
                .andExpect(content().string(containsString("plan-dashboard__cards")))
                .andExpect(content().string(containsString("<li class=\"plan-dashboard__card\"")));
    }

    @Test
    void 新着の目印があるカードには_新着と出し_ないカードには出さない() throws Exception {
        when(plannerDashboardService.findPlans(2L)).thenReturn(List.of(
                new PlannerPlanRow(10L, "山田 花子", "AI提案確認中", LocalDateTime.of(2026, 10, 30, 10, 0), true),
                new PlannerPlanRow(11L, "佐藤 健", "プラン作成中", LocalDateTime.of(2026, 10, 1, 9, 30), false)));

        String html = mockMvc.perform(get(PATH).with(user(PLANNER)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        // 先頭（カードより前）を除き、カードごとに分けて確かめる
        String[] cards = html.split("<li class=\"plan-dashboard__card\"");
        assertEquals(3, cards.length, "カードの数");
        assertTrue(cards[1].contains("山田 花子"), "1枚目は山田 花子のカード");
        assertTrue(cards[1].contains("新着"), "目印ありのカードに新着が出る");
        assertTrue(cards[2].contains("佐藤 健"), "2枚目は佐藤 健のカード");
        assertFalse(cards[2].contains("新着"), "目印なしのカードに新着は出ない");
    }
}
