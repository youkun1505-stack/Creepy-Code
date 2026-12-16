package com.creepycode.plan.dto;

/**
 * プランナー向けの AI チャット（P-17）の画面表示で使う軽い情報。
 * 会話履歴や大枠は読まず、顧客名と今の状態だけを渡す。
 */
public record PlannerPlanSummary(Long planId, String customerName, String statusLabel) {
}
