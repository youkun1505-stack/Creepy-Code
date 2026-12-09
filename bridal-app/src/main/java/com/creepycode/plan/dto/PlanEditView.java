package com.creepycode.plan.dto;

import java.util.Objects;

/**
 * P-16 の編集欄に出す中身。editable が false のときは入力欄と保存ボタンを出さない（準備中のプランだけ編集できる）。
 * 各項目は、保存されている文字（JSON の文字のまま）を出す。保存に失敗したときは withInput で入力した文字に置き換える。
 */
public record PlanEditView(Long planId, boolean editable, String aiDraft, String valueSummary, String plannerPlan) {

    /** 入力した文字で、3項目の文字を置き換えた中身を返す（保存に失敗して戻ったときに、入力を消さないため）。 */
    public PlanEditView withInput(PlanEditInput input) {
        return new PlanEditView(planId, editable, Objects.toString(input.aiDraft(), ""),
                Objects.toString(input.valueSummary(), ""), Objects.toString(input.plannerPlan(), ""));
    }
}
