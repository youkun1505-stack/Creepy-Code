package com.creepycode.chat.dto;

import com.creepycode.plan.dto.PriceRevisionSummaryDto;

/**
 * 合意の確認画面（P-14 の［このプランで合意する］のあと）に出す中身。Issue #124。
 *
 * @param agreeable   合意できるなら true（お客様確認中で、担当が決まっているとき）。false なら［合意する］を出さない
 * @param revision    価格改定の判定（未反映の改定があれば、旧価格・新価格・差額を並べて出す）
 * @param revisionKey 画面に出した改定の中身を表す文字。［合意する］で一緒に送り、送るまでに価格が変わっていないかを確かめる
 */
public record AgreementScreen(boolean agreeable, PriceRevisionSummaryDto revision, String revisionKey) {

    /** 未反映の価格改定があるなら true。 */
    public boolean hasRevisions() {
        return revision != null && revision.isHasRevisions();
    }
}
