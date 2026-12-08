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
        when(repository.findByPlanId(PLAN_ID)).thenReturn(Optional.empty());
        ConversationLogService service = new ConversationLogService(repository, tempDir.toString());

        service.record(USER_ID, PLAN_ID, new PlanMaterial("確定情報", "会話ログ"),
                draft(), values());

        Path file = tempDir.resolve("conversation-logs/user-1/plan-5.md");
        String markdown = Files.readString(file, StandardCharsets.UTF_8);
        assertThat(markdown).contains("# 会話履歴（プラン 5）")
                .contains("# 作成（")
                .contains("確定情報")
                .contains("会話ログ");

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
        ConversationLog existing = new ConversationLog();
        existing.setUserId(USER_ID);
        existing.setPlanId(PLAN_ID);
        existing.setFileUrl("conversation-logs/user-1/plan-5.md");
        existing.setFileName("plan-5.md");
        when(repository.findByPlanId(PLAN_ID)).thenReturn(Optional.of(existing));

        ConversationLogService service = new ConversationLogService(repository, tempDir.toString());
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
                .contains("新しい会話");
        verify(repository).save(existing);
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
}
