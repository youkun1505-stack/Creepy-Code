package com.creepycode.plan.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.creepycode.common.ai.AiClient;
import com.creepycode.common.exception.AiException;
import com.creepycode.hearing.repository.OnboardingAnswerRepository;
import com.creepycode.plan.dto.SimilarCaseCandidate;
import com.creepycode.plan.dto.SimilarCaseProfile;
import com.creepycode.plan.dto.SimilarCaseResult;
import com.creepycode.plan.entity.Plan;
import com.creepycode.plan.entity.PlanStatus;
import com.creepycode.plan.repository.PlanRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

@ExtendWith(MockitoExtension.class)
class SimilarCaseServiceTest {

    private static final Long TARGET_PLAN_ID = 101L;
    private static final Long TARGET_USER_ID = 1001L;
    private static final Long TARGET_ANSWER_ID = 2001L;
    private static final LocalDate TARGET_DATE = LocalDate.of(2027, 5, 1);
    private static final LocalDateTime UPDATED_AT = LocalDateTime.of(2026, 12, 1, 10, 0);

    @Mock
    private PlanRepository planRepository;

    @Mock
    private OnboardingAnswerRepository answerRepository;

    @Mock
    private AiClient aiClient;

    private SimilarCaseService service;

    @BeforeEach
    void setUp() {
        service = new SimilarCaseService(planRepository, answerRepository, aiClient, new ObjectMapper());
    }

    @Test
    void 合意済みの別顧客の構造化情報から上位5件を選び個人情報や会話をAIに渡さない() throws Exception {
        SimilarCaseProfile target = profile(3L, "家族や親しい人と", 3_000_000, TARGET_DATE,
                "会場,料理", "写真・映像");
        when(answerRepository.findSimilarCaseProfile(TARGET_ANSWER_ID, TARGET_USER_ID))
                .thenReturn(Optional.of(target));
        List<SimilarCaseCandidate> candidates = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            String undecidedTags = i == 0 ? "会場,料理,OTHER_CHAT_PRIVATE_MARKER" : "会場,料理";
            String decidedTags = i == 0 ? "写真・映像,OTHER_CUSTOMER_PRIVATE_MARKER" : "写真・映像";
            candidates.add(candidate(3L, "家族や親しい人と", 3_000_000 + i * 100_000,
                    TARGET_DATE.plusDays(i), undecidedTags, decidedTags, UPDATED_AT.plusDays(i)));
        }
        when(planRepository.findSimilarCases(TARGET_PLAN_ID, TARGET_USER_ID, PlanStatus.AGREED))
                .thenReturn(candidates);
        when(aiClient.generate(anyString(), anyString(), any(Duration.class))).thenReturn(response(5));

        SimilarCaseResult result = service.findForPlan(targetPlan());

