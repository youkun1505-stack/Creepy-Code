package com.creepycode.plan.controller;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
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
import org.springframework.http.MediaType;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.creepycode.auth.entity.UserRole;
import com.creepycode.auth.service.LoginUser;
import com.creepycode.common.ai.ChatTurn;
import com.creepycode.common.config.SecurityConfig;
import com.creepycode.common.exception.AiException;
import com.creepycode.hearing.service.AiChatService;
import com.creepycode.plan.dto.MyPlanView;
import com.creepycode.plan.dto.PlannerPlanDetail;
import com.creepycode.plan.service.PlanNotFoundException;
import com.creepycode.plan.service.PlannerAiChatService;
import com.creepycode.plan.service.PlannerPlanDetailService;

/**
 * プランナー向けの AI チャット（P-17）の Controller のテスト。DB は使わず、Service は偽物にする（AI も呼ばない）。
 */
@WebMvcTest(PlannerAiChatController.class)
@Import(SecurityConfig.class)
class PlannerAiChatControllerTest {

    private static final String PAGE = "/planner/plans/10/ai";
    private static final String MESSAGES = "/planner/plans/10/ai/messages";
    private static final String OTHER_PAGE = "/planner/plans/99/ai";
    private static final String OTHER_MESSAGES = "/planner/plans/99/ai/messages";
    private static final LoginUser PLANNER =
            new LoginUser(2L, "planner@example.com", null, "テスト プランナー", UserRole.PLANNER);
    private static final LoginUser CUSTOMER =
            new LoginUser(1L, "customer@example.com", null, "テスト 顧客", UserRole.CUSTOMER);
    private static final LoginUser ADMIN =
            new LoginUser(3L, "admin@example.com", null, "テスト 管理者", UserRole.ADMIN);
    private static final LocalDateTime UPDATED_AT = LocalDateTime.of(2026, 10, 30, 10, 0);
    private static final String JSON_SENT = "{\"content\":\"次の提案は？\",\"history\":"
            + "[{\"role\":\"USER\",\"content\":\"前の発言\"},{\"role\":\"AI\",\"content\":\"前の返事\"}]}";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private PlannerPlanDetailService plannerPlanDetailService;

    @MockitoBean
    private PlannerAiChatService plannerAiChatService;

    @MockitoBean
    private UserDetailsService userDetailsService;

    @BeforeEach
    void setUp() {
        MyPlanView draft = new MyPlanView("AI提案確認中", false, List.of(), List.of(), List.of(), List.of(),
                false, UPDATED_AT);
        when(plannerPlanDetailService.findDetail(2L, 10L))
                .thenReturn(new PlannerPlanDetail(10L, "山田 花子", "AI提案確認中", UPDATED_AT, draft, List.of()));
    }

    @Test
    void ログインしていないとログイン画面へ送り_AIは呼ばない() throws Exception {
        mockMvc.perform(get(PAGE))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/auth/login"));
        verify(plannerAiChatService, never()).sendMessage(any(), any(), any(), any());
    }

    @Test
    void お客様と管理者は開けず_送信もできず_403になる() throws Exception {
        mockMvc.perform(get(PAGE).with(user(CUSTOMER))).andExpect(status().isForbidden());
        mockMvc.perform(get(PAGE).with(user(ADMIN))).andExpect(status().isForbidden());
        mockMvc.perform(post(MESSAGES).with(user(CUSTOMER)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(JSON_SENT))
                .andExpect(status().isForbidden());
        mockMvc.perform(post(MESSAGES).with(user(ADMIN)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(JSON_SENT))
                .andExpect(status().isForbidden());
        verify(plannerAiChatService, never()).sendMessage(any(), any(), any(), any());
    }

    @Test
    void 担当プランナーは開けて_顧客名と状態と注意書きを出す() throws Exception {
        mockMvc.perform(get(PAGE).with(user(PLANNER)))
                .andExpect(status().isOk())
                .andExpect(view().name("plan/planner-ai-chat"))
                .andExpect(model().attributeExists("detail"))
                .andExpect(content().string(containsString("山田 花子")))
                .andExpect(content().string(containsString("AI提案確認中")))
                .andExpect(content().string(containsString("OpenAI に送られます")))
                .andExpect(content().string(containsString("data-send-url=\"/planner/plans/10/ai/messages\"")));
        verify(plannerPlanDetailService).findDetail(2L, 10L);
    }

    @Test
    void 発言を送るとAIの返事をJSONで返し_それまでの会話を渡す() throws Exception {
        when(plannerAiChatService.sendMessage(eq(2L), eq(10L), eq("次の提案は？"), any()))
                .thenReturn("次は会場の雰囲気を考えてみましょう。");

        mockMvc.perform(post(MESSAGES).with(user(PLANNER)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(JSON_SENT))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ok").value(true))
                .andExpect(jsonPath("$.reply").value("次は会場の雰囲気を考えてみましょう。"));

        verify(plannerAiChatService).sendMessage(2L, 10L, "次の提案は？", List.of(
                new ChatTurn("USER", "前の発言"), new ChatTurn("AI", "前の返事")));
    }

    @Test
    void 担当外や存在しないプランは_画面も送信も404になり_AIは呼ばない() throws Exception {
        doThrow(new PlanNotFoundException()).when(plannerPlanDetailService).findDetail(2L, 99L);
        doThrow(new PlanNotFoundException()).when(plannerAiChatService)
                .sendMessage(eq(2L), eq(99L), anyString(), any());

        mockMvc.perform(get(OTHER_PAGE).with(user(PLANNER)))
                .andExpect(status().isNotFound())
                .andExpect(content().string(not(containsString("山田 花子"))));
        mockMvc.perform(post(OTHER_MESSAGES).with(user(PLANNER)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(JSON_SENT))
                .andExpect(status().isNotFound());
    }

    @Test
    void CSRFの確かめがないと送れず_AIは呼ばない() throws Exception {
        mockMvc.perform(post(MESSAGES).with(user(PLANNER))
                        .contentType(MediaType.APPLICATION_JSON).content(JSON_SENT))
                .andExpect(status().isForbidden());
        verify(plannerAiChatService, never()).sendMessage(any(), any(), any(), any());
    }

    @Test
    void 入力の誤りは_400と理由を返す() throws Exception {
        when(plannerAiChatService.sendMessage(eq(2L), eq(10L), anyString(), any()))
                .thenThrow(new IllegalArgumentException("発言を入力してください。"));

        mockMvc.perform(post(MESSAGES).with(user(PLANNER)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"  \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.ok").value(false))
                .andExpect(jsonPath("$.message").value("発言を入力してください。"));
    }

    @Test
    void AIの失敗は_502と案内を返し_例外の中身は出さない() throws Exception {
        when(plannerAiChatService.sendMessage(eq(2L), eq(10L), anyString(), any()))
                .thenThrow(new AiException("内部の詳しい原因"));

        mockMvc.perform(post(MESSAGES).with(user(PLANNER)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(JSON_SENT))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.ok").value(false))
                .andExpect(jsonPath("$.message").value("AI の返事を作れませんでした。もう一度お試しください。"))
                .andExpect(content().string(not(containsString("内部の詳しい原因"))));
    }

    @Test
    void 入力欄の上限は_P10と同じ1000字() throws Exception {
        mockMvc.perform(get(PAGE).with(user(PLANNER)))
                .andExpect(status().isOk())
                .andExpect(model().attribute("maxChatLength", AiChatService.MAX_LENGTH));
    }
}
