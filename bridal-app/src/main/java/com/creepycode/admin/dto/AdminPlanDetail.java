package com.creepycode.admin.dto;

import java.time.LocalDateTime;
import java.util.List;

import com.creepycode.hearing.dto.HearingAnswerItemView;
import com.creepycode.plan.dto.MyPlanView;

/**
 * 管理者用のプラン詳細（F-1 の /admin/plans/{planId}）に出す中身。
 * メールアドレスと会話の履歴は含めない（会員詳細で見る・P-16 は担当だけに出す、という決まりのため）。
 * customer・planner の name は、削除済みなら「（削除済み）」を付けた文字にする。linkable が true のときだけリンクにする。
 * draft は大枠と価値観の要点（readable が false のときは画面で「表示できません」と出す）。
 * plannerPlan は詳細プラン（無いときは null か空）。answerItems は「かんたん質問の答え」（無ければ空）。
 * options は見積の行（無ければ空）。total は見積の合計（小計の合計）。
 */
public record AdminPlanDetail(
        Long planId,
        String statusLabel,
        NamedRef customer,
        NamedRef planner,
        LocalDateTime createdAt,
        LocalDateTime updatedAt,
        LocalDateTime assignedAt,
        MyPlanView draft,
        String plannerPlan,
        List<HearingAnswerItemView> answerItems,
        List<EstimateRow> options,
        long total) {

    /** 人の名前。id はリンク先（linkable が true のときだけ使う）。 */
    public record NamedRef(Long id, String name, boolean linkable) {
    }

    /** 見積の1行。itemName・category は料金マスタから、小計は 単価 × 数量。 */
    public record EstimateRow(String itemName, String category, int quantity, int unitPrice, long subtotal) {
    }

    /** null は空の一覧にそろえる（画面で一覧の有無だけを見ればよいようにする）。 */
    public AdminPlanDetail {
        answerItems = answerItems == null ? List.of() : List.copyOf(answerItems);
        options = options == null ? List.of() : List.copyOf(options);
    }
}
