package com.creepycode.admin.controller;

import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.creepycode.admin.dto.AdminPlanDetail;
import com.creepycode.admin.dto.AssigningPlanRow;
import com.creepycode.admin.service.AdminPlanAssignService;
import com.creepycode.admin.service.AdminPlanDetailService;
import com.creepycode.auth.entity.UserRole;
import com.creepycode.auth.service.LoginUser;
import com.creepycode.common.config.SecurityConfig;
import com.creepycode.plan.dto.MyPlanView;

/**
 * 管理者用のプラン詳細（F-1・AdminPlanDetailController）の権限と画面の動きのテスト。
 *
 * /admin/plans/{planId} を、4つの立場（未ログイン・顧客・プランナー・管理者）で確かめる。
 * 未ログインはログイン画面へ送る。顧客とプランナーは 403 になり、Service は呼ばれない。
 * 管理者は、プランがあれば詳細を、無ければプランナー管理へ戻して知らせる。
 * /admin/plans/assigning（担当割り当ての一覧）は、このURLと取り違えず今までどおり開くことも確かめる。
 * DB は使わず、Service は偽物にする。
 */
@WebMvcTest({ AdminPlanDetailController.class, AdminPlanAssignController.class })
@Import(SecurityConfig.class)
class AdminPlanDetailControllerTest {

    private static final String DETAIL = "/admin/plans/10";
    private static final String DETAIL_MISSING = "/admin/plans/99";
    private static final String LIST = "/admin/plans/assigning";
    private static final long PLAN_ID = 10L;
    private static final long MISSING_PLAN_ID = 99L;

    private static final LoginUser CUSTOMER =
            new LoginUser(1L, "customer@example.com", null, "テスト 顧客", UserRole.CUSTOMER);
    private static final LoginUser PLANNER =
            new LoginUser(2L, "planner@example.com", null, "テスト プランナー", UserRole.PLANNER);
    private static final LoginUser ADMIN =
            new LoginUser(3L, "admin@example.com", null, "テスト 管理者", UserRole.ADMIN);

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AdminPlanDetailService adminPlanDetailService;

    @MockitoBean
    private AdminPlanAssignService adminPlanAssignService;

    @MockitoBean
    private UserDetailsService userDetailsService;

    @BeforeEach
    void setUp() {
        // 管理者が使えたことを確かめられるよう、Service に中身を返しておく（プランが無いときは空）
        when(adminPlanDetailService.findDetail(PLAN_ID)).thenReturn(Optional.of(new AdminPlanDetail(
                PLAN_ID, "AI提案確認中", new AdminPlanDetail.NamedRef(1L, "テスト 顧客", true),
                new AdminPlanDetail.NamedRef(null, "未定", false),
                LocalDateTime.of(2026, 11, 20, 9, 0), LocalDateTime.of(2026, 12, 1, 10, 0), null,
                new MyPlanView("AI提案確認中", true, List.of(), List.of(), List.of(), List.of(), false,
                        LocalDateTime.of(2026, 12, 1, 10, 0)),
                null, List.of(), List.of(), 0L)));
        when(adminPlanDetailService.findDetail(MISSING_PLAN_ID)).thenReturn(Optional.empty());
        when(adminPlanAssignService.findAssigningPlans()).thenReturn(List.of(
                new AssigningPlanRow(PLAN_ID, LocalDateTime.of(2026, 11, 30, 9, 0))));
    }

    @Test
    void ログインしていない人は_詳細へ行くとログイン画面へ送られ_Serviceは呼ばれない() throws Exception {
        mockMvc.perform(get(DETAIL))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/auth/login"));

        verifyNoInteractions(adminPlanDetailService);
    }

    @Test
    void 顧客は_詳細が403になり_Serviceは呼ばれない() throws Exception {
        mockMvc.perform(get(DETAIL).with(user(CUSTOMER))).andExpect(status().isForbidden());

        verify(adminPlanDetailService, never()).findDetail(anyLong());
    }

    @Test
    void プランナーは_詳細が403になり_Serviceは呼ばれない() throws Exception {
        mockMvc.perform(get(DETAIL).with(user(PLANNER))).andExpect(status().isForbidden());

        verify(adminPlanDetailService, never()).findDetail(anyLong());
    }

    @Test
    void 管理者は_プランがあれば詳細の画面を開く() throws Exception {
        mockMvc.perform(get(DETAIL).with(user(ADMIN)))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/plan-detail"))
                .andExpect(model().attributeExists("detail"));
    }

    @Test
    void 管理者で_プランが無いときは_プランナー管理へ戻して知らせる() throws Exception {
        mockMvc.perform(get(DETAIL_MISSING).with(user(ADMIN)))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/planners"))
                .andExpect(flash().attribute("flashError", "そのプランは見つかりませんでした。"));
    }

    @Test
    void 担当割り当ての一覧_plans_assigning_は今までどおり開く() throws Exception {
        mockMvc.perform(get(LIST).with(user(ADMIN)))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/plans-assigning"));
    }
}
