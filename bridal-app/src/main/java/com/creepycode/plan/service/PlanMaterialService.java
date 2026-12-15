package com.creepycode.plan.service;

import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.creepycode.hearing.dto.VisualSummaryView;
import com.creepycode.hearing.entity.AiChatMessage;
import com.creepycode.hearing.entity.OnboardingAnswer;
import com.creepycode.hearing.repository.AiChatMessageRepository;
import com.creepycode.hearing.repository.ArchetypeMasterRepository;
import com.creepycode.hearing.service.AiChatService;
import com.creepycode.hearing.service.HearingVisualService;

/**
 * プランを作る材料（PlanMaterial）を組み立てる。
 * STEP1〜4 の回答と、P-10 の会話（AI_CHAT_MESSAGES）を読むだけで、どちらにも書き込まない。
 */
@Service
public class PlanMaterialService {

    /**
     * 材料に入れる P-10 の会話の上限（発言の数。利用者の質問と AI の返事を1つずつ数える）。
     * 多いときは新しいほうから数える。AI に渡す量を、設計書の目安（1プラン約1万2千トークン）に収めるため。
     */
    static final int MAX_DIALOG_MESSAGES = 20;

    static final String NOT_DECIDED = "まだ決まっていない";
    static final String NOT_ANSWERED = "まだ答えていない";
    static final String NO_DIALOG = "会話はまだありません";
    /** 深掘りの節の見出し（AI の質問に、お客様が答えたもの） */
    static final String DEEPDIVE_HEADING = "### 深掘りの記録（AI の質問に、お客様が答えたもの）";
    /** 相談の節の見出し（お客様の質問に、AI が答えたもの） */
    static final String QUESTION_HEADING = "### 相談の記録（お客様の質問に、AI が答えたもの）";
    /** 飛ばした質問の発言を、材料と P-16 で書く文 */
    static final String SKIPPED_TEXT = "（この質問は飛ばした）";

    private static final DateTimeFormatter DIALOG_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy年M月d日");

    private final ArchetypeMasterRepository archetypeRepository;
    private final HearingVisualService visualService;
    private final AiChatMessageRepository chatRepository;

    public PlanMaterialService(ArchetypeMasterRepository archetypeRepository, HearingVisualService visualService,
            AiChatMessageRepository chatRepository) {
        this.archetypeRepository = archetypeRepository;
        this.visualService = visualService;
        this.chatRepository = chatRepository;
    }

    /**
     * 顧客の回答と P-10 の会話から、プランを作る材料を組み立てる。
     * answer はその顧客のいちばん新しい回答であること（STEP2 のまとめは、いちばん新しい回答から作られるため）。
     */
    @Transactional(readOnly = true)
    public PlanMaterial build(Long userId, OnboardingAnswer answer) {
        return new PlanMaterial(describeAnswer(userId, answer), describeDialog(userId));
    }

    /** 「確定情報」の章の本文を作る。 */
    private String describeAnswer(Long userId, OnboardingAnswer answer) {
        return """
                - どんな式にしたいか（STEP1）：%s
                - 好きな雰囲気（STEP2）：%s
                - 希望日（STEP3）：%s
                - 予算（STEP3。ご祝儀を引く前の総額）：%s
                - まだ決められないこと（STEP4）：%s
                - こだわりたいこと（STEP4）：%s
                """.formatted(describeArchetype(answer), describeVisual(userId), describeDate(answer),
                describeBudget(answer), describeTags(answer.getUndecidedTags()),
                describeTags(answer.getDecidedTags()));
    }

    private String describeArchetype(OnboardingAnswer answer) {
        if (answer.getArchetypeId() == null) {
            return NOT_ANSWERED;
        }
        return archetypeRepository.findById(answer.getArchetypeId())
                .map(master -> master.getName() + "（" + master.getDescription() + "）")
                .orElse(NOT_ANSWERED);
    }

