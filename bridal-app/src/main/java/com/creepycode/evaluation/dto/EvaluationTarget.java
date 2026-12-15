package com.creepycode.evaluation.dto;

/**
 * 顧客がいま評価できるプランの確認結果。
 * 評価できるときは planId と plannerId が入り、できないときは unavailableReason に理由（画面に出せる文）が入る。
 */
public record EvaluationTarget(Long planId, Long plannerId, String unavailableReason) {

    /** 評価できるプランを表す結果を作る。 */
    public static EvaluationTarget available(Long planId, Long plannerId) {
        return new EvaluationTarget(planId, plannerId, null);
    }

    /** 評価できない理由を表す結果を作る。 */
    public static EvaluationTarget unavailable(String reason) {
        return new EvaluationTarget(null, null, reason);
    }

    /** 評価できるかどうか。 */
    public boolean isEvaluable() {
        return unavailableReason == null;
    }
}
