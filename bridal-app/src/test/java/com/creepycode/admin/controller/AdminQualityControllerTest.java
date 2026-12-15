package com.creepycode.admin.controller;

import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.creepycode.admin.dto.AdminQualityRow;
import com.creepycode.admin.service.AdminQualityService;
import com.creepycode.auth.entity.UserRole;
import com.creepycode.auth.service.LoginUser;
import com.creepycode.common.config.SecurityConfig;

/**
 * 管理者のプランナー品質ダッシュボード（P-20・F-2）の画面と権限のテスト。
 * GET /admin/quality を、4つの立場（未ログイン・顧客・プランナー・管理者）で確かめる。
 * 未ログインはログイン画面へ送り、顧客とプランナーは 403 になって Service は呼ばれない。
 * 管理者は 200 で、一覧の値が画面に出る。DB は使わず、Service は偽物にする。
 */
@WebMvcTest(AdminQualityController.class)
@Import(SecurityConfig.class)
class AdminQualityControllerTest {

    private static final String QUALITY = "/admin/quality";

    private static final LoginUser CUSTOMER =
            new LoginUser(1L, "customer@example.com", null, "テスト 顧客", UserRole.CUSTOMER);
    private static final LoginUser PLANNER =
            new LoginUser(2L, "planner@example.com", null, "テスト プランナー", UserRole.PLANNER);
    private static final LoginUser ADMIN =
            new LoginUser(3L, "admin@example.com", null, "テスト 管理者", UserRole.ADMIN);

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AdminQualityService adminQualityService;

    @MockitoBean
    private UserDetailsService userDetailsService;

    @BeforeEach
    void 一覧の偽物を用意する() {
        when(adminQualityService.findRows()).thenReturn(List.of(
                new AdminQualityRow(2L, "山本 太郎", 3, "4.3点", "12件"),
                new AdminQualityRow(5L, "佐藤 花子", 0, "まだありません", "まだありません")));
    }

    @Test
    void 管理者は_200で_一覧の値が画面に出る() throws Exception {
        mockMvc.perform(get(QUALITY).with(user(ADMIN)))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/quality"))
                .andExpect(content().string(containsString("山本 太郎")))
                .andExpect(content().string(containsString("4.3点")))
                .andExpect(content().string(containsString("12件")))
                .andExpect(content().string(containsString("佐藤 花子")))
                .andExpect(content().string(containsString("まだありません")));

        verify(adminQualityService).findRows();
    }

    @Test
    void プランナーが0人のときは_その旨の文が出る() throws Exception {
        when(adminQualityService.findRows()).thenReturn(List.of());

        mockMvc.perform(get(QUALITY).with(user(ADMIN)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("プランナーはまだいません")));
    }

    @Test
    void 顧客は403になり_Serviceは呼ばれない() throws Exception {
        mockMvc.perform(get(QUALITY).with(user(CUSTOMER)))
                .andExpect(status().isForbidden());

        verify(adminQualityService, never()).findRows();
    }

    @Test
    void プランナーは403になり_Serviceは呼ばれない() throws Exception {
        mockMvc.perform(get(QUALITY).with(user(PLANNER)))
                .andExpect(status().isForbidden());

        verify(adminQualityService, never()).findRows();
    }

    @Test
    void 未ログインはログイン画面へ送られ_Serviceは呼ばれない() throws Exception {
        mockMvc.perform(get(QUALITY))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/auth/login"));

        verifyNoInteractions(adminQualityService);
    }
}
