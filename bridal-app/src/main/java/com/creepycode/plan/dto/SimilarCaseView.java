package com.creepycode.plan.dto;

import java.util.List;

/** プランナー向けの匿名化した類似事例。顧客名や個人情報は含めない。 */
public record SimilarCaseView(int score, String archetype, String budgetText,
        List<String> matchingPoints, List<String> conversationPoints) {

    public SimilarCaseView {
        matchingPoints = matchingPoints == null ? List.of() : List.copyOf(matchingPoints);
        conversationPoints = conversationPoints == null ? List.of() : List.copyOf(conversationPoints);
    }
}
