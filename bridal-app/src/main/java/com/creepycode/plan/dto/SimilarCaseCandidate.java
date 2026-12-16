package com.creepycode.plan.dto;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** 類似事例の検索で、必要な列だけを取得する投影。 */
public record SimilarCaseCandidate(LocalDateTime updatedAt, Long archetypeId,
        String archetypeName, Integer budget, LocalDate desiredDate, String undecidedTags, String decidedTags) {

    public SimilarCaseProfile profile() {
        return new SimilarCaseProfile(archetypeId, archetypeName, budget, desiredDate, undecidedTags, decidedTags);
    }
}
