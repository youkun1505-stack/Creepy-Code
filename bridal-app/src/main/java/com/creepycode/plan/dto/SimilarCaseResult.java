package com.creepycode.plan.dto;

import java.util.List;

/** P-16 の類似事例表示と、結果が無い・生成できない場合の案内。 */
public record SimilarCaseResult(boolean available, String message, List<SimilarCaseView> cases) {

    public SimilarCaseResult {
        message = message == null ? "" : message;
        cases = cases == null ? List.of() : List.copyOf(cases);
    }

    /** 類似事例の候補がないときの結果を返す。 */
    public static SimilarCaseResult noCases() {
        return new SimilarCaseResult(true, "条件に近い合意済みの事例はありません", List.of());
    }

    /** AI の応答を安全に使えないときの結果を返す。 */
    public static SimilarCaseResult unavailable() {
        return new SimilarCaseResult(false, "類似事例を表示できませんでした。時間をおいてもう一度お試しください。",
                List.of());
    }
}
