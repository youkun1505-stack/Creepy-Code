package com.creepycode.admin.dto;

import java.util.List;

/**
 * 料金ダッシュボード（P-24）の「使っているプラン」画面に出す中身。
 * 料金アイテムの名前と今の基本価格、そのアイテムを使っているプランの一覧（プランごとに1行）。
 * PlanRow の diff は「保存した単価 − 今の基本価格」、changed は両者が違うとき true。
 * customerName は「（不明）」か「（削除済み）」の付いた名前になることがある。メールアドレスと会話の履歴は含めない。
 */
public record AdminPriceUsage(
        Long itemId,
        String itemName,
        int basePrice,
        List<PlanRow> plans) {

    /** 使っているプランの1行。planId は /admin/plans/{planId} へのリンクに使う。 */
    public record PlanRow(
            Long planId,
            String customerName,
            String statusLabel,
            long quantity,
            int savedUnitPrice,
            long diff,
            boolean changed) {
    }

    /** null は空の一覧にそろえる。 */
    public AdminPriceUsage {
        plans = plans == null ? List.of() : List.copyOf(plans);
    }
}