    private String describeVisual(Long userId) {
        Optional<VisualSummaryView> summary = visualService.findVisualSummary(userId);
        if (summary.isEmpty()) {
            return NOT_ANSWERED;
        }
        if (summary.get().isEmpty()) {
            return "好きなテイストは選ばなかった";
        }
        StringBuilder text = new StringBuilder(summary.get().headline());
        for (VisualSummaryView.TasteResult result : summary.get().tasteResults()) {
            text.append("\n  - ").append(result.label()).append("：").append(result.detailText());
        }
        return text.toString();
    }

    private String describeDate(OnboardingAnswer answer) {
        return answer.getDesiredDate() == null ? NOT_DECIDED : answer.getDesiredDate().format(DATE);
    }

    /** 予算は画面と同じ万円で書く。万円で割り切れないときは円で書く。 */
    private String describeBudget(OnboardingAnswer answer) {
        Integer budget = answer.getBudget();
        if (budget == null) {
            return NOT_DECIDED;
        }
        if (budget % 10_000 == 0) {
            return "%,d万円".formatted(budget / 10_000);
        }
        return "%,d円".formatted(budget);
    }

    /** タグ（カンマ区切り）を書く。NULL は未回答、空文字は「0個選んだ」。 */
    private String describeTags(String tags) {
        if (tags == null) {
            return NOT_ANSWERED;
        }
        if (tags.isBlank()) {
            return "なし";
        }
        return String.join("、", tags.split(","));
    }

    /**
     * 「時系列の対話ログ」の章の本文を作る。古い順に並べ、多いときは新しいほうから上限まで。
     * 深掘り（AI の質問とお客様の答え）と相談（お客様の質問と AI の返事）を、2つの節に分けて書く。
     * 会話の mode が無い古い行は、相談（QUESTION）として扱う。
     */
    private String describeDialog(Long userId) {
        List<AiChatMessage> messages = chatRepository.findByUserIdOrderByCreatedAtAscMessageIdAsc(userId);
        if (messages.isEmpty()) {
            return NO_DIALOG;
        }
        int skipped = Math.max(0, messages.size() - MAX_DIALOG_MESSAGES);
        List<AiChatMessage> kept = messages.subList(skipped, messages.size());
        StringBuilder text = new StringBuilder();
        if (skipped > 0) {
            text.append("（古い発言 ").append(skipped).append(" 件は省略）\n");
        }
        appendSection(text, DEEPDIVE_HEADING, kept, true);
        appendSection(text, QUESTION_HEADING, kept, false);
        return text.toString();
    }

    /** 節の見出しと、その節の発言（古い順）を書く。その節の発言が無いときは何も書かない。 */
    private void appendSection(StringBuilder text, String heading, List<AiChatMessage> messages, boolean deepDive) {
        boolean wroteAny = false;
        for (AiChatMessage message : messages) {
            if (isDeepDive(message) != deepDive) {
                continue;
            }
            if (!wroteAny) {
                text.append(heading).append("\n");
                wroteAny = true;
            }
            String speaker = AiChatMessage.ROLE_USER.equals(message.getRole()) ? "お客様" : "AI";
            String time = message.getCreatedAt() == null ? "" : message.getCreatedAt().format(DIALOG_TIME) + " ";
            String content = dialogText(message);
            // 発言の中の改行は、md の箇条書きが崩れないよう字下げしてつなぐ
            text.append("- ").append(time).append(speaker).append("：")
                    .append(content.strip().replace("\n", "\n  ")).append("\n");
        }
        if (wroteAny) {
            text.append("\n");
        }
    }

    /** 発言が深掘りのものかを返す。mode が無い古い行は相談として扱う。 */
    static boolean isDeepDive(AiChatMessage message) {
        return AiChatMessage.MODE_DEEPDIVE.equals(message.getMode());
    }

    /** 発言の本文。飛ばした質問は、飛ばしたとわかる文にする（会話履歴 md と共通）。 */
    static String dialogText(AiChatMessage message) {
        if (message.getContent() == null) {
            return "";
        }
        if (AiChatService.SKIP_TEXT.equals(message.getContent())) {
            return SKIPPED_TEXT;
        }
        return message.getContent();
    }
}
