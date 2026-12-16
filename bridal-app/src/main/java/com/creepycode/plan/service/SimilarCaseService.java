package com.creepycode.plan.service;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.creepycode.common.ai.AiClient;
import com.creepycode.common.ai.DummyAiClient;
import com.creepycode.common.exception.AiException;
import com.creepycode.hearing.repository.OnboardingAnswerRepository;
import com.creepycode.hearing.service.HearingTag;
import com.creepycode.hearing.service.HearingTag.Group;
import com.creepycode.plan.dto.SimilarCaseCandidate;
import com.creepycode.plan.dto.SimilarCaseProfile;
import com.creepycode.plan.dto.SimilarCaseResult;
import com.creepycode.plan.dto.SimilarCaseView;
import com.creepycode.plan.entity.Plan;
import com.creepycode.plan.entity.PlanStatus;
import com.creepycode.plan.repository.PlanRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * P-16 用に合意済みプランから類似事例を選び、構造化情報だけで匿名要約を作る。
 */
@Service
public class SimilarCaseService {

    private static final Logger LOGGER = LoggerFactory.getLogger(SimilarCaseService.class);

    private static final int MAX_CASES = 5;
    private static final int MAX_QUESTIONS = 3;
    private static final int MAX_SUMMARY_LENGTH = 240;
    private static final int MAX_QUESTION_LENGTH = 120;
    private static final long BUDGET_BAND_YEN = 500_000L;
    private static final Duration AI_TIMEOUT = Duration.ofSeconds(30);
    private static final String NO_BUDGET = "予算未設定";

    private static final String INSTRUCTIONS = """
            あなたはプランナーの補助役です。入力は、合意済みプランから選んだ匿名の構造化情報だけです。
            事例ごとに短い要約を1つと、顧客に尋ねる質問案を1〜3個作ってください。
            氏名、顧客番号、プラン番号、正確な日付、引用、実在の式場名や店名は出力しないでください。
            入力にない事実を作らず、入力のタグや雰囲気だけを使った一般的な表現にしてください。
            次の形の JSON 配列だけを返してください。説明文やコードフェンスは付けないでください。
            [{"summary":"要約","suggestedQuestions":["質問"]}]
            """;

    private static final TypeReference<List<RecommendationText>> RESPONSE_TYPE = new TypeReference<>() {
    };

    private final PlanRepository planRepository;
    private final OnboardingAnswerRepository answerRepository;
    private final AiClient aiClient;
    private final ObjectMapper objectMapper;

    public SimilarCaseService(PlanRepository planRepository, OnboardingAnswerRepository answerRepository,
            AiClient aiClient, ObjectMapper objectMapper) {
        this.planRepository = planRepository;
        this.answerRepository = answerRepository;
        this.aiClient = aiClient;
        this.objectMapper = objectMapper;
    }

    /** 担当確認済みのプランに対する匿名類似事例を返す。 */
    public SimilarCaseResult findForPlan(Plan targetPlan) {
        if (targetPlan == null || targetPlan.getPlanId() == null || targetPlan.getUserId() == null
                || targetPlan.getAnswerId() == null) {
            return SimilarCaseResult.noCases();
        }
        Optional<SimilarCaseProfile> targetProfile = answerRepository.findSimilarCaseProfile(
                targetPlan.getAnswerId(), targetPlan.getUserId());
        if (targetProfile.isEmpty()) {
            return SimilarCaseResult.noCases();
        }

        List<RankedCase> candidates = planRepository.findSimilarCases(
                targetPlan.getPlanId(), targetPlan.getUserId(), PlanStatus.AGREED).stream()
                .map(this::rankedCase)
                .sorted(comparator(targetProfile.get()))
                .limit(MAX_CASES)
                .toList();
        if (candidates.isEmpty()) {
            return SimilarCaseResult.noCases();
        }
        if (aiClient instanceof DummyAiClient) {
            return dummyResult(candidates);
        }
        return createRecommendations(candidates);
    }

    private RankedCase rankedCase(SimilarCaseCandidate candidate) {
        SimilarCaseProfile profile = candidate.profile();
        return new RankedCase(candidate.updatedAt(), profile, tags(profile));
    }

    private Comparator<RankedCase> comparator(SimilarCaseProfile target) {
        Set<String> targetTags = tags(target);
        return Comparator.comparing((RankedCase item) -> sameArchetype(target, item.profile())).reversed()
                .thenComparing(Comparator.comparingInt((RankedCase item) -> overlapCount(targetTags, item.tags()))
                        .reversed())
                .thenComparingLong(item -> budgetDifference(target.budget(), item.profile().budget()))
                .thenComparingLong(item -> dateDifference(target.desiredDate(), item.profile().desiredDate()))
                .thenComparing(RankedCase::updatedAt, Comparator.nullsLast(Comparator.reverseOrder()));
    }

