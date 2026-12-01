package com.creepycode.admin.dto;

/**
 * 担当割り当てのプルダウンに出す、プランナー1人分。assignedCount は今の担当件数（担当プランの合計）。
 */
public record PlannerOption(Long userId, String name, int assignedCount) {
}
