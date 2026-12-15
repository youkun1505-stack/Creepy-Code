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

import com.creepycode.common.storage.FileStorageService;
import com.creepycode.hearing.entity.AiChatMessage;
import com.creepycode.hearing.repository.AiChatMessageRepository;
import com.creepycode.hearing.service.AiChatService;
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
        ConversationLogService service = newService(repository, chatRepository);

        service.record(USER_ID, PLAN_ID, new PlanMaterial("確定情報", "会話ログ"),
                draft(), values());

        Path file = tempDir.resolve("conversation-logs/user-1/plan-5.md");
        String markdown = Files.readString(file, StandardCharsets.UTF_8);
        assertThat(markdown).contains("# 会話履歴（プラン 5）")
                .contains("# 作成（")
                .contains("確定情報")
                .doesNotContain("会話ログ")
                .contains("2026-10-01 09:00 お客様：\n```\n式場はいつ決める？\n```")
                .contains("2026-10-01 09:01 AI：\n```\n半年ほど前がおすすめです\n```");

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
    void 二十発言を超える会話も原文の改行とバッククォートを保って記録する() throws Exception {
        ConversationLogRepository repository = mock(ConversationLogRepository.class);
        AiChatMessageRepository chatRepository = mock(AiChatMessageRepository.class);
        when(repository.findByPlanId(PLAN_ID)).thenReturn(Optional.empty());
        List<AiChatMessage> messages = java.util.stream.IntStream.range(0, 25)
                .mapToObj(index -> message(AiChatMessage.ROLE_USER,
                        index == 24 ? "原文の1行目\n原文の2行目\n``` code ```" : "発言" + index,
                        java.time.LocalDateTime.of(2026, 10, 1, 9, 0).plusMinutes(index)))
                .toList();
        when(chatRepository.findByUserIdOrderByCreatedAtAscMessageIdAsc(USER_ID)).thenReturn(messages);

        serviceRecord(repository, chatRepository);

        String markdown = Files.readString(
                tempDir.resolve("conversation-logs/user-1/plan-5.md"), StandardCharsets.UTF_8);
        assertThat(markdown).contains("発言0").contains("発言23")
                .contains("- 2026-10-01 09:24 お客様：\n````\n原文の1行目\n原文の2行目\n``` code ```\n````");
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

        ConversationLogService service = newService(repository, chatRepository);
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

        ConversationLogService service = newService(repository, chatRepository);

        assertThat(service.readContent(PLAN_ID)).isEqualTo(ConversationLogService.NOT_RECORDED);
    }

    @Test
    void 別PCでファイルが無いときはこのPCには無いと返す() throws Exception {
        ConversationLogRepository repository = mock(ConversationLogRepository.class);
        AiChatMessageRepository chatRepository = mock(AiChatMessageRepository.class);
        ConversationLog existing = new ConversationLog();
        existing.setFileUrl("conversation-logs/user-1/plan-5.md");
        when(repository.findByPlanId(PLAN_ID)).thenReturn(Optional.of(existing));

        ConversationLogService service = newService(repository, chatRepository);

        assertThat(service.readContent(PLAN_ID)).isEqualTo(ConversationLogService.NOT_ON_THIS_PC);
    }

    @Test
    void 保存先フォルダの外を指すFILE_URLは読まない() throws Exception {
        ConversationLogRepository repository = mock(ConversationLogRepository.class);
        AiChatMessageRepository chatRepository = mock(AiChatMessageRepository.class);
        ConversationLog existing = new ConversationLog();
        existing.setFileUrl("../outside.md");
        when(repository.findByPlanId(PLAN_ID)).thenReturn(Optional.of(existing));
        Files.writeString(tempDir.resolve("outside.md"), "外部ファイルの内容", StandardCharsets.UTF_8);

        ConversationLogService service = newService(repository, chatRepository);

        assertThat(service.readContent(PLAN_ID)).isEqualTo(ConversationLogService.NOT_ON_THIS_PC);
    }

    @Test
    void 保存先内のMarkdownを読み込める() throws Exception {
        ConversationLogRepository repository = mock(ConversationLogRepository.class);
        AiChatMessageRepository chatRepository = mock(AiChatMessageRepository.class);
        ConversationLog existing = new ConversationLog();
        existing.setFileUrl("conversation-logs/user-1/plan-5.md");
        when(repository.findByPlanId(PLAN_ID)).thenReturn(Optional.of(existing));
        Path file = tempDir.resolve(existing.getFileUrl());
        Files.createDirectories(file.getParent());
        Files.writeString(file, "# 履歴\n本文", StandardCharsets.UTF_8);

        assertThat(newService(repository, chatRepository).readContent(PLAN_ID)).isEqualTo("# 履歴\n本文");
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

        ConversationLogService service = newService(repository, chatRepository);
        service.record(USER_ID, PLAN_ID, new PlanMaterial("確定情報", "会話ログ"),
                draft(), values());

        String markdown = Files.readString(
                tempDir.resolve("conversation-logs/user-1/plan-5.md"), StandardCharsets.UTF_8);
        assertThat(markdown).contains("（この PC にファイルが無かったため")
                .contains("古い発言")
                .contains("古い返事");
    }

    @Test
    void 深掘りと相談を別の節に分けて書く() throws Exception {
        ConversationLogRepository repository = mock(ConversationLogRepository.class);
        AiChatMessageRepository chatRepository = mock(AiChatMessageRepository.class);
        when(repository.findByPlanId(PLAN_ID)).thenReturn(Optional.empty());
        when(chatRepository.findByUserIdOrderByCreatedAtAscMessageIdAsc(USER_ID)).thenReturn(List.of(
                modeMessage(AiChatMessage.ROLE_AI, "深掘りの質問1", AiChatMessage.MODE_DEEPDIVE,
                        java.time.LocalDateTime.of(2026, 10, 1, 9, 0)),
                modeMessage(AiChatMessage.ROLE_USER, "深掘りの答え1", AiChatMessage.MODE_DEEPDIVE,
                        java.time.LocalDateTime.of(2026, 10, 1, 9, 1)),
                modeMessage(AiChatMessage.ROLE_USER, "相談の質問", AiChatMessage.MODE_QUESTION,
                        java.time.LocalDateTime.of(2026, 10, 1, 9, 2)),
                modeMessage(AiChatMessage.ROLE_AI, "相談の返事", AiChatMessage.MODE_QUESTION,
                        java.time.LocalDateTime.of(2026, 10, 1, 9, 3)),
                modeMessage(AiChatMessage.ROLE_USER, "深掘りの答え2", AiChatMessage.MODE_DEEPDIVE,
                        java.time.LocalDateTime.of(2026, 10, 1, 9, 4))));

        serviceRecord(repository, chatRepository);

        String markdown = Files.readString(
                tempDir.resolve("conversation-logs/user-1/plan-5.md"), StandardCharsets.UTF_8);
        int deepDive = markdown.indexOf(PlanMaterialService.DEEPDIVE_HEADING);
        int question = markdown.indexOf(PlanMaterialService.QUESTION_HEADING);
        assertThat(deepDive).isGreaterThanOrEqualTo(0);
        assertThat(question).isGreaterThan(deepDive);
        // 深掘りの発言（答え2 を含む）はすべて相談の見出しより前、相談の発言はすべて後
        assertThat(markdown.indexOf("深掘りの質問1")).isBetween(deepDive, question);
        assertThat(markdown.indexOf("深掘りの答え1")).isBetween(deepDive, question);
        assertThat(markdown.indexOf("深掘りの答え2")).isBetween(deepDive, question);
        assertThat(markdown.indexOf("相談の質問")).isGreaterThan(question);
        assertThat(markdown.indexOf("相談の返事")).isGreaterThan(question);
        assertThat(markdown).contains("2026-10-01 09:01 お客様：\n```\n深掘りの答え1\n```");
    }

    @Test
    void modeが無い古い行は相談として書き_深掘りが無いときは深掘りの見出しを書かない() throws Exception {
        ConversationLogRepository repository = mock(ConversationLogRepository.class);
        AiChatMessageRepository chatRepository = mock(AiChatMessageRepository.class);
        when(repository.findByPlanId(PLAN_ID)).thenReturn(Optional.empty());
        AiChatMessage old = message(AiChatMessage.ROLE_USER, "古い行の質問",
                java.time.LocalDateTime.of(2026, 10, 1, 9, 0));
        old.setMode(null);
        when(chatRepository.findByUserIdOrderByCreatedAtAscMessageIdAsc(USER_ID)).thenReturn(List.of(old));

        serviceRecord(repository, chatRepository);

        String markdown = Files.readString(
                tempDir.resolve("conversation-logs/user-1/plan-5.md"), StandardCharsets.UTF_8);
        assertThat(markdown).doesNotContain(PlanMaterialService.DEEPDIVE_HEADING)
                .contains(PlanMaterialService.QUESTION_HEADING)
                .contains("2026-10-01 09:00 お客様：\n```\n古い行の質問\n```");
    }

    @Test
    void 相談が無いときは相談の見出しを書かない() throws Exception {
        ConversationLogRepository repository = mock(ConversationLogRepository.class);
        AiChatMessageRepository chatRepository = mock(AiChatMessageRepository.class);
        when(repository.findByPlanId(PLAN_ID)).thenReturn(Optional.empty());
        when(chatRepository.findByUserIdOrderByCreatedAtAscMessageIdAsc(USER_ID)).thenReturn(List.of(
                modeMessage(AiChatMessage.ROLE_AI, "深掘りの質問", AiChatMessage.MODE_DEEPDIVE,
                        java.time.LocalDateTime.of(2026, 10, 1, 9, 0))));

        serviceRecord(repository, chatRepository);

        String markdown = Files.readString(
                tempDir.resolve("conversation-logs/user-1/plan-5.md"), StandardCharsets.UTF_8);
        assertThat(markdown).contains(PlanMaterialService.DEEPDIVE_HEADING)
                .doesNotContain(PlanMaterialService.QUESTION_HEADING);
    }

    @Test
    void 飛ばした質問は飛ばしたと書き_決まった文の原文は書かない() throws Exception {
        ConversationLogRepository repository = mock(ConversationLogRepository.class);
        AiChatMessageRepository chatRepository = mock(AiChatMessageRepository.class);
        when(repository.findByPlanId(PLAN_ID)).thenReturn(Optional.empty());
        when(chatRepository.findByUserIdOrderByCreatedAtAscMessageIdAsc(USER_ID)).thenReturn(List.of(
                modeMessage(AiChatMessage.ROLE_USER, AiChatService.SKIP_TEXT, AiChatMessage.MODE_DEEPDIVE,
                        java.time.LocalDateTime.of(2026, 10, 1, 9, 0))));

        serviceRecord(repository, chatRepository);

        String markdown = Files.readString(
                tempDir.resolve("conversation-logs/user-1/plan-5.md"), StandardCharsets.UTF_8);
        assertThat(markdown).contains("2026-10-01 09:00 お客様：\n```\n" + PlanMaterialService.SKIPPED_TEXT + "\n```")
                .doesNotContain(AiChatService.SKIP_TEXT);
    }

    @Test
    void 作り直しの追記も深掘りと相談を分けて書き_前回より前の発言は書かない() throws Exception {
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
                modeMessage(AiChatMessage.ROLE_USER, "前回より前の深掘り", AiChatMessage.MODE_DEEPDIVE,
                        java.time.LocalDateTime.of(2026, 10, 1, 8, 59)),
                modeMessage(AiChatMessage.ROLE_AI, "新しい深掘りの質問", AiChatMessage.MODE_DEEPDIVE,
                        java.time.LocalDateTime.of(2026, 10, 1, 9, 1)),
                modeMessage(AiChatMessage.ROLE_USER, "新しい相談の質問", AiChatMessage.MODE_QUESTION,
                        java.time.LocalDateTime.of(2026, 10, 1, 9, 2))));

        Path file = tempDir.resolve("conversation-logs/user-1/plan-5.md");
        Files.createDirectories(file.getParent());
        Files.writeString(file, "# 会話履歴（プラン 5）\n\n最初の記録", StandardCharsets.UTF_8);

        newService(repository, chatRepository).record(USER_ID, PLAN_ID,
                new PlanMaterial("確定情報", "新しい会話"), draft(), values());

        String markdown = Files.readString(file, StandardCharsets.UTF_8);
        int rebuilt = markdown.indexOf("# 作り直し（");
        assertThat(rebuilt).isGreaterThanOrEqualTo(0);
        String block = markdown.substring(rebuilt);
        int deepDive = block.indexOf(PlanMaterialService.DEEPDIVE_HEADING);
        int question = block.indexOf(PlanMaterialService.QUESTION_HEADING);
        assertThat(deepDive).isGreaterThanOrEqualTo(0);
        assertThat(question).isGreaterThan(deepDive);
        assertThat(block.indexOf("新しい深掘りの質問")).isBetween(deepDive, question);
        assertThat(block.indexOf("新しい相談の質問")).isGreaterThan(question);
        assertThat(markdown).doesNotContain("前回より前の深掘り");
    }

    private AiChatMessage modeMessage(String role, String content, String mode,
            java.time.LocalDateTime createdAt) {
        AiChatMessage message = message(role, content, createdAt);
        message.setMode(mode);
        return message;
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

    private ConversationLogService newService(ConversationLogRepository repository,
            AiChatMessageRepository chatRepository) {
        return new ConversationLogService(repository, chatRepository, new FileStorageService(tempDir.toString()),
                tempDir.toString());
    }

    private void serviceRecord(ConversationLogRepository repository, AiChatMessageRepository chatRepository) {
        newService(repository, chatRepository).record(USER_ID, PLAN_ID, new PlanMaterial("確定情報", "20件までの材料"),
                draft(), values());
    }
}
