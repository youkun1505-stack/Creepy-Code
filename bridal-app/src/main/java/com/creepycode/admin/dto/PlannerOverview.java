package com.creepycode.admin.dto;

import java.util.List;

import com.creepycode.plan.entity.PlanStatus;

/**
 * 管理者のプランナー管理（P-23）の画面に渡す中身。statusColumns は表の状態の列（順番どおり）、
 * rows はプランナーごとの行、assigningCount は「プランナーアサイン中」のプランの件数。
 */
public record PlannerOverview(List<PlanStatus> statusColumns, List<PlannerLoadRow> rows, long assigningCount) {
}
