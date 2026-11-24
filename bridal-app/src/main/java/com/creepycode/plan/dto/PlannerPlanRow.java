package com.creepycode.plan.dto;

import java.time.LocalDateTime;

/**
 * プランナーダッシュボード（P-15）の一覧の1行。customerName はお客様の名前（見つからないときは「（不明）」）、
 * statusLabel はステータスの表示名、updatedAt は更新日時。
 */
public record PlannerPlanRow(String customerName, String statusLabel, LocalDateTime updatedAt) {
}
