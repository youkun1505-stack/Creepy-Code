package com.creepycode.plan.service;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.creepycode.common.storage.FileStorageService;
import com.creepycode.hearing.entity.AiChatMessage;
import com.creepycode.hearing.repository.AiChatMessageRepository;
import com.creepycode.plan.entity.ConversationLog;
import com.creepycode.plan.repository.ConversationLogRepository;

/** 会話履歴の Markdown（T-15 CONVERSATION_LOGS）を作成・追記する。 */
@Service
public class ConversationLogService {

    static final String LOG_DIR = "conversation-logs";
    static final String REBUILT_NOTE = "（この PC にファイルが無かったため、DB のデータから作り直しました。"
            + "これより前の作成・作り直しの記録は、最初にファイルを作った PC にあります）";

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    public static final String NOT_RECORDED = "まだ会話履歴はありません";
    public static final String NOT_ON_THIS_PC =
            "この PC には会話履歴のファイルがありません（プランを作った PC にあります）";

    private final ConversationLogRepository logRepository;
    private final AiChatMessageRepository chatRepository;
    private final FileStorageService fileStorageService;
    private final Path storageDir;

    public ConversationLogService(ConversationLogRepository logRepository, AiChatMessageRepository chatRepository,
            FileStorageService fileStorageService, @Value("${app.storage.dir}") String storageDir) {
        this.logRepository = logRepository;
        this.chatRepository = chatRepository;
        this.fileStorageService = fileStorageService;
        this.storageDir = Path.of(storageDir);
    }

    /** プランの作成・作り直し1回分を Markdown に書き、メタデータを保存する。 */
    public void record(Long userId, Long planId, PlanMaterial material, PlanDraft draft, ValueSummary values) {
        LocalDateTime now = LocalDateTime.now();
        ConversationLog log = logRepository.findByPlanId(planId).orElse(null);
        String fileName = "plan-" + planId + ".md";
        String relativePath = LOG_DIR + "/user-" + userId + "/" + fileName;
        Path file = storageDir.resolve(relativePath);

        List<AiChatMessage> allMessages =
                chatRepository.findByUserIdOrderByCreatedAtAscMessageIdAsc(userId);
        String dialog = formatDialog(allMessages);
        try {
            Files.createDirectories(file.getParent());
            if (log != null && Files.exists(file)) {
                LocalDateTime previousUpdatedAt = log.getUpdatedAt();
                String newDialog = formatDialog(allMessages.stream()
                        .filter(message -> message.getCreatedAt() != null)
                        .filter(message -> previousUpdatedAt == null
                                || message.getCreatedAt().isAfter(previousUpdatedAt))
                        .toList());
                String block = buildBlock("作り直し", now, material, draft, values, newDialog);
                Files.writeString(file, "\n---\n\n" + block, StandardCharsets.UTF_8,
                        StandardOpenOption.APPEND);
            } else {
                String header = "# 会話履歴（プラン " + planId + "）\n\n";
                String note = log == null ? "" : REBUILT_NOTE + "\n\n";
                String block = buildBlock("作成", now, material, draft, values, dialog);
                Files.writeString(file, header + note + block, StandardCharsets.UTF_8);
            }
        } catch (IOException e) {
            throw new UncheckedIOException("会話履歴の md を書けませんでした：" + file, e);
        }

        if (log == null) {
            log = new ConversationLog();
            log.setUserId(userId);
            log.setPlanId(planId);
            log.setCreatedAt(now);
        }
        log.setFileUrl(relativePath);
        log.setFileName(fileName);
        log.setUpdatedAt(now);
        logRepository.save(log);
    }

    /** P-16 用に md の本文を返す。記録が無い場合と、保存先外・別PCの場合を区別する。 */
    public String readContent(Long planId) {
        if (planId == null) {
            return NOT_RECORDED;
        }
        ConversationLog log = logRepository.findByPlanId(planId).orElse(null);
        if (log == null || log.getFileUrl() == null || log.getFileUrl().isBlank()) {
            return NOT_RECORDED;
        }

        Path file = fileStorageService.find(log.getFileUrl()).orElse(null);
        if (file == null) {
            return NOT_ON_THIS_PC;
        }
        try {
            return Files.readString(file, StandardCharsets.UTF_8);
        } catch (IOException e) {
            return NOT_ON_THIS_PC;
        }
    }

