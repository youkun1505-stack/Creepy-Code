package com.creepycode.admin.dto;

import java.time.LocalDateTime;

import com.creepycode.plan.entity.PlanStatus;

/**
 * プランナー詳細（F-2）の担当プランの1行。customerName は、お客様の名前
 * （見つからなければ「（不明）」、削除済みなら「（削除済み）」を付けた文字）。
 * 行の各プランは、F-1 のプラン詳細（/admin/plans/{planId}）へ移れる。
 */
public record PlannerPlanRow(
        Long planId,
        String customerName,
        PlanStatus status,
        LocalDateTime updatedAt,
        LocalDateTime assignedAt) {
}
