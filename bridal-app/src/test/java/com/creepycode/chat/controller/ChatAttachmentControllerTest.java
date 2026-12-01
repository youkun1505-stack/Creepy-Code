package com.creepycode.chat.controller;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.creepycode.auth.entity.UserRole;
import com.creepycode.auth.service.LoginUser;
import com.creepycode.chat.dto.ChatAttachment;
import com.creepycode.chat.dto.ChatFileDownload;
import com.creepycode.chat.dto.ChatScreen;
import com.creepycode.chat.dto.PlannerChatScreen;
import com.creepycode.chat.service.ChatFileNotFoundException;
import com.creepycode.chat.service.ChatInputException;
import com.creepycode.chat.service.ChatPlanNotFoundException;
import com.creepycode.chat.service.ChatService;
import com.creepycode.common.config.SecurityConfig;
import com.creepycode.common.storage.StoredFileType;

/**
 * 添付ファイル（F-4）の Controller のテスト。DB は使わず、Service は偽物にする。
 * 表示（Content-Type・nosniff・inline と attachment）、404、役割ごとの拒否、添付つきの送信を確かめる。
 */
@WebMvcTest({ ChatController.class, PlannerChatController.class })
@Import({ SecurityConfig.class, ChatUploadLimitResolver.class })
class ChatAttachmentControllerTest {