    private String buildBlock(String kind, LocalDateTime time, PlanMaterial material, PlanDraft draft,
            ValueSummary values, String dialog) {
        return "# " + kind + "（" + time.format(TIME) + "）\n\n"
                + PlanMaterial.sections(material.confirmedInfo(), describeValues(values),
                        dialog + "\n\n### AI が作ったプランの大枠\n" + describeDraft(draft));
    }

    /**
     * 会話を「深掘り」と「相談」の2つの節に分けて書く（F-4 の材料と同じ見出し）。
     * どちらかの発言が無い節は、見出しも書かない。mode が無い古い行は相談として扱う。
     */
    private String formatDialog(List<AiChatMessage> messages) {
        if (messages.isEmpty()) {
            return "（会話はまだありません）";
        }
        StringBuilder text = new StringBuilder();
        appendSection(text, PlanMaterialService.DEEPDIVE_HEADING, messages, true);
        appendSection(text, PlanMaterialService.QUESTION_HEADING, messages, false);
        return text.toString().strip();
    }

    /** 節の見出しと、その節の発言（古い順）を書く。その節の発言が無いときは何も書かない。 */
    private void appendSection(StringBuilder text, String heading, List<AiChatMessage> messages, boolean deepDive) {
        boolean wroteAny = false;
        for (AiChatMessage message : messages) {
            if (PlanMaterialService.isDeepDive(message) != deepDive) {
                continue;
            }
            if (!wroteAny) {
                text.append(heading).append("\n");
                wroteAny = true;
            }
            String speaker = AiChatMessage.ROLE_USER.equals(message.getRole()) ? "お客様" : "AI";
            LocalDateTime createdAt = message.getCreatedAt();
            text.append("- ");
            if (createdAt != null) {
                text.append(createdAt.format(TIME)).append(" ");
            }
            String content = PlanMaterialService.dialogText(message);
            String fence = "`".repeat(Math.max(3, longestBacktickRun(content) + 1));
            text.append(speaker).append("：\n").append(fence).append("\n")
                    .append(content).append("\n").append(fence).append("\n");
        }
        if (wroteAny) {
            text.append("\n");
        }
    }

    private int longestBacktickRun(String text) {
        int longest = 0;
        int current = 0;
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) == '`') {
                current++;
                longest = Math.max(longest, current);
            } else {
                current = 0;
            }
        }
        return longest;
    }

    private String describeValues(ValueSummary values) {
        StringBuilder text = new StringBuilder("- 大事にしていること\n");
        appendPoints(text, values.important());
        text.append("- 削ってもよい部分\n");
        appendPoints(text, values.removable());
        text.append("- 削ってよい順\n");
        if (values.removalOrder().isEmpty()) {
            text.append("  - なし\n");
        }
        for (int i = 0; i < values.removalOrder().size(); i++) {
            text.append("  ").append(i + 1).append(". ").append(values.removalOrder().get(i)).append("\n");
        }
        return text.toString();
    }

    private void appendPoints(StringBuilder text, List<ValueSummary.Point> points) {
        if (points.isEmpty()) {
            text.append("  - なし\n");
        }
        for (ValueSummary.Point point : points) {
            text.append("  - ").append(oneLine(point.item()));
            if (!point.reason().isEmpty()) {
                text.append("（理由：").append(oneLine(point.reason())).append("）");
            }
            text.append("\n");
        }
    }

    private String describeDraft(PlanDraft draft) {
        StringBuilder text = new StringBuilder();
        for (PlanDraft.Item item : draft.items()) {
            text.append("- ").append(item.item().getLabel()).append("：").append(oneLine(item.proposal()))
                    .append("（理由：").append(oneLine(item.reason())).append("）\n");
        }
        return text.toString();
    }

    private String oneLine(String text) {
        return text.replace("\n", "\n    ");
    }
}
