package com.creepycode.plan.dto;

/**
 * プランナーが P-16 の編集欄に入力した3項目。
 * aiDraft（プランの大枠）と valueSummary（価値観の要点）は JSON の文字のまま、plannerPlan（詳細プラン）は文字のまま。
 * 値の確かめ（上限・JSON の形）は PlannerPlanDetailService が行う。
 */
public record PlanEditInput(String aiDraft, String valueSummary, String plannerPlan) {
}
