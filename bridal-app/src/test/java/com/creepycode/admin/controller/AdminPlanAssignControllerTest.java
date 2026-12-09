package com.creepycode.admin.controller;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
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

import com.creepycode.admin.dto.AssigningPlanRow;
import com.creepycode.admin.dto.PlanAssignDetail;
import com.creepycode.admin.dto.PlannerOption;
import com.creepycode.admin.service.AdminPlanAssignService;
import com.creepycode.admin.service.AdminPlanAssignService.AssignStatus;
import com.creepycode.auth.entity.UserRole;
import com.creepycode.auth.service.LoginUser;
import com.creepycode.common.config.SecurityConfig;
import com.creepycode.hearing.dto.HearingAnswerItemView;

/**
 * 管理者の担当割り当て（P-23・F-3）の Controller のテスト。DB は使わず、Service は偽物にする。
 */
@WebMvcTest(AdminPlanAssignController.class)
@Import(SecurityConfig.class)
class AdminPlanAssignControllerTest {

    private static final String LIST = "/admin/plans/assigning";
    private static final String ASSIGN = "/admin/plans/1/assign";
    private static final LoginUser ADMIN =
            new LoginUser(3L, "admin@example.com", null, "テスト 管理者", UserRole.ADMIN);

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AdminPlanAssignService adminPlanAssignService;

    @MockitoBean
    private UserDetailsService userDetailsService;

    @BeforeEach
    void setUp() {
        when(adminPlanAssignService.findAssigningPlans()).thenReturn(List.of(
                new AssigningPlanRow(1L, LocalDateTime.of(2026, 11, 30, 9, 0), "テスト 顧客")));
        when(adminPlanAssignService.findDetail(1L)).thenReturn(Optional.of(detail()));
    }

    @Test
    void 一覧は_プランナーアサイン中のプランを出す() throws Exception {
        mockMvc.perform(get(LIST).with(user(ADMIN)))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/plans-assigning"))
                .andExpect(content().string(containsString("/admin/plans/1/assign")));
    }

    @Test
    void 一覧は_お客様の名前と_プラン詳細を見るリンクを出す() throws Exception {
        mockMvc.perform(get(LIST).with(user(ADMIN)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("テスト 顧客")))
                .andExpect(content().string(containsString("href=\"/admin/plans/1\"")))
                .andExpect(content().string(containsString("プラン詳細を見る")));
    }

    @Test
    void 詳細は_プランナーのプルダウンを担当件数つきで出す() throws Exception {
        mockMvc.perform(get(ASSIGN).with(user(ADMIN)))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/plan-assign"))
                .andExpect(content().string(containsString("テスト プランナー（担当 2 件）")))
                .andExpect(content().string(containsString("name=\"plannerId\"")));
    }

    @Test
    void 詳細は_お客様の名前とかんたん質問の答えとプラン詳細へのリンクを出す() throws Exception {
        mockMvc.perform(get(ASSIGN).with(user(ADMIN)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("テスト 顧客")))
                .andExpect(content().string(containsString("理想のカップル像")))
                .andExpect(content().string(containsString("穏やか")))
                .andExpect(content().string(containsString("href=\"/admin/plans/1\"")));
    }

    @Test
    void 詳細は_プランナーごとの担当プランへのリンクを出す() throws Exception {
        mockMvc.perform(get(ASSIGN).with(user(ADMIN)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("href=\"/admin/planners/2\"")));
    }

    @Test
    void 詳細で_プランが無ければ一覧へ戻して知らせる() throws Exception {
        when(adminPlanAssignService.findDetail(1L)).thenReturn(Optional.empty());

        mockMvc.perform(get(ASSIGN).with(user(ADMIN)))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl(LIST))
                .andExpect(flash().attributeExists("flashError"));
    }

    @Test
    void 割り当てに成功したら_一覧へ戻して完了の知らせを出す() throws Exception {
        when(adminPlanAssignService.assign(1L, 2L)).thenReturn(AssignStatus.ASSIGNED);

        mockMvc.perform(post(ASSIGN).with(user(ADMIN)).with(csrf()).param("plannerId", "2"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl(LIST))
                .andExpect(flash().attribute("flashMessage", AdminPlanAssignController.MESSAGE_ASSIGNED));
        verify(adminPlanAssignService).assign(1L, 2L);
    }

    @Test
    void 状態が違うときは_割り当てず_同じ画面で理由を出す() throws Exception {
        when(adminPlanAssignService.assign(1L, 2L)).thenReturn(AssignStatus.NOT_ASSIGNING);

        mockMvc.perform(post(ASSIGN).with(user(ADMIN)).with(csrf()).param("plannerId", "2"))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/plan-assign"))
                .andExpect(model().attribute("assignError", AdminPlanAssignController.MESSAGE_NOT_ASSIGNING))
                .andExpect(content().string(containsString("ではないので、割り当てませんでした")));
    }

    @Test
    void プランナーでない人を選んだときは_割り当てず_同じ画面で理由を出す() throws Exception {
        when(adminPlanAssignService.assign(1L, 9L)).thenReturn(AssignStatus.PLANNER_NOT_FOUND);

        mockMvc.perform(post(ASSIGN).with(user(ADMIN)).with(csrf()).param("plannerId", "9"))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/plan-assign"))
                .andExpect(content().string(containsString("担当プランナーではないので")));
    }

    @Test
    void プランが無いときは_一覧へ戻して知らせる() throws Exception {
        when(adminPlanAssignService.assign(1L, 2L)).thenReturn(AssignStatus.PLAN_NOT_FOUND);

        mockMvc.perform(post(ASSIGN).with(user(ADMIN)).with(csrf()).param("plannerId", "2"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("flashError", AdminPlanAssignController.MESSAGE_PLAN_NOT_FOUND));
    }

    @Test
    void プランナーが選ばれていないときも_割り当てずに同じ画面で理由を出す() throws Exception {
        when(adminPlanAssignService.assign(anyLong(), any())).thenReturn(AssignStatus.PLANNER_NOT_FOUND);

        mockMvc.perform(post(ASSIGN).with(user(ADMIN)).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/plan-assign"));
    }

    private static PlanAssignDetail detail() {
        return new PlanAssignDetail(1L, "担当プランナーを決めています", true, false, List.of(), null,
                List.of(new PlannerOption(2L, "テスト プランナー", 2)), "テスト 顧客",
                List.of(new HearingAnswerItemView("理想のカップル像", "穏やか")));
    }
}
