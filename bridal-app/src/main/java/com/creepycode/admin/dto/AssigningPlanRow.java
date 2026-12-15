package com.creepycode.admin.dto;

import java.time.LocalDateTime;

/**
 * 管理者の担当割り当て一覧の1行。planId はプランの番号、sentAt はプランナーアサイン中になった日時（UPDATED_AT）。
 * customerName はお客様の名前（見つからなければ「（不明）」、削除済みなら「（削除済み）」を付けた文字）。
 */
public record AssigningPlanRow(Long planId, LocalDateTime sentAt, String customerName) {

    /** お客様の名前を付けない行（名前が要らない場面で使う）。customerName は空にする。 */
    public AssigningPlanRow(Long planId, LocalDateTime sentAt) {
        this(planId, sentAt, "");
    }
}
