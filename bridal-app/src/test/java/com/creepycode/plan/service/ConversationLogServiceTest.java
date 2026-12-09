package com.creepycode.plan.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;

import com.creepycode.hearing.entity.AiChatMessage;
import com.creepycode.hearing.repository.AiChatMessageRepository;
import com.creepycode.plan.entity.ConversationLog;
import com.creepycode.plan.repository.ConversationLogRepository;

class ConversationLogServiceTest {

    private static final Long USER_ID = 1L;
    private static final Long PLAN_ID = 5L;

    @TempDir
    Path tempDir;

    @Test
    void 初回はMarkdownを作りCONVERSATION_LOGSに保存する() throws Exception {
        ConversationLogRepository repository = mock(ConversationLogRepository.class);
        AiChatMessageRepository chatRepository = mock(AiChatMessageRepository.class);
        when(repository.findByPlanId(PLAN_ID)).thenReturn(Optional.empty());
        when(chatRepository.findByUserIdOrderByCreatedAtAscMessageIdAsc(USER_ID)).thenReturn(List.of(
                message(AiChatMessage.ROLE_USER, "式場はいつ決める？",
                        java.time.LocalDateTime.of(2026, 10, 1, 9, 0)),
                message(AiChatMessage.ROLE_AI, "半年ほど前がおすすめです",
                        java.time.LocalDateTime.of(2026, 10, 1, 9, 1))));
        ConversationLogService service = new ConversationLogService(repository, chatRepository, tempDir.toString());

        service.record(USER_ID, PLAN_ID, new PlanMaterial("確定情報", "会話ログ"),
                draft(), values());

        Path file = tempDir.resolve("conversation-logs/user-1/plan-5.md");
        String markdown = Files.readString(file, StandardCharsets.UTF_8);
        assertThat(markdown).contains("# 会話履歴（プラン 5）")
                .contains("# 作成（")
                .contains("確定情報")
                .contains("2026-10-01 09:00 お客様：式場はいつ決める？")
                .contains("2026-10-01 09:01 AI：半年ほど前がおすすめです");

        ArgumentCaptor<ConversationLog> captor = ArgumentCaptor.forClass(ConversationLog.class);
        verify(repository).save(captor.capture());
        ConversationLog saved = captor.getValue();
        assertThat(saved.getUserId()).isEqualTo(USER_ID);
        assertThat(saved.getPlanId()).isEqualTo(PLAN_ID);
        assertThat(saved.getFileUrl()).isEqualTo("conversation-logs/user-1/plan-5.md");
        assertThat(saved.getFileName()).isEqualTo("plan-5.md");
        assertThat(saved.getCreatedAt()).isNotNull();
        assertThat(saved.getUpdatedAt()).isNotNull();
    }

    @Test
    void 作り直しは既存ファイルの末尾に区切り付きで追記する() throws Exception {
        ConversationLogRepository repository = mock(ConversationLogRepository.class);
        AiChatMessageRepository chatRepository = mock(AiChatMessageRepository.class);
        ConversationLog existing = new ConversationLog();
        existing.setUserId(USER_ID);
        existing.setPlanId(PLAN_ID);
        existing.setFileUrl("conversation-logs/user-1/plan-5.md");
        existing.setFileName("plan-5.md");
        existing.setUpdatedAt(java.time.LocalDateTime.of(2026, 10, 1, 9, 0));
        when(repository.findByPlanId(PLAN_ID)).thenReturn(Optional.of(existing));
        when(chatRepository.findByUserIdOrderByCreatedAtAscMessageIdAsc(USER_ID)).thenReturn(List.of(
                message(AiChatMessage.ROLE_USER, "古い発言",
                        java.time.LocalDateTime.of(2026, 10, 1, 8, 59)),
                message(AiChatMessage.ROLE_USER, "新しい発言",
                        java.time.LocalDateTime.of(2026, 10, 1, 9, 1))));

        ConversationLogService service = new ConversationLogService(repository, chatRepository, tempDir.toString());
        Path file = tempDir.resolve("conversation-logs/user-1/plan-5.md");
        Files.createDirectories(file.getParent());
        Files.writeString(file, "# 会話履歴（プラン 5）\n\n最初の記録", StandardCharsets.UTF_8);

        service.record(USER_ID, PLAN_ID, new PlanMaterial("確定情報", "新しい会話"),
                draft(), values());

        String markdown = Files.readString(file, StandardCharsets.UTF_8);
        assertThat(markdown).startsWith("# 会話履歴（プラン 5）")
                .contains("最初の記録")
                .contains("\n---\n")
                .contains("# 作り直し（")
                .contains("新しい発言")
                .doesNotContain("古い発言");
        verify(repository).save(existing);
    }

