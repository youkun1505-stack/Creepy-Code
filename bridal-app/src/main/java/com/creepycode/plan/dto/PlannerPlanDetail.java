package com.creepycode.plan.dto;

import java.time.LocalDateTime;
import java.util.List;

import com.creepycode.hearing.dto.HearingAnswerItemView;

/**
 * プランナー用のプラン詳細（P-16）に出す中身。
 * draft は顧客向けのマイプランと同じ中身（大枠11項目・価値観の要点）。readable が false のときは表示できない。
 * answerItems は「かんたん質問の答え」の欄に出す項目（答えが無いときは空）。
 * messages は「お客様と AI の会話」の欄に出す発言（古い順・全件。発言が無いときは空）。
 * 回答の変更の印（answersChanged）は、プランナーの画面では使わない。
 */
public record PlannerPlanDetail(Long planId, String customerName, String statusLabel, LocalDateTime updatedAt,
        MyPlanView draft, List<HearingAnswerItemView> answerItems, List<PlannerChatMessageView> messages,
        List<SimilarCaseView> similarCases) {

    /** 会話履歴と類似事例を含まない既存の形。 */
    public PlannerPlanDetail(Long planId, String customerName, String statusLabel, LocalDateTime updatedAt,
            MyPlanView draft, List<HearingAnswerItemView> answerItems, List<PlannerChatMessageView> messages) {
        this(planId, customerName, statusLabel, updatedAt, draft, answerItems, messages, List.of());
    }

    /** 会話を含まない形（会話の欄が空のときと同じ）。 */
    public PlannerPlanDetail(Long planId, String customerName, String statusLabel, LocalDateTime updatedAt,
            MyPlanView draft, List<HearingAnswerItemView> answerItems) {
        this(planId, customerName, statusLabel, updatedAt, draft, answerItems, List.of(), List.of());
    }

    /** null は空の一覧にそろえる（画面で一覧の有無だけを見ればよいようにする）。 */
    public PlannerPlanDetail {
        answerItems = answerItems == null ? List.of() : List.copyOf(answerItems);
        messages = messages == null ? List.of() : List.copyOf(messages);
        similarCases = similarCases == null ? List.of() : List.copyOf(similarCases);
    }
}
