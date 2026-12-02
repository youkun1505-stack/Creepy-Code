package com.creepycode.plan.dto;

import java.time.LocalDateTime;

/**
 * プランナー用のプラン詳細（P-16）に出す中身。
 * draft は顧客向けのマイプランと同じ中身（大枠11項目・価値観の要点）。readable が false のときは表示できない。
 * 回答の変更の印（answersChanged）は、プランナーの画面では使わない。
 */
public record PlannerPlanDetail(Long planId, String customerName, String statusLabel, LocalDateTime updatedAt,
        MyPlanView draft) {
}
