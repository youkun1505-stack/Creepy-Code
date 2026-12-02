package com.creepycode.plan.dto;

import java.time.LocalDateTime;
import java.util.List;

import com.creepycode.hearing.dto.HearingAnswerItemView;

/**
 * プランナー用のプラン詳細（P-16）に出す中身。
 * draft は顧客向けのマイプランと同じ中身（大枠11項目・価値観の要点）。readable が false のときは表示できない。
 * answerItems は「かんたん質問の答え」の欄に出す項目（答えが無いときは空）。
 * 回答の変更の印（answersChanged）は、プランナーの画面では使わない。
 */
public record PlannerPlanDetail(Long planId, String customerName, String statusLabel, LocalDateTime updatedAt,
        MyPlanView draft, List<HearingAnswerItemView> answerItems) {

    /** null は空の一覧にそろえる（画面で一覧の有無だけを見ればよいようにする）。 */
    public PlannerPlanDetail {
        answerItems = answerItems == null ? List.of() : List.copyOf(answerItems);
    }
}
