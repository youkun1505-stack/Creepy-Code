package com.creepycode.hearing.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.creepycode.hearing.entity.OnboardingAnswer;
import com.creepycode.plan.dto.SimilarCaseProfile;

/**
 * 事前ヒアリングの回答（T-03 ONBOARDING_ANSWERS）の DB アクセス。
 */
public interface OnboardingAnswerRepository extends JpaRepository<OnboardingAnswer, Long> {

    /** その顧客の、いちばん新しい回答を探す。 */
    Optional<OnboardingAnswer> findFirstByUserIdOrderByCreatedAtDesc(Long userId);

    /** 類似事例の比較に必要な構造化情報だけを取得する。 */
    @Query("""
            select new com.creepycode.plan.dto.SimilarCaseProfile(
                a.archetypeId, archetype.name, a.budget, a.desiredDate, a.undecidedTags, a.decidedTags)
            from OnboardingAnswer a
            left join ArchetypeMaster archetype on archetype.archetypeId = a.archetypeId
            where a.answerId = :answerId and a.userId = :userId
            """)
    Optional<SimilarCaseProfile> findSimilarCaseProfile(@Param("answerId") Long answerId,
            @Param("userId") Long userId);
}
