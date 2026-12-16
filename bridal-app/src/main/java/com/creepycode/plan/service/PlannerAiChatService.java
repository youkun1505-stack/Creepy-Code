package com.creepycode.plan.service;

import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Service;

import com.creepycode.common.ai.AiClient;
import com.creepycode.common.ai.ChatTurn;
import com.creepycode.common.exception.AiException;
import com.creepycode.hearing.dto.HearingAnswerItemView;
import com.creepycode.hearing.entity.AiChatMessage;
import com.creepycode.hearing.service.AiChatService;
import com.creepycode.plan.entity.Plan;

/**
 * プランナー向けの AI チャットの業務ロジック。担当プランについて、プランナーが AI と話す。
 * 会話は保存しない。画面がそれまでの会話を毎回渡し、AI の返事だけを返す。
 * AI に渡すのは、プランの中身と状態、かんたん質問の回答（STEP2 の好きな雰囲気は除く）。
 * 顧客の氏名・メールアドレスと、顧客と AI の相談履歴（P-10 の会話）は読まず、渡さない。
 */
@Service
public class PlannerAiChatService {

    /** それまでの会話のうち、AI に渡す件数の上限（新しいほうから数える）。P-10 と同じ。 */
    static final int MAX_HISTORY_MESSAGES = 20;

    /** それまでの会話の本文の合計字数の上限（字数は文字（コードポイント）で数える）。P-10 と同じ。 */
    static final int MAX_HISTORY_CHARS = 8000;

    /** 材料が空のときに入れる言葉。 */
    static final String NONE_YET = "まだありません";

    /** P-10 の事前ヒアリングの「好きな雰囲気」の項目の名前。AI には渡さない（AiChatService と同じ決まり）。 */
    static final String STYLE_LABEL = "好きな雰囲気";

    private static final String INSTRUCTIONS = """
            あなたは結婚式場の担当プランナーの助手です。
            担当プランナーが、担当するお客様のプランについて相談しています。
            下の「プランの材料」をもとに、プランナーが提案を考える手助けをしてください。
            ・最後の発言に答える。それまでのやり取りも踏まえる
            ・材料にないことは、あるものとして決めつけない
            ・専門用語は使わず、かみ砕いて説明する
            ・返事は本文の文章だけを書く（見出しや JSON は付けない）
            """;

    private final PlannerPlanDetailService plannerPlanDetailService;
    private final AiClient aiClient;
    private final AiChatService aiChatService;

    public PlannerAiChatService(PlannerPlanDetailService plannerPlanDetailService, AiClient aiClient,
            AiChatService aiChatService) {
        this.plannerPlanDetailService = plannerPlanDetailService;
        this.aiClient = aiClient;
        this.aiChatService = aiChatService;
    }

    /**
     * プランナーの発言を受けて、AI の返事を返す。会話は保存しない。
     * 担当外・存在しない・担当未定のプランは PlanNotFoundException（AI は呼ばない）。
     * 発言が空・1000字を超えるとき、history の役割が USER／AI 以外のときは IllegalArgumentException（AI は呼ばない）。
     * AI の失敗・空の返事は AiException。
     *
     * @param plannerId  ログインしているプランナーの ID
     * @param planId     相談するプランの ID
     * @param rawContent 今回の発言
     * @param history    それまでの会話（古い順。画面から送られる。null は空として扱う）
     * @return AI の返事（前後の空白を取った文章）
     */
    public String sendMessage(Long plannerId, Long planId, String rawContent, List<ChatTurn> history) {
        Plan plan = plannerPlanDetailService.findAssignedPlan(plannerId, planId);
        String content = validate(rawContent);
        List<ChatTurn> past = checkHistory(history);

        // それまでの会話は上限に収まる新しいほうの分だけ渡し、今回の発言を最後に足す
        List<ChatTurn> turns = new ArrayList<>(limitHistory(past));
        turns.add(new ChatTurn(AiChatMessage.ROLE_USER, content));

        String reply = aiClient.generateReply(buildInstructions(plan), turns);
        if (reply == null || reply.isBlank()) {
            throw new AiException("AI の返事が空でした。");
        }
        return reply.strip();
    }

