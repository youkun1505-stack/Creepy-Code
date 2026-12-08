package com.creepycode.plan.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import com.creepycode.hearing.entity.AiChatMessage;
import com.creepycode.hearing.entity.OnboardingAnswer;
import com.creepycode.hearing.repository.AiChatMessageRepository;
import com.creepycode.hearing.repository.ArchetypeMasterRepository;
import com.creepycode.hearing.repository.OnboardingAnswerRepository;
import com.creepycode.plan.dto.SimilarCaseView;
import com.creepycode.plan.entity.Plan;
import com.creepycode.plan.entity.PlanStatus;
import com.creepycode.plan.repository.PlanRepository;

class SimilarCaseServiceTest {

    private static final Long CUSTOMER_ID = 1L;
    private static final Long PLAN_ID = 10L;

    @Test
    void 合意済みの近い事例だけを類似度順に返す() {
        PlanRepository planRepository = mock(PlanRepository.class);
        OnboardingAnswerRepository answerRepository = mock(OnboardingAnswerRepository.class);
        AiChatMessageRepository chatRepository = mock(AiChatMessageRepository.class);
        ArchetypeMasterRepository archetypeRepository = mock(ArchetypeMasterRepository.class);
        SimilarCaseService service = new SimilarCaseService(planRepository, answerRepository,
                chatRepository, archetypeRepository);

        OnboardingAnswer current = answer(7L, "ナチュラル,和", "予算,式場", 3_000_000);
        OnboardingAnswer best = answer(7L, "ナチュラル,和", "予算,式場", 3_200_000);
        OnboardingAnswer second = answer(8L, "ナチュラル", "式場", 5_000_000);

        when(answerRepository.findFirstByUserIdOrderByCreatedAtDesc(CUSTOMER_ID))
                .thenReturn(Optional.of(current));
        when(answerRepository.findById(11L)).thenReturn(Optional.of(best));
        when(answerRepository.findById(12L)).thenReturn(Optional.of(second));

        Plan currentPlan = plan(PLAN_ID, CUSTOMER_ID, 10L);
        Plan first = plan(11L, 2L, 11L);
        Plan secondPlan = plan(12L, 3L, 12L);
        for (Plan plan : List.of(currentPlan, first, secondPlan)) {
            plan.setStatus(PlanStatus.AGREED);
        }
        when(planRepository.findAll()).thenReturn(List.of(secondPlan, currentPlan, first));
        when(chatRepository.findByUserIdOrderByCreatedAtAscMessageIdAsc(2L))
                .thenReturn(List.of(chat("式場の雰囲気を相談しました")));

        List<SimilarCaseView> cases = service.findCases(CUSTOMER_ID, PLAN_ID);

        assertThat(cases).isNotEmpty();
        assertThat(cases.get(0).matchingPoints()).anyMatch(point -> point.contains("理想のカップル像"));
        assertThat(cases.get(0).conversationPoints()).contains("式場の雰囲気を相談しました");
    }

    @Test
    void 類似条件が無ければ空を返す() {
        PlanRepository planRepository = mock(PlanRepository.class);
        OnboardingAnswerRepository answerRepository = mock(OnboardingAnswerRepository.class);
        AiChatMessageRepository chatRepository = mock(AiChatMessageRepository.class);
        ArchetypeMasterRepository archetypeRepository = mock(ArchetypeMasterRepository.class);
        SimilarCaseService service = new SimilarCaseService(planRepository, answerRepository,
                chatRepository, archetypeRepository);

        OnboardingAnswer current = answer(7L, "", "", 3_000_000);
        when(answerRepository.findFirstByUserIdOrderByCreatedAtDesc(CUSTOMER_ID))
                .thenReturn(Optional.of(current));
        when(planRepository.findAll()).thenReturn(List.of());

        assertThat(service.findCases(CUSTOMER_ID, PLAN_ID)).isEmpty();
    }

    private OnboardingAnswer answer(Long archetypeId, String decided, String undecided, Integer budget) {
        OnboardingAnswer answer = new OnboardingAnswer();
        answer.setArchetypeId(archetypeId);
        answer.setDecidedTags(decided);
        answer.setUndecidedTags(undecided);
        answer.setBudget(budget);
        return answer;
    }

    private Plan plan(Long planId, Long customerId, Long answerId) {
        Plan plan = new Plan();
        plan.setPlanId(planId);
        plan.setUserId(customerId);
        plan.setAnswerId(answerId);
        return plan;
    }

    private AiChatMessage chat(String content) {
        AiChatMessage message = new AiChatMessage();
        message.setRole(AiChatMessage.ROLE_USER);
        message.setContent(content);
        return message;
    }
}
