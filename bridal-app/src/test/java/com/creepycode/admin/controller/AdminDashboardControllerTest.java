package com.creepycode.admin.controller;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import static org.mockito.Mockito.when;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.creepycode.admin.dto.AdminDashboardSummary;
import com.creepycode.admin.service.AdminDashboardService;
import com.creepycode.auth.entity.UserRole;
import com.creepycode.auth.service.LoginUser;
import com.creepycode.common.config.SecurityConfig;

/**
 * 管理者ダッシュボード（P-18）の守りと表示のテスト（基本設計書 8-1）。
 * 管理者だけが開けること、顧客・プランナーは開けないこと、ログインしていない人はログイン画面へ送られることを確かめる。DB は使わない。
 */
@WebMvcTest(AdminDashboardController.class)
@Import(SecurityConfig.class)
class AdminDashboardControllerTest {

    private static final LoginUser ADMIN =
            new LoginUser(3L, "admin@example.com", null, "テスト 管理者", UserRole.ADMIN);
    private static final LoginUser CUSTOMER =
            new LoginUser(1L, "customer@example.com", null, "テスト 顧客", UserRole.CUSTOMER);
    private static final LoginUser PLANNER =
            new LoginUser(2L, "planner@example.com", null, "テスト プランナー", UserRole.PLANNER);

    @Autowired
    private MockMvc mockMvc;

    // 画面に出す4つの数字は Service から取る。ここでは DB を使わないので、偽物を返す
    @MockitoBean
    private AdminDashboardService adminDashboardService;

    @BeforeEach
    void 数字の偽物を用意する() {
        when(adminDashboardService.summarize())
                .thenReturn(new AdminDashboardSummary(12L, 3L, 40L, "4.3点"));
    }

    // SecurityConfig の認証の部品が使う。ここでは DB を使わないので、差し替えておく
    @MockitoBean
    private UserDetailsService userDetailsService;

    @Test
    void 管理者はダッシュボードを開ける() throws Exception {
        mockMvc.perform(get("/admin/dashboard").with(user(ADMIN)))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/dashboard"))
                .andExpect(content().string(containsString("管理者ダッシュボード")));
    }

    @Test
    void 顧客とプランナーはダッシュボードを開けない() throws Exception {
        mockMvc.perform(get("/admin/dashboard").with(user(CUSTOMER)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/admin/dashboard").with(user(PLANNER)))
                .andExpect(status().isForbidden());
    }

    @Test
    void ログインしていない人は_ログイン画面へ送られる() throws Exception {
        mockMvc.perform(get("/admin/dashboard"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/auth/login"));
    }

    @Test
    void 画面に渡る_summary_には偽の4つの数字が入る() throws Exception {
        mockMvc.perform(get("/admin/dashboard").with(user(ADMIN)))
                .andExpect(status().isOk())
                .andExpect(model().attribute("summary",
                        new AdminDashboardSummary(12L, 3L, 40L, "4.3点")));
    }

    @Test
    void 本文に4つの数字が出る() throws Exception {
        mockMvc.perform(get("/admin/dashboard").with(user(ADMIN)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("<strong>12</strong>")))
                .andExpect(content().string(containsString("<strong>3</strong>")))
                .andExpect(content().string(containsString("<strong>40</strong>")))
                .andExpect(content().string(containsString("<strong>4.3点</strong>")));
    }

    @Test
    void プランナー管理_P23_は_planners_へのリンクになる() throws Exception {
        mockMvc.perform(get("/admin/dashboard").with(user(ADMIN)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("href=\"/admin/planners\"")))
                .andExpect(content().string(containsString("プランナー管理を開く</a>")))
                .andExpect(content().string(not(containsString("adminNoteP23"))));
    }

    @Test
    void プランナー品質_P20_は_準備中ではなく_quality_へのリンクになる() throws Exception {
        mockMvc.perform(get("/admin/dashboard").with(user(ADMIN)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("href=\"/admin/quality\"")))
                .andExpect(content().string(containsString("プランナー品質ダッシュボードを開く</a>")))
                .andExpect(content().string(not(containsString("adminNoteP20"))))
                .andExpect(content().string(not(containsString("準備中です"))));
    }

    @Test
    void 料金ダッシュボードの行から_料金の一覧へ移れる() throws Exception {
        mockMvc.perform(get("/admin/dashboard").with(user(ADMIN)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("href=\"/admin/prices\"")));
    }

    @Test
    void 評価が無いときは_満足度に_まだありません_と出る() throws Exception {
        when(adminDashboardService.summarize())
                .thenReturn(new AdminDashboardSummary(12L, 3L, 40L, "まだありません"));
        mockMvc.perform(get("/admin/dashboard").with(user(ADMIN)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("<strong>まだありません</strong>")));
    }
}