    /** 発言を整える（前後の空白を消す）。空・上限超えは IllegalArgumentException。 */
    static String validate(String rawContent) {
        if (rawContent == null || rawContent.isBlank()) {
            throw new IllegalArgumentException("発言を入力してください。");
        }
        String content = rawContent.strip();
        // 字数は文字（コードポイント）で数える
        if (content.codePointCount(0, content.length()) > AiChatService.MAX_LENGTH) {
            throw new IllegalArgumentException("発言は" + AiChatService.MAX_LENGTH + "字以内で入力してください。");
        }
        return content;
    }

    /** それまでの会話を確かめる。null は空の会話。役割が USER／AI 以外、本文が無いものは IllegalArgumentException。 */
    static List<ChatTurn> checkHistory(List<ChatTurn> history) {
        if (history == null) {
            return List.of();
        }
        for (ChatTurn turn : history) {
            boolean knownRole = turn != null
                    && (AiChatMessage.ROLE_USER.equals(turn.role()) || AiChatMessage.ROLE_AI.equals(turn.role()));
            if (!knownRole || turn.content() == null) {
                throw new IllegalArgumentException("会話の形が正しくありません。");
            }
        }
        return history;
    }

    /**
     * 会話のうち、新しいほうから数えて件数と字数の両方の上限に収まる分だけを、古い順のまま返す。
     * 新しいほうから順に足していき、上限を超える発言に当たったら、それより古い発言はすべて除く
     * （途中で本文を切ることはしない）。P-10 の AiChatService.limitHistory と同じ決まり。
     */
    static List<ChatTurn> limitHistory(List<ChatTurn> past) {
        List<ChatTurn> kept = new ArrayList<>();
        int totalChars = 0;
        for (int i = past.size() - 1; i >= 0 && kept.size() < MAX_HISTORY_MESSAGES; i--) {
            ChatTurn turn = past.get(i);
            String text = turn.content();
            int chars = text.codePointCount(0, text.length());
            if (totalChars + chars > MAX_HISTORY_CHARS) {
                break;
            }
            totalChars += chars;
            // 新しいほうから足しているので、先頭に入れて古い順に並べ直す
            kept.add(0, turn);
        }
        return kept;
    }

    /** AI への指示文を作る。基本の指示に「プランの材料」を付ける。顧客の氏名・メールは含めない。 */
    private String buildInstructions(Plan plan) {
        StringBuilder text = new StringBuilder(INSTRUCTIONS);
        text.append("\n【プランの材料】\n");
        text.append("・今の状態：").append(plan.getStatus().getPlannerLabel()).append("\n");
        // 大枠と価値観の要点は、担当プランナーの作業中の版があればそれを渡す（プランナー向けは準備中の下書きも渡す。#170・#203）
        text.append("・AI 雛形の大枠：").append(orNone(plan.plannerWorkingAiDraft())).append("\n");
        text.append("・お客様の価値観の要点：").append(orNone(plan.plannerWorkingValueSummary())).append("\n");
        text.append("・詳細プラン（担当プランナーの作成中の案）：").append(orNone(plan.getPlannerPlan())).append("\n");

        text.append("\n【お客様のかんたん質問の回答】\n");
        List<HearingAnswerItemView> items = answerItems(plan.getUserId());
        if (items.isEmpty()) {
            text.append(NONE_YET).append("\n");
        }
        for (HearingAnswerItemView item : items) {
            text.append("・").append(item.label()).append("：").append(orNone(item.value())).append("\n");
        }
        return text.toString();
    }

    /** かんたん質問の回答の項目。P-10 の欄と同じ作り方にし、STEP2 の好きな雰囲気は除く。 */
    private List<HearingAnswerItemView> answerItems(Long customerId) {
        return aiChatService.findAnswerItems(customerId).stream()
                .filter(item -> !STYLE_LABEL.equals(item.label()))
                .toList();
    }

    private String orNone(String value) {
        return value == null || value.isBlank() ? NONE_YET : value;
    }
}
