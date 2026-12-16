package com.creepycode.plan.dto;

import java.util.List;

/** P-16 に表示する、個人を特定しない類似事例の要約と質問案。 */
public record SimilarCaseView(String summary, List<String> suggestedQuestions) {

    public SimilarCaseView {
        summary = summary == null ? "" : summary;
        suggestedQuestions = suggestedQuestions == null ? List.of() : List.copyOf(suggestedQuestions);
    }
}
