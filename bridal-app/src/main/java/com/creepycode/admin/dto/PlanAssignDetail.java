package com.creepycode.admin.dto;

import java.util.List;

import com.creepycode.plan.service.ValueSummary;

/**
 * 担当割り当ての詳細画面に出す中身。
 * assigning は「プランナーアサイン中」かどうか（違えば割り当てのフォームは出さない）。
 * readable は AI のプランの大枠・価値観の要点を読めたかどうか（読めなければ draftItems は空、values は null）。
 */
public record PlanAssignDetail(
        Long planId,
        String statusLabel,
        boolean assigning,
        boolean readable,
        List<DraftItem> draftItems,
        ValueSummary values,
        List<PlannerOption> planners) {

    /** プランの大枠の1項目。label は項目名、proposal は提案、reason は理由。 */
    public record DraftItem(String label, String proposal, String reason) {
    }
}
