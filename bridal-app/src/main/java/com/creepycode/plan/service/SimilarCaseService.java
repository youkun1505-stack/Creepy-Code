package com.creepycode.plan.service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.springframework.stereotype.Service;

import com.creepycode.hearing.entity.AiChatMessage;
import com.creepycode.hearing.entity.OnboardingAnswer;
import com.creepycode.hearing.repository.AiChatMessageRepository;
import com.creepycode.hearing.repository.ArchetypeMasterRepository;
import com.creepycode.hearing.repository.OnboardingAnswerRepository;
import com.creepycode.plan.dto.SimilarCaseView;
import com.creepycode.plan.entity.Plan;
import com.creepycode.plan.entity.PlanStatus;
import com.creepycode.plan.repository.PlanRepository;

/** 過去の合意済みプランと会話履歴から、類似事例を上位3件まで抽出する。 */
@Service
public class SimilarCaseService {

    static final int MAX_CASES = 3;
    static final int MIN_SCORE = 30;

    private final PlanRepository planRepository;
    private final OnboardingAnswerRepository answerRepository;
    private final AiChatMessageRepository chatRepository;
    private final ArchetypeMasterRepository archetypeRepository;

    public SimilarCaseService(PlanRepository planRepository, OnboardingAnswerRepository answerRepository,
            AiChatMessageRepository chatRepository, ArchetypeMasterRepository archetypeRepository) {
        this.planRepository = planRepository;
        this.answerRepository = answerRepository;
        this.chatRepository = chatRepository;
        this.archetypeRepository = archetypeRepository;
    }

    public List<SimilarCaseView> findCases(Long customerId, Long planId) {
        if (customerId == null || planId == null) {
            return List.of();
        }
        OnboardingAnswer current = answerRepository.findFirstByUserIdOrderByCreatedAtDesc(customerId).orElse(null);
        if (current == null) {
            return List.of();
        }

        List<SimilarCaseView> cases = new ArrayList<>();
        for (Plan candidate : planRepository.findAll()) {
            if (candidate.getStatus() != PlanStatus.AGREED || candidate.getPlanId().equals(planId)) {
                continue;
            }
            OnboardingAnswer candidateAnswer = candidate.getAnswerId() == null ? null
                    : answerRepository.findById(candidate.getAnswerId()).orElse(null);
            if (candidateAnswer == null) {
                continue;
            }
            int score = calculateScore(current, candidateAnswer);
            if (score >= MIN_SCORE) {
                cases.add(new SimilarCaseView(score, describeArchetype(candidateAnswer),
                        describeBudget(candidateAnswer), matchingPoints(current, candidateAnswer),
                        conversationPoints(candidate.getUserId())));
            }
        }
        return cases.stream()
                .sorted(Comparator.comparingInt(SimilarCaseView::score).reversed())
                .limit(MAX_CASES)
                .toList();
    }

    static int calculateScore(OnboardingAnswer current, OnboardingAnswer candidate) {
        int score = 0;
        if (current.getArchetypeId() != null
                && current.getArchetypeId().equals(candidate.getArchetypeId())) {
            score += 30;
        }

        double decided = overlapRatio(splitTags(current.getDecidedTags()), splitTags(candidate.getDecidedTags()));
        score += (int) Math.round(decided * 30);
        double undecided = overlapRatio(splitTags(current.getUndecidedTags()),
                splitTags(candidate.getUndecidedTags()));
        score += (int) Math.round(undecided * 20);

        if (current.getBudget() != null && candidate.getBudget() != null) {
            double difference = Math.abs((double) current.getBudget() - candidate.getBudget());
            double ratio = difference / Math.max((double) current.getBudget(), 1);
            score += (int) Math.round(Math.max(0, 1 - ratio) * 20);
        }
        return Math.min(100, score);
    }

    static double overlapRatio(Set<String> left, Set<String> right) {
        if (left.isEmpty() && right.isEmpty()) {
            return 0;
        }
        Set<String> intersection = new HashSet<>(left);
        intersection.retainAll(right);
        Set<String> union = new HashSet<>(left);
        union.addAll(right);
        return union.isEmpty() ? 0 : (double) intersection.size() / union.size();
    }

    static Set<String> splitTags(String tags) {
        if (tags == null || tags.isBlank()) {
            return Set.of();
        }
        Set<String> result = new LinkedHashSet<>();
        for (String tag : tags.split(",")) {
            String value = tag.strip().toLowerCase(Locale.ROOT);
            if (!value.isEmpty()) {
                result.add(value);
            }
        }
        return result;
    }

    private List<String> matchingPoints(OnboardingAnswer current, OnboardingAnswer candidate) {
        List<String> points = new ArrayList<>();
        if (current.getArchetypeId() != null
                && current.getArchetypeId().equals(candidate.getArchetypeId())) {
            points.add("理想のカップル像が一致");
        }
        Set<String> decided = new HashSet<>(splitTags(current.getDecidedTags()));
        decided.retainAll(splitTags(candidate.getDecidedTags()));
        if (!decided.isEmpty()) {
            points.add("こだわりが一致：" + String.join("、", decided));
        }
        Set<String> undecided = new HashSet<>(splitTags(current.getUndecidedTags()));
        undecided.retainAll(splitTags(candidate.getUndecidedTags()));
        if (!undecided.isEmpty()) {
            points.add("決められないことが一致：" + String.join("、", undecided));
        }
        if (points.isEmpty()) {
            points.add("予算や回答傾向が近い");
        }
        return points;
    }

    private String describeArchetype(OnboardingAnswer answer) {
        if (answer.getArchetypeId() == null) {
            return "理想のカップル像：未回答";
        }
        return archetypeRepository.findById(answer.getArchetypeId())
                .map(master -> "理想のカップル像：" + master.getName())
                .orElse("理想のカップル像：未回答");
    }

    private String describeBudget(OnboardingAnswer answer) {
        if (answer.getBudget() == null) {
            return "予算：未定";
        }
        if (answer.getBudget() % 10_000 == 0) {
            return "予算：" + (answer.getBudget() / 10_000) + "万円";
        }
        return "予算：" + String.format(Locale.JAPAN, "%,d", answer.getBudget()) + "円";
    }

    private List<String> conversationPoints(Long candidateUserId) {
        if (candidateUserId == null) {
            return List.of();
        }
        List<String> points = new ArrayList<>();
        for (AiChatMessage message : chatRepository
                .findByUserIdOrderByCreatedAtAscMessageIdAsc(candidateUserId)) {
            if (!AiChatMessage.ROLE_USER.equals(message.getRole())) {
                continue;
            }
            String text = message.getContent() == null ? "" : message.getContent().strip();
            if (!text.isEmpty()) {
                int end = Math.min(text.length(), 40);
                points.add(text.substring(0, end) + (text.length() > 40 ? "…" : ""));
            }
            if (points.size() >= 2) {
                break;
            }
        }
        return points;
    }
}