    private static final LoginUser CUSTOMER =
            new LoginUser(1L, "customer@example.com", null, "テスト 顧客", UserRole.CUSTOMER);
    private static final LoginUser PLANNER =
            new LoginUser(2L, "planner@example.com", null, "テスト プランナー", UserRole.PLANNER);
    private static final byte[] PNG = { (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00 };
    // %PDF-1
    private static final byte[] PDF = { 0x25, 0x50, 0x44, 0x46, 0x2D, 0x31 };
    private static final String CUSTOMER_FILE = "/chat/files/7";
    private static final String PLANNER_FILE = "/planner/plans/10/chat/files/7";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ChatService chatService;

    @MockitoBean
    private UserDetailsService userDetailsService;

    @TempDir
    Path tempDir;

    @BeforeEach
    void setUp() {
        when(chatService.findScreenForCustomer(1L)).thenReturn(new ChatScreen(true, List.of()));
        when(chatService.findScreenForPlanner(2L, 10L)).thenReturn(new PlannerChatScreen("山田 花子", List.of()));
    }

    /** 中身を一時フォルダに書いて、その場所を指すダウンロード情報を作る。 */
    private ChatFileDownload download(String fileName, StoredFileType type, byte[] data) throws Exception {
        Path file = tempDir.resolve(fileName);
        Files.write(file, data);
        return new ChatFileDownload(fileName, type, file);
    }

    // ---- 画像・PDF の返し方 ----

    @Test
    void 顧客の画像は_画像の種類とnosniffを付け_inlineで返す() throws Exception {
        when(chatService.findFileForCustomer(1L, 7L))
                .thenReturn(download("写真 テスト.png", StoredFileType.PNG, PNG));

        mockMvc.perform(get(CUSTOMER_FILE).with(user(CUSTOMER)))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_TYPE, "image/png"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, containsString("inline")))
                // 日本語の名前は UTF-8 で正しく付く（RFC 5987 の形）
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION,
                        containsString("filename*=UTF-8''%E5%86%99%E7%9C%9F")));
    }

    @Test
    void 顧客のPDFは_PDFの種類で_attachmentとして返す() throws Exception {
        when(chatService.findFileForCustomer(1L, 7L))
                .thenReturn(download("資料.pdf", StoredFileType.PDF, PDF));

        mockMvc.perform(get(CUSTOMER_FILE).with(user(CUSTOMER)))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_TYPE, "application/pdf"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, containsString("attachment")));
    }

    @Test
    void 顧客の添付が見つからないときは_404を返す() throws Exception {
        when(chatService.findFileForCustomer(1L, 7L)).thenThrow(new ChatFileNotFoundException());

        mockMvc.perform(get(CUSTOMER_FILE).with(user(CUSTOMER)))
                .andExpect(status().isNotFound());
    }

    @Test
    void プランナーは_顧客の添付のURLを開けず_403になる() throws Exception {
        mockMvc.perform(get(CUSTOMER_FILE).with(user(PLANNER)))
                .andExpect(status().isForbidden());
    }

    @Test
    void 担当プランの添付は_プランナーが受け取れ_担当外は404になる() throws Exception {
        when(chatService.findFileForPlanner(2L, 10L, 7L))
                .thenReturn(download("写真.png", StoredFileType.PNG, PNG));
        when(chatService.findFileForPlanner(2L, 11L, 7L)).thenThrow(new ChatPlanNotFoundException());

        mockMvc.perform(get(PLANNER_FILE).with(user(PLANNER)))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Content-Type-Options", "nosniff"));
        mockMvc.perform(get("/planner/plans/11/chat/files/7").with(user(PLANNER)))
                .andExpect(status().isNotFound());
    }

    @Test
    void 顧客はプランナーの添付のURLを開けず_403になる() throws Exception {
        mockMvc.perform(get(PLANNER_FILE).with(user(CUSTOMER)))
                .andExpect(status().isForbidden());
    }

    // ---- 添付つきの送信 ----

    @Test
    void 顧客の送信は_添付を受け取って_チャットへ戻す() throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "写真.png", "image/png", PNG);

        mockMvc.perform(multipart("/chat/messages").file(file).param("content", "見てください")
                        .with(user(CUSTOMER)).with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/chat"));

        ArgumentCaptor<ChatAttachment> captor = ArgumentCaptor.forClass(ChatAttachment.class);
        verify(chatService).sendByCustomer(eq(1L), eq("見てください"), captor.capture());
        assertAttachment(captor.getValue(), "写真.png", PNG.length);
    }

    @Test
    void 添付を選ばない欄は_添付なしとして送る() throws Exception {
        MockMultipartFile empty = new MockMultipartFile("file", "", "application/octet-stream", new byte[0]);

        mockMvc.perform(multipart("/chat/messages").file(empty).param("content", "文だけ")
                        .with(user(CUSTOMER)).with(csrf()))
                .andExpect(redirectedUrl("/chat"));

        verify(chatService).sendByCustomer(1L, "文だけ", null);
    }

    @Test
    void 添付の誤りは_理由を画面に返して_チャットへ戻す() throws Exception {
        doThrow(new ChatInputException("添付できるのは PNG・JPEG・PDF のファイルだけです。"))
                .when(chatService).sendByCustomer(eq(1L), any(), any());
        MockMultipartFile file = new MockMultipartFile("file", "a.txt", "text/plain", PNG);

        mockMvc.perform(multipart("/chat/messages").file(file).param("content", "送ります")
                        .with(user(CUSTOMER)).with(csrf()))
                .andExpect(redirectedUrl("/chat"))
                .andExpect(flash().attribute("errorMessage", "添付できるのは PNG・JPEG・PDF のファイルだけです。"))
                .andExpect(flash().attribute("draft", "送ります"));
    }

    @Test
    void 戻ったチャットは_上限超えの案内を出す() throws Exception {
        mockMvc.perform(get("/chat").param("error", "file-too-large").with(user(CUSTOMER)))
                .andExpect(status().isOk())
                .andExpect(model().attribute("errorMessage", "添付ファイルは10MB以下にしてください。"));
    }

    @Test
    void プランナーの送信も_添付を受け取って_同じチャットへ戻す() throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "資料.pdf", "application/pdf", PDF);

        mockMvc.perform(multipart("/planner/plans/10/chat/messages").file(file).param("content", "資料です")
                        .with(user(PLANNER)).with(csrf()))
                .andExpect(redirectedUrl("/planner/plans/10/chat"));

        ArgumentCaptor<ChatAttachment> captor = ArgumentCaptor.forClass(ChatAttachment.class);
        verify(chatService).sendByPlanner(eq(2L), eq(10L), eq("資料です"), captor.capture());
        assertAttachment(captor.getValue(), "資料.pdf", PDF.length);
    }

    /** 受け取った添付の名前と中身を確かめる（パスが付いていれば名前だけにする）。 */
    private static void assertAttachment(ChatAttachment attachment, String fileName, int size) {
        org.assertj.core.api.Assertions.assertThat(attachment.fileName()).isEqualTo(fileName);
        org.assertj.core.api.Assertions.assertThat(attachment.data()).hasSize(size);
    }
}
