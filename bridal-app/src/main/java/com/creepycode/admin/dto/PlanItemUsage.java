package com.creepycode.admin.dto;

import com.creepycode.plan.entity.PlanStatus;

/**
 * 料金アイテムを使っている1つのプランの行（AdminPlanOptionRepository が返す）。
 * 同じプランに同じアイテムの行が複数あっても、プランごとに1つにまとめた値。
 * quantity は数量の合計、unitPrice は一番新しく保存した行の単価（代表値）。
 * userId は NULL のこともある（お客様が分からないとき）。
 */
public record PlanItemUsage(
        Long planId,
        Long userId,
        PlanStatus status,
        long quantity,
        int unitPrice) {
}
