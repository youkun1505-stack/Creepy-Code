package com.creepycode.plan.service;

import java.util.Comparator;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.creepycode.auth.entity.User;
import com.creepycode.auth.repository.UserRepository;
import com.creepycode.plan.dto.PlannerPlanRow;
import com.creepycode.plan.entity.Plan;
import com.creepycode.plan.entity.PlanStatus;
import com.creepycode.plan.repository.PlanRepository;

/**
 * プランナーダッシュボード（P-15）に出す、担当プランの一覧を作る。
 */
@Service
public class PlannerDashboardService {

    private static final Logger LOGGER = LoggerFactory.getLogger(PlannerDashboardService.class);

    private static final String UNKNOWN_CUSTOMER_NAME = "（不明）";

    private final PlanRepository planRepository;
    private final UserRepository userRepository;

    public PlannerDashboardService(PlanRepository planRepository, UserRepository userRepository) {
        this.planRepository = planRepository;
        this.userRepository = userRepository;
    }

    /**
     * そのプランナーが担当するプランを一覧にする。担当が無いときは空の一覧。
     * 詳細プランの作成待ち（PLANNER_PREPARING）のプランを上に、それ以外は更新日時の新しい順のまま並べる。
     * お客様が見つからない（削除済みなど）ときは、名前を「（不明）」にして一覧には残す。
     */
    @Transactional(readOnly = true)
    public List<PlannerPlanRow> findPlans(Long plannerId) {
        return planRepository.findByPlannerIdOrderByUpdatedAtDesc(plannerId).stream()
                .sorted(Comparator.comparing((Plan plan) -> plan.getStatus() != PlanStatus.PLANNER_PREPARING))
                .map(this::toRow)
                .toList();
    }

    private PlannerPlanRow toRow(Plan plan) {
        return new PlannerPlanRow(plan.getPlanId(), customerName(plan), plan.getStatus().getPlannerLabel(), plan.getUpdatedAt());
    }

    private String customerName(Plan plan) {
        return userRepository.findById(plan.getUserId())
                .filter(user -> user.getDeletedAt() == null)
                .map(User::getName)
                .orElseGet(() -> {
                    LOGGER.warn("プランのお客様が見つかりません（planId={}、userId={}）", plan.getPlanId(), plan.getUserId());
                    return UNKNOWN_CUSTOMER_NAME;
                });
    }
}
