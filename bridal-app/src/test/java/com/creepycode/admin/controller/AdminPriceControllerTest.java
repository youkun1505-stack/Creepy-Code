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

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.creepycode.admin.dto.AdminPriceRow;
import com.creepycode.admin.service.AdminPriceService;
import com.creepycode.auth.entity.UserRole;
import com.creepycode.auth.service.LoginUser;
import com.creepycode.common.config.SecurityConfig;

/**
 * 料金ダッシュボード（P-24）の一覧の守りと表示のテスト（基本設計書 8-1）。
 * 管理者だけが開けること、顧客・プランナーは開けないこと、ログインしていない人はログイン画面へ送られることを確かめる。DB は使わない。
 */
@WebMvcTest(AdminPriceController.class)
@Import(SecurityConfig.class)
class AdminPriceControllerTest {

    private static final LoginUser ADMIN =
            new LoginUser(3L, "admin@example.com", null, "テスト 管理者", UserRole.ADMIN);
    private static final LoginUser CUSTOMER =
            new LoginUser(1L, "customer@example.com", null, "テスト 顧客", UserRole.CUSTOMER);
    private static final LoginUser PLANNER =
            new LoginUser(2L, "planner@example.com", null, "テスト プランナー", UserRole.PLANNER);

    @Autowired
    private MockMvc mockMvc;

    // 一覧の中身は Service から取る。ここでは DB を使わないので、偽物を返す
    @MockitoBean
    private AdminPriceService adminPriceService;

    // SecurityConfig の認証の部品が使う。ここでは DB を使わないので、差し替えておく
    @MockitoBean
    private UserDetailsService userDetailsService;

    @BeforeEach
    void 一覧の偽物を用意する() {
        when(adminPriceService.listActivePrices()).thenReturn(List.of(
                new AdminPriceRow(1L, "テスト用の衣装", "衣装", 150000, "固定", "説明のテスト文"),
                new AdminPriceRow(2L, "テスト用の会場", "会場", 80000, "変動", null)));
    }

    @Test
    void 管理者は料金の一覧を開ける() throws Exception {
        mockMvc.perform(get("/admin/prices").with(user(ADMIN)))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/prices"))
                .andExpect(content().string(containsString("料金ダッシュボード")));
    }

    @Test
    void 一覧に_アイテム名_カテゴリ_基本価格_固定変動_説明が出る() throws Exception {
        mockMvc.perform(get("/admin/prices").with(user(ADMIN)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("テスト用の衣装")))
                .andExpect(content().string(containsString("衣装")))
                .andExpect(content().string(containsString("150,000")))
                .andExpect(content().string(containsString("固定")))
                .andExpect(content().string(containsString("説明のテスト文")))
                .andExpect(content().string(containsString("テスト用の会場")))
                .andExpect(content().string(containsString("変動")));
    }

    @Test
    void 画面に渡る_prices_は_Service_の一覧そのもの() throws Exception {
        mockMvc.perform(get("/admin/prices").with(user(ADMIN)))
                .andExpect(status().isOk())
                .andExpect(model().attribute("prices", List.of(
                        new AdminPriceRow(1L, "テスト用の衣装", "衣装", 150000, "固定", "説明のテスト文"),
                        new AdminPriceRow(2L, "テスト用の会場", "会場", 80000, "変動", null))));
    }

    @Test
    void 料金アイテムが無いときは_まだありません_と出る() throws Exception {
        when(adminPriceService.listActivePrices()).thenReturn(List.of());
        mockMvc.perform(get("/admin/prices").with(user(ADMIN)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("料金マスタのアイテムはまだありません")))
                .andExpect(content().string(not(containsString("<table"))));
    }

    @Test
    void 顧客とプランナーは料金の一覧を開けない() throws Exception {
        mockMvc.perform(get("/admin/prices").with(user(CUSTOMER)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/admin/prices").with(user(PLANNER)))
                .andExpect(status().isForbidden());
    }

    @Test
    void ログインしていない人は_ログイン画面へ送られる() throws Exception {
        mockMvc.perform(get("/admin/prices"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/auth/login"));
    }
}
