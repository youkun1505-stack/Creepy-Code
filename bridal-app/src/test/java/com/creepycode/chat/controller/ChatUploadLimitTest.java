package com.creepycode.chat.controller;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.never;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartHttpServletRequest;
import org.springframework.web.multipart.MultipartResolver;
import org.springframework.web.multipart.support.StandardServletMultipartResolver;

import jakarta.servlet.http.HttpServletRequest;

import com.creepycode.auth.entity.UserRole;
import com.creepycode.auth.service.LoginUser;
import com.creepycode.chat.service.ChatService;
import com.creepycode.common.config.SecurityConfig;

/**
 * チャットの送信で上限（10MB）を超えたファイルを受けたときのテスト。
 * 上限の超過は Controller に届く前（受け取りの段階）で起きるので、受け取りの段階で必ず超過させる偽物の
 * MultipartResolver を使い、実際の流れと同じ経路を通す（DeepDiveUploadLimitTest と同じ方法）。
 * 期待するのは、エラー画面（500）や 413 ではなく、同じチャット画面へ戻して理由を出すこと。
 */
@WebMvcTest({ ChatController.class, PlannerChatController.class })
@Import({ SecurityConfig.class, ChatUploadLimitResolver.class })
class ChatUploadLimitTest {

    private static final LoginUser CUSTOMER =
            new LoginUser(1L, "customer@example.com", null, "テスト 顧客", UserRole.CUSTOMER);
    private static final LoginUser PLANNER =
            new LoginUser(2L, "planner@example.com", null, "テスト プランナー", UserRole.PLANNER);

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ChatService chatService;

    @MockitoBean
    private UserDetailsService userDetailsService;

    @Test
    void 顧客の送信で上限を超えたら_チャットへ戻し_理由を出すために_error印を付ける() throws Exception {
        // 送る中身は空でよい（受け取りの段階で超過にするため）
        mockMvc.perform(post("/chat/messages")
                        .contentType(MediaType.MULTIPART_FORM_DATA)
                        .content(new byte[] { 1 })
                        .with(user(CUSTOMER)).with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/chat?error=file-too-large"));

        verify(chatService, never()).sendByCustomer(anyLong(), any(), any());
    }

    @Test
    void プランナーの送信で上限を超えたら_同じプランのチャットへ戻す() throws Exception {
        mockMvc.perform(post("/planner/plans/10/chat/messages")
                        .contentType(MediaType.MULTIPART_FORM_DATA)
                        .content(new byte[] { 1 })
                        .with(user(PLANNER)).with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/planner/plans/10/chat?error=file-too-large"));
    }

    @Test
    void チャットの送信以外で上限を超えたときは_チャットへ戻さず_今までどおりに任せる() throws Exception {
        // 送信の URL ではないので、チャットへの案内は付かない（既定の応答になる）
        mockMvc.perform(post("/chat/other")
                        .contentType(MediaType.MULTIPART_FORM_DATA)
                        .content(new byte[] { 1 })
                        .with(user(CUSTOMER)).with(csrf()))
                .andExpect(status().isPayloadTooLarge())
                .andExpect(content().string(not(containsString("error=file-too-large"))));
    }

    /** 受け取りの段階で、必ず上限超過にする MultipartResolver（既定の受け取りの代わり）。 */
    @TestConfiguration
    static class AlwaysTooLargeConfig {

        @Bean
        MultipartResolver multipartResolver() {
            return new StandardServletMultipartResolver() {
                @Override
                public MultipartHttpServletRequest resolveMultipart(HttpServletRequest request) {
                    throw new MaxUploadSizeExceededException(10L * 1024 * 1024);
                }
            };
        }
    }
}
