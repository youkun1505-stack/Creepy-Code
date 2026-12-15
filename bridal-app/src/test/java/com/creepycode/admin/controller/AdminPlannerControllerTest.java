package com.creepycode.admin.controller;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.creepycode.admin.dto.AdminPlannerDetail;
import com.creepycode.admin.dto.PlannerLoadRow;
import com.creepycode.admin.dto.PlannerOverview;
import com.creepycode.admin.dto.PlannerPlanRow;
import com.creepycode.admin.service.AdminPlannerService;
import com.creepycode.auth.entity.UserRole;
import com.creepycode.auth.service.LoginUser;
import com.creepycode.common.config.SecurityConfig;
import com.creepycode.plan.entity.PlanStatus;

/**
 * 管理者のプランナー管理（P-23）の Controller のテスト。DB は使わず、Service は偽物にする。
 */
@WebMvcTest(AdminPlannerController.class)
@Import(SecurityConfig.class)
class AdminPlannerControllerTest {

    private static final String PATH = "/admin/planners";
    private static final String DETAIL = "/admin/planners/5";
    private static final String DETAIL_MISSING = "/admin/planners/99";
    private static final long PLANNER_ID = 5L;
    private static final long MISSING_PLANNER_ID = 99L;
    private static final LoginUser ADMIN =
            new LoginUser(3L, "admin@example.com", null, "テスト 管理者", UserRole.ADMIN);
    private static final LoginUser PLANNER =
            new LoginUser(2L, "planner@example.com", null, "テスト プランナー", UserRole.PLANNER);

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AdminPlannerService adminPlannerService;

    @MockitoBean
    private UserDetailsService userDetailsService;

    @BeforeEach
    void setUp() {
        when(adminPlannerService.findOverview()).thenReturn(overviewWithOnePlanner());
    }

    @Test
    void ログインしていないとログイン画面へ送る() throws Exception {
        mockMvc.perform(get(PATH))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/auth/login"));
        verify(adminPlannerService, never()).findOverview();
    }

    @Test
    void プランナーは開けず_403になる() throws Exception {
        mockMvc.perform(get(PATH).with(user(PLANNER)))
                .andExpect(status().isForbidden());
        verify(adminPlannerService, never()).findOverview();
    }

    @Test
    void 管理者は開けて_一覧を画面に渡す() throws Exception {
        mockMvc.perform(get(PATH).with(user(ADMIN)))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/planners"))
                .andExpect(model().attribute("overview", overviewWithOnePlanner()));
        verify(adminPlannerService).findOverview();
    }

    @Test
    void 画面に_プランナーの名前と担当件数と状態ごとの件数を出す() throws Exception {
        mockMvc.perform(get(PATH).with(user(ADMIN)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("山田 太郎")))
                .andExpect(content().string(containsString("担当中（準備中＋お客様確認中）")))
                .andExpect(content().string(not(containsString("担当件数"))))
                .andExpect(content().string(containsString("担当プランナーが準備中")))
                .andExpect(content().string(containsString("合意済み")))
                .andExpect(content().string(not(containsString("プランナーはまだいません"))));
    }

    @Test
    void 画面に_プランナーアサイン中の件数と_一覧へのリンクを出す() throws Exception {
        mockMvc.perform(get(PATH).with(user(ADMIN)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("<strong>4</strong>")))
                .andExpect(content().string(containsString("href=\"/admin/plans/assigning\"")));
    }

    @Test
    void プランナーがいなければ_まだいませんと出す() throws Exception {
        when(adminPlannerService.findOverview()).thenReturn(
                new PlannerOverview(AdminPlannerService.STATUS_COLUMNS, List.of(), 0L));

        mockMvc.perform(get(PATH).with(user(ADMIN)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("プランナーはまだいません")))
                .andExpect(content().string(not(containsString("山田 太郎"))));
    }

    @Test
    void 一覧のプランナー名は_詳細へのリンクになる() throws Exception {
        mockMvc.perform(get(PATH).with(user(ADMIN)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("href=\"/admin/planners/5\"")));
    }

    @Test
    void 管理者は_プランナーの詳細を開いて_担当の一覧を画面に渡す() throws Exception {
        when(adminPlannerService.findDetail(PLANNER_ID)).thenReturn(Optional.of(detailWithOnePlan()));

        mockMvc.perform(get(DETAIL).with(user(ADMIN)))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/planner-detail"))
                .andExpect(model().attribute("detail", detailWithOnePlan()));
        verify(adminPlannerService).findDetail(PLANNER_ID);
    }

    @Test
    void 詳細の画面に_プランの番号とお客様と状態と_プラン詳細へのリンクを出す() throws Exception {
        when(adminPlannerService.findDetail(PLANNER_ID)).thenReturn(Optional.of(detailWithOnePlan()));

        mockMvc.perform(get(DETAIL).with(user(ADMIN)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("山田 太郎")))
                .andExpect(content().string(containsString("テスト 顧客")))
                .andExpect(content().string(containsString("プランナーの提案を確認中")))
                .andExpect(content().string(containsString("href=\"/admin/plans/10\"")))
                .andExpect(content().string(not(containsString("担当しているプランはまだありません"))));
    }

    @Test
    void 担当が0件なら_まだありませんと出す() throws Exception {
        when(adminPlannerService.findDetail(PLANNER_ID)).thenReturn(Optional.of(
                new AdminPlannerDetail("山田 太郎", AdminPlannerService.STATUS_COLUMNS, Map.of(), List.of())));

        mockMvc.perform(get(DETAIL).with(user(ADMIN)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("担当しているプランはまだありません")));
    }

    @Test
    void プランナーでない_削除済み_存在しない時は_一覧へ戻して知らせる() throws Exception {
        when(adminPlannerService.findDetail(MISSING_PLANNER_ID)).thenReturn(Optional.empty());

        mockMvc.perform(get(DETAIL_MISSING).with(user(ADMIN)))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/planners"))
                .andExpect(flash().attribute("flashError", "そのプランナーは見つかりませんでした。"));
    }

    private static AdminPlannerDetail detailWithOnePlan() {
        return new AdminPlannerDetail(
                "山田 太郎",
                AdminPlannerService.STATUS_COLUMNS,
                Map.of(PlanStatus.CUSTOMER_REVIEWING, 1),
                List.of(new PlannerPlanRow(10L, "テスト 顧客", PlanStatus.CUSTOMER_REVIEWING,
                        LocalDateTime.of(2026, 12, 1, 10, 0), LocalDateTime.of(2026, 11, 25, 9, 0))));
    }

    private static PlannerOverview overviewWithOnePlanner() {
        return new PlannerOverview(
                AdminPlannerService.STATUS_COLUMNS,
                List.of(new PlannerLoadRow(5L, "山田 太郎", 2,
                        Map.of(PlanStatus.PLANNER_PREPARING, 2, PlanStatus.AGREED, 1))),
                4L);
    }
}
