package com.creepycode.admin.dto;

import java.time.LocalDateTime;

/**
 * 管理者の担当割り当て一覧の1行。planId はプランの番号、sentAt はプランナーアサイン中になった日時（UPDATED_AT）。
 */
public record AssigningPlanRow(Long planId, LocalDateTime sentAt) {
}