        assertThat(result.available()).isTrue();
        assertThat(result.cases()).hasSize(5);
        ArgumentCaptor<String> input = ArgumentCaptor.forClass(String.class);
        verify(aiClient).generate(anyString(), input.capture(), any(Duration.class));
        JsonNode safeInput = new ObjectMapper().readTree(input.getValue());
        assertThat(safeInput).hasSize(5);
        assertThat(input.getValue())
                .contains("家族や親しい人と", "会場", "300〜350万円")
                .doesNotContain("CHAT_PRIVATE_MARKER", "OTHER_CHAT_PRIVATE_MARKER",
                        "OTHER_CUSTOMER_PRIVATE_MARKER", TARGET_USER_ID.toString(),
                        TARGET_PLAN_ID.toString(), TARGET_ANSWER_ID.toString(), "2027-05-01", "3,000,000");
        verify(planRepository).findSimilarCases(TARGET_PLAN_ID, TARGET_USER_ID, PlanStatus.AGREED);
    }

    @Test
    void 候補はアーキタイプタグ予算希望日の順に並び同点は更新日時で決める() throws Exception {
        SimilarCaseProfile target = profile(3L, "家族や親しい人と", 3_000_000, TARGET_DATE,
                "会場,料理", "写真・映像");
        when(answerRepository.findSimilarCaseProfile(TARGET_ANSWER_ID, TARGET_USER_ID))
                .thenReturn(Optional.of(target));
        List<SimilarCaseCandidate> candidates = List.of(
                candidate(4L, "落ち着いた式", 3_000_000, TARGET_DATE, "会場,料理", "",
                        UPDATED_AT.plusDays(20)),
                candidate(3L, "家族や親しい人と", 3_500_000, TARGET_DATE, "会場", "",
                        UPDATED_AT.plusDays(1)),
                candidate(3L, "家族や親しい人と", 3_500_000, TARGET_DATE, "会場", "",
                        UPDATED_AT.plusDays(2)),
                candidate(3L, "家族や親しい人と", 4_000_000, TARGET_DATE, "会場,料理", "",
                        UPDATED_AT.plusDays(3)),
                candidate(3L, "家族や親しい人と", 3_500_000, TARGET_DATE.plusDays(1), "会場", "",
                        UPDATED_AT.plusDays(4)));
        when(planRepository.findSimilarCases(TARGET_PLAN_ID, TARGET_USER_ID, PlanStatus.AGREED))
                .thenReturn(candidates);
        when(aiClient.generate(anyString(), anyString(), any(Duration.class))).thenReturn(response(5));

        service.findForPlan(targetPlan());

        ArgumentCaptor<String> input = ArgumentCaptor.forClass(String.class);
        verify(aiClient).generate(anyString(), input.capture(), any(Duration.class));
        JsonNode cases = new ObjectMapper().readTree(input.getValue());
        assertThat(cases.get(0).get("budgetBand").asText()).isEqualTo("400〜450万円");
        assertThat(cases.get(1).get("budgetBand").asText()).isEqualTo("350〜400万円");
        assertThat(cases.get(2).get("budgetBand").asText()).isEqualTo("350〜400万円");
        assertThat(cases.get(4).get("archetype").asText()).isEqualTo("落ち着いた式");
        assertThat(cases.get(0).get("tags").toString()).isEqualTo("[\"会場\",\"料理\"]");
        assertThat(cases.get(1).get("tags").toString()).isEqualTo("[\"会場\"]");
        assertThat(cases.get(4).get("tags").toString()).isEqualTo("[\"会場\",\"料理\"]");
    }

    @Test
    void AIに失敗したときは個人情報を出さず類似事例だけを利用不可にする() {
        when(answerRepository.findSimilarCaseProfile(TARGET_ANSWER_ID, TARGET_USER_ID))
                .thenReturn(Optional.of(profile(3L, "家族や親しい人と", 3_000_000, TARGET_DATE,
                        "会場", "")));
        when(planRepository.findSimilarCases(TARGET_PLAN_ID, TARGET_USER_ID, PlanStatus.AGREED))
                .thenReturn(List.of(candidate(3L, "家族や親しい人と", 3_000_000, TARGET_DATE,
                        "会場", "", UPDATED_AT)));
        when(aiClient.generate(anyString(), anyString(), any(Duration.class)))
                .thenThrow(new AiException("AI failure"));

        SimilarCaseResult result = service.findForPlan(targetPlan());

        assertThat(result.available()).isFalse();
        assertThat(result.cases()).isEmpty();
        assertThat(result.message()).contains("類似事例を表示できませんでした");
    }

    @Test
    void 類似事例がないときはAIを呼ばず案内する() {
        when(answerRepository.findSimilarCaseProfile(TARGET_ANSWER_ID, TARGET_USER_ID))
                .thenReturn(Optional.of(profile(3L, "家族や親しい人と", 3_000_000, TARGET_DATE,
                        "会場", "")));
        when(planRepository.findSimilarCases(TARGET_PLAN_ID, TARGET_USER_ID, PlanStatus.AGREED))
                .thenReturn(List.of());

        SimilarCaseResult result = service.findForPlan(targetPlan());

        assertThat(result.available()).isTrue();
        assertThat(result.cases()).isEmpty();
        assertThat(result.message()).contains("条件に近い合意済み");
        verify(aiClient, never()).generate(anyString(), anyString(), any(Duration.class));
    }

    @Test
    void 対象の構造化情報が無いときは候補もAIも読み込まない() {
        when(answerRepository.findSimilarCaseProfile(TARGET_ANSWER_ID, TARGET_USER_ID)).thenReturn(Optional.empty());

        SimilarCaseResult result = service.findForPlan(targetPlan());

        assertThat(result.available()).isTrue();
        assertThat(result.cases()).isEmpty();
        verify(planRepository, never()).findSimilarCases(any(), any(), any());
        verify(aiClient, never()).generate(anyString(), anyString(), any(Duration.class));
    }

    private Plan targetPlan() {
        Plan plan = new Plan();
        plan.setPlanId(TARGET_PLAN_ID);
        plan.setUserId(TARGET_USER_ID);
        plan.setAnswerId(TARGET_ANSWER_ID);
        plan.setStatus(PlanStatus.PLANNER_PREPARING);
        plan.setUpdatedAt(UPDATED_AT);
        return plan;
    }

    private SimilarCaseProfile profile(Long archetypeId, String archetypeName, Integer budget,
            LocalDate desiredDate, String undecidedTags, String decidedTags) {
        return new SimilarCaseProfile(archetypeId, archetypeName, budget, desiredDate, undecidedTags, decidedTags);
    }

    private SimilarCaseCandidate candidate(Long archetypeId, String archetypeName, Integer budget,
            LocalDate desiredDate, String undecidedTags, String decidedTags, LocalDateTime updatedAt) {
        return new SimilarCaseCandidate(updatedAt, archetypeId, archetypeName, budget, desiredDate,
                undecidedTags, decidedTags);
    }

    private String response(int count) {
        List<String> entries = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            entries.add("{\"summary\":\"匿名の事例です\",\"suggestedQuestions\":[\"大切にしたい点を教えてください\"]}");
        }
        return "[" + String.join(",", entries) + "]";
    }
}
