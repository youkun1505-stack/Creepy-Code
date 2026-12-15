package com.creepycode.plan.entity;

/**
 * プランのステータス（PLANS.STATUS）。並び順は進む順（基本設計書 4-2）。
 */
public enum PlanStatus {

    /** 作成中：AI がプランの大枠を作っている（まだできていない）。 */
    CREATING("作成中", "お客様がAI提案を作成中"),
    /** AI提案確認中：AI が作ったプランを、顧客が確かめている。 */
    CUSTOMER_DRAFT_REVIEW("AI提案確認中", "お客様がAI提案を確認中"),
    /** プランナーアサイン中：顧客がプランナーに送った。担当はまだ決まっていない。 */
    PLANNER_ASSIGNING("担当プランナーを決めています", "担当の割り当て待ち"),
    /** プランナー準備中：担当プランナーが詳細プランを作っている。 */
    PLANNER_PREPARING("担当プランナーが準備中", "詳細プランの作成待ち"),
    /** 顧客確認中：プランナーが詳細プランを出し、顧客がチャットで確かめている。 */
    CUSTOMER_REVIEWING("プランナーの提案を確認中", "お客様が確認中"),
    /** 合意済み：プランが確定した。 */
    AGREED("合意済み", "合意済み");

    private final String label;
    private final String plannerLabel;

    PlanStatus(String label, String plannerLabel) {
        this.label = label;
        this.plannerLabel = plannerLabel;
    }

    /** 顧客の画面に出す名前を返す（設計書の名前のうち、顧客にわかりにくいものは言い換えている）。 */
    public String getLabel() {
        return label;
    }

    /** プランナーの画面（P-15 など）に出す名前を返す。プランナーが次に何をすればよいか分かる言葉にしている。 */
    public String getPlannerLabel() {
        return plannerLabel;
    }

    /** プランナーに送った後（プランナーアサイン中より先）かを返す。送った後は AI で作り直さない。 */
    public boolean isSentToPlanner() {
        return compareTo(PLANNER_ASSIGNING) >= 0;
    }
}
