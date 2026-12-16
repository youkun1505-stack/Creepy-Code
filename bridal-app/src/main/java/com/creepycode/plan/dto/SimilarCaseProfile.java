package com.creepycode.plan.dto;

import java.time.LocalDate;

/** 類似事例の比較と生成に使う、構造化済みの情報だけ。 */
public record SimilarCaseProfile(Long archetypeId, String archetypeName, Integer budget,
        LocalDate desiredDate, String undecidedTags, String decidedTags) {

    public SimilarCaseProfile {
        archetypeName = archetypeName == null || archetypeName.isBlank() ? "未設定" : archetypeName;
    }
}
