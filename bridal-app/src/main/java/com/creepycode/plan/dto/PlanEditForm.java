package com.creepycode.plan.dto;

import java.util.ArrayList;
import java.util.List;

/**
 * P-16 の編集画面の入力欄の中身（Spring が画面から受け取る入れ物）。
 * 大枠は11項目（items）を PlanItem の順に並べ、大事にしていること（important）・削ってもよい部分（removable）は
 * 「項目」「理由」の行、削ってよい順（removalOrder）は1行1項目で持つ。
 * JSON に組み立てるのは PlanEditFormConverter が行う。項目の key は画面から送られてきた値を使わない。
 * draftUnreadable・valuesUnreadable は、保存されている内容を読めなかったときに GET で true にし、画面に知らせる。
 */
public class PlanEditForm {

    private List<ItemRow> items = new ArrayList<>();
    private List<PointRow> important = new ArrayList<>();
    private List<PointRow> removable = new ArrayList<>();
    private List<String> removalOrder = new ArrayList<>();
    private String plannerPlan = "";
    private boolean draftUnreadable;
    private boolean valuesUnreadable;

    public List<ItemRow> getItems() {
        return items;
    }

    public void setItems(List<ItemRow> items) {
        this.items = items;
    }

    public List<PointRow> getImportant() {
        return important;
    }

    public void setImportant(List<PointRow> important) {
        this.important = important;
    }

    public List<PointRow> getRemovable() {
        return removable;
    }

    public void setRemovable(List<PointRow> removable) {
        this.removable = removable;
    }

    public List<String> getRemovalOrder() {
        return removalOrder;
    }

    public void setRemovalOrder(List<String> removalOrder) {
        this.removalOrder = removalOrder;
    }

    public String getPlannerPlan() {
        return plannerPlan;
    }

    public void setPlannerPlan(String plannerPlan) {
        this.plannerPlan = plannerPlan;
    }

    public boolean isDraftUnreadable() {
        return draftUnreadable;
    }

    public void setDraftUnreadable(boolean draftUnreadable) {
        this.draftUnreadable = draftUnreadable;
    }

    public boolean isValuesUnreadable() {
        return valuesUnreadable;
    }

    public void setValuesUnreadable(boolean valuesUnreadable) {
        this.valuesUnreadable = valuesUnreadable;
    }

    /** 大枠の1項目分の入力。key と label は画面に出す名前で、保存には使わない（並びの順で決める）。 */
    public static class ItemRow {

        private String key = "";
        private String label = "";
        private String proposal = "";
        private String reason = "";

        public String getKey() {
            return key;
        }

        public void setKey(String key) {
            this.key = key;
        }

        public String getLabel() {
            return label;
        }

        public void setLabel(String label) {
            this.label = label;
        }

        public String getProposal() {
            return proposal;
        }

        public void setProposal(String proposal) {
            this.proposal = proposal;
        }

        public String getReason() {
            return reason;
        }

        public void setReason(String reason) {
            this.reason = reason;
        }
    }

    /** 価値観の要点の1行分（項目と理由）。 */
    public static class PointRow {

        private String item = "";
        private String reason = "";

        public String getItem() {
            return item;
        }

        public void setItem(String item) {
            this.item = item;
        }

        public String getReason() {
            return reason;
        }

        public void setReason(String reason) {
            this.reason = reason;
        }
    }
}
