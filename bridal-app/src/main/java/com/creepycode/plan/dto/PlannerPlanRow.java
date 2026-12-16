package com.creepycode.plan.dto;

import java.time.LocalDateTime;

/**
 * プランナーダッシュボード（P-15）の一覧の1行。planId はプランのID（チャットへのリンクに使う）、
 * customerName はお客様の名前（見つからないときは「（不明）」）、statusLabel はステータスの表示名、updatedAt は更新日時。
 * hasNewMessage は、担当プランナーがチャット（P-17）を最後に開いた後にお客様から新しいメッセージが来ているか（「新着」の目印に使う）。
 */
public record PlannerPlanRow(Long planId, String customerName, String statusLabel, LocalDateTime updatedAt,
        boolean hasNewMessage) {
}
