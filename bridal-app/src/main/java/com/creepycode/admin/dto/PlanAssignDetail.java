package com.creepycode.admin.dto;

import java.util.List;

import com.creepycode.hearing.dto.HearingAnswerItemView;
import com.creepycode.plan.service.ValueSummary;

/**
 * 担当割り当ての詳細画面に出す中身。
 * assigning は「プランナーアサイン中」かどうか（違えば割り当てのフォームは出さない）。
 * readable は AI のプランの大枠・価値観の要点を読めたかどうか（読めなければ draftItems は空、values は null）。
 * customerName はお客様の名前（見つからなければ「（不明）」、削除済みなら「（削除済み）」を付けた文字）。
 * answerItems は「かんたん質問の答え」（無ければ空）。お客様のメールアドレスと会話の履歴は含めない。
 */
public record PlanAssignDetail(
        Long planId,
        String statusLabel,
        boolean assigning,
        boolean readable,
        List<DraftItem> draftItems,
        ValueSummary values,
        List<PlannerOption> planners,
        String customerName,
        List<HearingAnswerItemView> answerItems) {

    /** プランの大枠の1項目。label は項目名、proposal は提案、reason は理由。 */
    public record DraftItem(String label, String proposal, String reason) {
    }

    /** null は空の一覧にそろえる（画面で一覧の有無だけを見ればよいようにする）。 */
    public PlanAssignDetail {
        answerItems = answerItems == null ? List.of() : List.copyOf(answerItems);
    }
}