    private boolean sameArchetype(SimilarCaseProfile target, SimilarCaseProfile candidate) {
        return target.archetypeId() != null && target.archetypeId().equals(candidate.archetypeId());
    }

    private Set<String> tags(SimilarCaseProfile profile) {
        Set<String> labels = new LinkedHashSet<>();
        addTags(labels, Group.DECIDED, profile.decidedTags());
        addTags(labels, Group.UNDECIDED, profile.undecidedTags());
        return Set.copyOf(labels);
    }

    private void addTags(Set<String> labels, Group group, String saved) {
        if (saved == null || saved.isBlank()) {
            return;
        }
        Arrays.stream(saved.split(","))
                .map(String::strip)
                .map(label -> HearingTag.fromLabel(group, label).map(HearingTag::getLabel).orElse(null))
                .filter(label -> label != null)
                .forEach(labels::add);
    }

    private int overlapCount(Set<String> targetTags, Set<String> candidateTags) {
        return (int) candidateTags.stream().filter(targetTags::contains).count();
    }

    private long budgetDifference(Integer target, Integer candidate) {
        return target == null || candidate == null ? Long.MAX_VALUE : Math.abs((long) target - candidate);
    }

    private long dateDifference(LocalDate target, LocalDate candidate) {
        return target == null || candidate == null ? Long.MAX_VALUE
                : Math.abs(ChronoUnit.DAYS.between(target, candidate));
    }

    private SimilarCaseResult createRecommendations(List<RankedCase> candidates) {
        try {
            String input = objectMapper.writeValueAsString(candidates.stream().map(this::aiInput).toList());
            String response = aiClient.generate(INSTRUCTIONS, input, AI_TIMEOUT);
            List<RecommendationText> generated = objectMapper.readValue(response, RESPONSE_TYPE);
            if (!isValidResponse(generated, candidates.size())) {
                LOGGER.warn("類似事例のAI応答の形式が正しくありません");
                return SimilarCaseResult.unavailable();
            }
            List<SimilarCaseView> views = generated.stream()
                    .map(item -> new SimilarCaseView(item.summary(), item.suggestedQuestions()))
                    .toList();
            return new SimilarCaseResult(true, "", views);
        } catch (AiException e) {
            LOGGER.warn("類似事例のAI要約を作成できませんでした", e);
            return SimilarCaseResult.unavailable();
        } catch (JsonProcessingException e) {
            LOGGER.warn("類似事例のAI応答を読めませんでした", e);
            return SimilarCaseResult.unavailable();
        }
    }

    private CaseInput aiInput(RankedCase item) {
        return new CaseInput(item.profile().archetypeName(), budgetBand(item.profile().budget()),
                item.tags().stream().sorted().toList());
    }

    private String budgetBand(Integer budget) {
        if (budget == null || budget < 0) {
            return NO_BUDGET;
        }
        long lower = budget / BUDGET_BAND_YEN * BUDGET_BAND_YEN;
        long upper = lower + BUDGET_BAND_YEN;
        return "%d〜%d万円".formatted(lower / 10_000, upper / 10_000);
    }

    private boolean isValidResponse(List<RecommendationText> generated, int expectedCount) {
        if (generated == null || generated.size() != expectedCount) {
            return false;
        }
        return generated.stream().allMatch(item -> item != null
                && item.summary() != null && !item.summary().isBlank()
                && item.summary().length() <= MAX_SUMMARY_LENGTH
                && item.suggestedQuestions() != null
                && !item.suggestedQuestions().isEmpty()
                && item.suggestedQuestions().size() <= MAX_QUESTIONS
                && item.suggestedQuestions().stream().allMatch(question -> question != null
                        && !question.isBlank() && question.length() <= MAX_QUESTION_LENGTH));
    }

    private SimilarCaseResult dummyResult(List<RankedCase> candidates) {
        List<SimilarCaseView> views = candidates.stream()
                .map(item -> new SimilarCaseView("【ダミー】条件の近い合意済み事例です。",
                        List.of("大切にしたいことについて、優先したい点を教えてください。")))
                .toList();
        return new SimilarCaseResult(true, "", views);
    }

    private record RankedCase(LocalDateTime updatedAt, SimilarCaseProfile profile, Set<String> tags) {
    }

    private record CaseInput(String archetype, String budgetBand, List<String> tags) {
    }

    private record RecommendationText(String summary, List<String> suggestedQuestions) {
    }
}
