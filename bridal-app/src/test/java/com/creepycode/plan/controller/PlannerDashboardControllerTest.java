package com.creepycode.plan.controller;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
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
import java.util.List;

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
                new PlannerPlanRow(10L, "山田 花子", "AI提案確認中", LocalDateTime.of(2026, 10, 30, 10, 0)),
                new PlannerPlanRow(11L, "佐藤 健", "プラン作成中", LocalDateTime.of(2026, 10, 1, 9, 30))));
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
                        new PlannerPlanRow(10L, "山田 花子", "AI提案確認中", LocalDateTime.of(2026, 10, 30, 10, 0)),
                        new PlannerPlanRow(11L, "佐藤 健", "プラン作成中", LocalDateTime.of(2026, 10, 1, 9, 30)))));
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
}
