package com.creepycode.admin.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
import com.creepycode.admin.dto.AssigningPlanRow;
import com.creepycode.admin.dto.PlanAssignDetail;
import com.creepycode.admin.dto.PlannerOption;
import com.creepycode.admin.dto.PlannerOverview;
import com.creepycode.admin.service.AdminPlanAssignService;
import com.creepycode.admin.service.AdminPlanAssignService.AssignStatus;
import com.creepycode.admin.service.AdminPlannerService;
import com.creepycode.auth.entity.UserRole;
import com.creepycode.auth.service.LoginUser;
import com.creepycode.common.config.SecurityConfig;

/**
 * 管理者のプランナー管理（P-23・F-4）の権限のテスト。
 *
 * 次の4つの URL を、4つの立場（未ログイン・顧客・プランナー・管理者）で確かめる。
 * - /admin/planners
 * - /admin/plans/assigning
 * - /admin/plans/{id}/assign（GET と POST）
 *
 * 未ログインはログイン画面へ送る。顧客とプランナーは 403 になり、Service は呼ばれない。
 * 管理者は使える。POST は CSRF の値を付けて送る（CSRF が無いための 403 と取り違えないため）。
 * DB は使わず、Service は偽物にする。
 */
@WebMvcTest({ AdminPlannerController.class, AdminPlanAssignController.class })
@Import(SecurityConfig.class)
class AdminAccessControlTest {

    private static final String PLANNERS = "/admin/planners";
    private static final String LIST = "/admin/plans/assigning";
    private static final String ASSIGN = "/admin/plans/1/assign";
    private static final String PLANNER_DETAIL = "/admin/planners/2";
    private static final long PLAN_ID = 1L;
    private static final long PLANNER_ID = 2L;

    private static final LoginUser CUSTOMER =
            new LoginUser(1L, "customer@example.com", null, "テスト 顧客", UserRole.CUSTOMER);
    private static final LoginUser PLANNER =
            new LoginUser(2L, "planner@example.com", null, "テスト プランナー", UserRole.PLANNER);
    private static final LoginUser ADMIN =
            new LoginUser(3L, "admin@example.com", null, "テスト 管理者", UserRole.ADMIN);

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AdminPlannerService adminPlannerService;

    @MockitoBean
    private AdminPlanAssignService adminPlanAssignService;

    @MockitoBean
    private UserDetailsService userDetailsService;

    @BeforeEach
    void setUp() {
        // 管理者が使えたことを画面の表示で確かめられるよう、それぞれの Service に中身を返しておく
        when(adminPlannerService.findOverview())
                .thenReturn(new PlannerOverview(AdminPlannerService.STATUS_COLUMNS, List.of(), 0L));
        when(adminPlannerService.findDetail(PLANNER_ID)).thenReturn(Optional.of(new AdminPlannerDetail(
                "テスト プランナー", AdminPlannerService.STATUS_COLUMNS, Map.of(), List.of())));
        when(adminPlanAssignService.findAssigningPlans()).thenReturn(List.of(
                new AssigningPlanRow(PLAN_ID, LocalDateTime.of(2026, 11, 30, 9, 0))));
        when(adminPlanAssignService.findDetail(PLAN_ID)).thenReturn(Optional.of(
                new PlanAssignDetail(PLAN_ID, "担当プランナーを決めています", true, false, List.of(), null,
                        List.of(new PlannerOption(PLANNER_ID, "テスト プランナー", 2)), "テスト 顧客", List.of())));
        when(adminPlanAssignService.assign(anyLong(), anyLong())).thenReturn(AssignStatus.ASSIGNED);
    }