    @Test
    void 記録が無いときはまだ会話履歴が無いと返す() {
        ConversationLogRepository repository = mock(ConversationLogRepository.class);
        AiChatMessageRepository chatRepository = mock(AiChatMessageRepository.class);
        when(repository.findByPlanId(PLAN_ID)).thenReturn(Optional.empty());

        ConversationLogService service = new ConversationLogService(repository, chatRepository, tempDir.toString());

        assertThat(service.readContent(PLAN_ID)).isEqualTo(ConversationLogService.NOT_RECORDED);
    }

    @Test
    void 別PCでファイルが無いときはこのPCには無いと返す() throws Exception {
        ConversationLogRepository repository = mock(ConversationLogRepository.class);
        AiChatMessageRepository chatRepository = mock(AiChatMessageRepository.class);
        ConversationLog existing = new ConversationLog();
        existing.setFileUrl("conversation-logs/user-1/plan-5.md");
        when(repository.findByPlanId(PLAN_ID)).thenReturn(Optional.of(existing));

        ConversationLogService service = new ConversationLogService(repository, chatRepository, tempDir.toString());

        assertThat(service.readContent(PLAN_ID)).isEqualTo(ConversationLogService.NOT_ON_THIS_PC);
    }

    @Test
    void 保存先フォルダの外を指すFILE_URLは読まない() {
        ConversationLogRepository repository = mock(ConversationLogRepository.class);
        AiChatMessageRepository chatRepository = mock(AiChatMessageRepository.class);
        ConversationLog existing = new ConversationLog();
        existing.setFileUrl("../outside.md");
        when(repository.findByPlanId(PLAN_ID)).thenReturn(Optional.of(existing));

        ConversationLogService service = new ConversationLogService(repository, chatRepository, tempDir.toString());

        assertThat(service.readContent(PLAN_ID)).isEqualTo(ConversationLogService.NOT_ON_THIS_PC);
    }

    @Test
    void DBには記録があるがこのPCにファイルが無ければ全会話を作り直す() throws Exception {
        ConversationLogRepository repository = mock(ConversationLogRepository.class);
        AiChatMessageRepository chatRepository = mock(AiChatMessageRepository.class);
        ConversationLog existing = new ConversationLog();
        existing.setUserId(USER_ID);
        existing.setPlanId(PLAN_ID);
        existing.setFileUrl("conversation-logs/user-1/plan-5.md");
        existing.setUpdatedAt(java.time.LocalDateTime.of(2026, 10, 1, 9, 0));
        when(repository.findByPlanId(PLAN_ID)).thenReturn(Optional.of(existing));
        when(chatRepository.findByUserIdOrderByCreatedAtAscMessageIdAsc(USER_ID)).thenReturn(List.of(
                message(AiChatMessage.ROLE_USER, "古い発言",
                        java.time.LocalDateTime.of(2026, 10, 1, 8, 59)),
                message(AiChatMessage.ROLE_AI, "古い返事",
                        java.time.LocalDateTime.of(2026, 10, 1, 9, 0))));

        ConversationLogService service = new ConversationLogService(repository, chatRepository, tempDir.toString());
        service.record(USER_ID, PLAN_ID, new PlanMaterial("確定情報", "会話ログ"),
                draft(), values());

        String markdown = Files.readString(
                tempDir.resolve("conversation-logs/user-1/plan-5.md"), StandardCharsets.UTF_8);
        assertThat(markdown).contains("（この PC にファイルが無かったため")
                .contains("古い発言")
                .contains("古い返事");
    }

    private PlanDraft draft() {
        PlanItem item = PlanItem.values()[0];
        return new PlanDraft(List.of(new PlanDraft.Item(item, "提案", "理由")));
    }

    private ValueSummary values() {
        return new ValueSummary(
                List.of(new ValueSummary.Point("自然な雰囲気", "家族がリラックスできる")),
                List.of(),
                List.of());
    }

    private AiChatMessage message(String role, String content, java.time.LocalDateTime createdAt) {
        AiChatMessage message = new AiChatMessage();
        message.setRole(role);
        message.setContent(content);
        message.setCreatedAt(createdAt);
        return message;
    }
}
