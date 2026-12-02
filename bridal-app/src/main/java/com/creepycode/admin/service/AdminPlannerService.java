package com.creepycode.admin.service;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.creepycode.admin.dto.PlannerLoadRow;
import com.creepycode.admin.dto.PlannerOverview;
import com.creepycode.auth.entity.User;
import com.creepycode.auth.entity.UserRole;
import com.creepycode.auth.repository.UserRepository;
import com.creepycode.plan.entity.Plan;
import com.creepycode.plan.entity.PlanStatus;
import com.creepycode.plan.repository.PlanRepository;

/**
 * 管理者のプランナー管理（P-23）の一覧（プランナーごとの担当件数と稼働状況）を作る。
 */
@Service
public class AdminPlannerService {

    /**
     * 表の状態の列。プランナーが担当してから来る状態だけを出す。
     * PLANNER_ASSIGNING は、まだ担当プランナーが決まっていないので列に入れず、件数は別に出す。
     */
    public static final List<PlanStatus> STATUS_COLUMNS =
            List.of(PlanStatus.PLANNER_PREPARING, PlanStatus.CUSTOMER_REVIEWING, PlanStatus.AGREED);

    private final UserRepository userRepository;
    private final PlanRepository planRepository;

    public AdminPlannerService(UserRepository userRepository, PlanRepository planRepository) {
        this.userRepository = userRepository;
        this.planRepository = planRepository;
    }

    /**
     * プランナー全員の担当件数と状態ごとの件数を作る。担当が0件のプランナーも、全状態0で行に出す。
     * 検索は、プランナー一覧と担当プランの一覧（まとめて）の2回で済ませる。
     */
    @Transactional(readOnly = true)
    public PlannerOverview findOverview() {
        List<User> planners = userRepository.findByRoleAndDeletedAtIsNullOrderByUserIdAsc(UserRole.PLANNER);
        Map<Long, List<Plan>> plansByPlanner = findPlansByPlanner(planners);
        List<PlannerLoadRow> rows = planners.stream()
                .map(planner -> toRow(planner, plansByPlanner.getOrDefault(planner.getUserId(), List.of())))
                .toList();
        long assigningCount = planRepository.countByStatus(PlanStatus.PLANNER_ASSIGNING);
        return new PlannerOverview(STATUS_COLUMNS, rows, assigningCount);
    }

    /** プランナーが1人もいないときは DB に行かず、空の対応表を返す。 */
    private Map<Long, List<Plan>> findPlansByPlanner(List<User> planners) {
        if (planners.isEmpty()) {
            return Map.of();
        }
        List<Long> plannerIds = planners.stream().map(User::getUserId).toList();
        return planRepository.findByPlannerIdIn(plannerIds).stream()
                .collect(Collectors.groupingBy(Plan::getPlannerId));
    }

    /**
     * 1人のプランナーの担当プラン（どの状態も）を状態ごとに数えて、1行にする。
     * 担当中の件数は、準備中とお客様確認中の合計（合意済みは数えない）。
     */
    private PlannerLoadRow toRow(User planner, List<Plan> plans) {
        Map<PlanStatus, Integer> countByStatus = new EnumMap<>(PlanStatus.class);
        for (Plan plan : plans) {
            if (plan.getStatus() != null) {
                countByStatus.merge(plan.getStatus(), 1, Integer::sum);
            }
        }
        int activeCount = countByStatus.getOrDefault(PlanStatus.PLANNER_PREPARING, 0)
                + countByStatus.getOrDefault(PlanStatus.CUSTOMER_REVIEWING, 0);
        return new PlannerLoadRow(planner.getName(), activeCount, countByStatus);
    }
}