    @Test
    void ログインしていない人は_4つのURLすべてでログイン画面へ送られる() throws Exception {
        mockMvc.perform(get(PLANNERS))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/auth/login"));
        mockMvc.perform(get(LIST))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/auth/login"));
        mockMvc.perform(get(ASSIGN))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/auth/login"));
        mockMvc.perform(post(ASSIGN).with(csrf()).param("plannerId", "2"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/auth/login"));

        verifyNoInteractions(adminPlannerService, adminPlanAssignService);
    }

    @Test
    void 顧客は_4つのURLすべてで403になり_Serviceは呼ばれない() throws Exception {
        mockMvc.perform(get(PLANNERS).with(user(CUSTOMER))).andExpect(status().isForbidden());
        mockMvc.perform(get(LIST).with(user(CUSTOMER))).andExpect(status().isForbidden());
        mockMvc.perform(get(ASSIGN).with(user(CUSTOMER))).andExpect(status().isForbidden());
        mockMvc.perform(post(ASSIGN).with(user(CUSTOMER)).with(csrf()).param("plannerId", "2"))
                .andExpect(status().isForbidden());

        verify(adminPlannerService, never()).findOverview();
        verify(adminPlanAssignService, never()).findAssigningPlans();
        verify(adminPlanAssignService, never()).findDetail(anyLong());
        verify(adminPlanAssignService, never()).assign(anyLong(), any());
    }

    @Test
    void プランナーは_4つのURLすべてで403になり_Serviceは呼ばれない() throws Exception {
        mockMvc.perform(get(PLANNERS).with(user(PLANNER))).andExpect(status().isForbidden());
        mockMvc.perform(get(LIST).with(user(PLANNER))).andExpect(status().isForbidden());
        mockMvc.perform(get(ASSIGN).with(user(PLANNER))).andExpect(status().isForbidden());
        mockMvc.perform(post(ASSIGN).with(user(PLANNER)).with(csrf()).param("plannerId", "2"))
                .andExpect(status().isForbidden());

        verify(adminPlannerService, never()).findOverview();
        verify(adminPlanAssignService, never()).findAssigningPlans();
        verify(adminPlanAssignService, never()).findDetail(anyLong());
        verify(adminPlanAssignService, never()).assign(anyLong(), any());
    }

    @Test
    void 管理者は_4つのURLすべてで使える() throws Exception {
        mockMvc.perform(get(PLANNERS).with(user(ADMIN)))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/planners"));
        mockMvc.perform(get(LIST).with(user(ADMIN)))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/plans-assigning"));
        mockMvc.perform(get(ASSIGN).with(user(ADMIN)))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/plan-assign"));
        // POST は、割り当てが成功すると一覧へ戻す（権限で止められていないことの確かめ）
        mockMvc.perform(post(ASSIGN).with(user(ADMIN)).with(csrf()).param("plannerId", "2"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl(LIST));

        verify(adminPlannerService).findOverview();
        verify(adminPlanAssignService).findAssigningPlans();
        verify(adminPlanAssignService).findDetail(PLAN_ID);
        verify(adminPlanAssignService).assign(PLAN_ID, PLANNER_ID);
    }

    @Test
    void プランナー詳細_planners_id_は_未ログインならログイン画面へ送り_Serviceは呼ばれない() throws Exception {
        mockMvc.perform(get(PLANNER_DETAIL))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/auth/login"));

        verifyNoInteractions(adminPlannerService);
    }

    @Test
    void プランナー詳細_planners_id_は_顧客とプランナーは403になり_Serviceは呼ばれない() throws Exception {
        mockMvc.perform(get(PLANNER_DETAIL).with(user(CUSTOMER))).andExpect(status().isForbidden());
        mockMvc.perform(get(PLANNER_DETAIL).with(user(PLANNER))).andExpect(status().isForbidden());

        verify(adminPlannerService, never()).findDetail(anyLong());
    }

    @Test
    void プランナー詳細_planners_id_は_管理者なら開ける() throws Exception {
        mockMvc.perform(get(PLANNER_DETAIL).with(user(ADMIN)))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/planner-detail"));

        verify(adminPlannerService).findDetail(PLANNER_ID);
    }

    @Test
    void 管理者でもCSRFの値がないPOSTは403になり_割り当てのServiceは呼ばれない() throws Exception {
        // CSRF の値を付けないで送る。権限の判定の前に CSRF で止まり、割り当ては行われない
        mockMvc.perform(post(ASSIGN).with(user(ADMIN)).param("plannerId", "2"))
                .andExpect(status().isForbidden());

        verify(adminPlanAssignService, never()).assign(anyLong(), any());
    }
}
