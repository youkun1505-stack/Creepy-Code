package com.creepycode.admin.dto;

/**
 * 料金ダッシュボード（P-24）の一覧の1行。削除されていない料金アイテム1件を画面に出す形にしたもの。
 * feeType は「固定」または「変動」の文字（人数などで金額が変わるものは「変動」）。
 * usedPlanCount は、そのアイテムを使っているプランの数（同じプランは1件。使われていなければ 0）。
 */
public record AdminPriceRow(
        Long itemId,
        String itemName,
        String category,
        Integer basePrice,
        String feeType,
        String description,
        long usedPlanCount) {
}
