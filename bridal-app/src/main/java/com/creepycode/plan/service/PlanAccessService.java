package com.creepycode.plan.service;

import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.creepycode.auth.entity.UserRole;
import com.creepycode.auth.repository.UserRepository;
import com.creepycode.plan.entity.Plan;
import com.creepycode.plan.repository.PlanRepository;

/**
 * プランを見てよい人（顧客本人・今の担当プランナー）を確かめる共通の入り口。
 *
 * 画面表示・編集・チャット・AI への材料づくりはすべてここを通り、次を満たさない場合は
 * 存在しないプランと区別せず同じ結果（空または PlanNotFoundException / 404）を返す。
 * - 顧客本人の場合：削除されていない CUSTOMER であり、プランの userId が一致すること
 * - 担当プランナーの場合：削除されていない PLANNER であり、プランの現在の plannerId が一致すること
 *   （担当未定・交代後の元担当・削除されたプランナーは許可しない）
 */
@Service
@Transactional(readOnly = true)
public class PlanAccessService {

    private final PlanRepository planRepository;
    private final UserRepository userRepository;

    public PlanAccessService(PlanRepository planRepository, UserRepository userRepository) {
        this.planRepository = planRepository;
        this.userRepository = userRepository;
    }

    /**
     * 顧客本人のいちばん新しいプランを返す。削除済み・顧客以外の利用者・プランが無い場合は空。
     */
    public Optional<Plan> findCustomerLatestPlan(Long customerId) {
        if (!isActiveUser(customerId, UserRole.CUSTOMER)) {
            return Optional.empty();
        }
        return planRepository.findFirstByUserIdOrderByCreatedAtDesc(customerId);
    }

    /**
     * 顧客本人のいちばん新しいプランを返す。削除済み・顧客以外・プランが無い場合は PlanNotFoundException。
     */
    public Plan requireCustomerLatestPlan(Long customerId) {
        return findCustomerLatestPlan(customerId).orElseThrow(PlanNotFoundException::new);
    }

    /**
     * 指定された planId が顧客本人のプランであることを確かめて返す。
     * 他人のプラン・存在しないプラン・削除済み／顧客以外の利用者は PlanNotFoundException。
     */
    public Plan requireCustomerPlan(Long customerId, Long planId) {
        if (planId == null || !isActiveUser(customerId, UserRole.CUSTOMER)) {
            throw new PlanNotFoundException();
        }
        return planRepository.findByPlanIdAndUserId(planId, customerId)
                .orElseThrow(PlanNotFoundException::new);
    }

    /**
     * 指定された planId の現在の担当プランナーであることを確かめて返す。
     * 担当外・担当未定・交代後の元担当・存在しないプラン・削除済み／プランナー以外の利用者は PlanNotFoundException。
     */
    public Plan requireAssignedPlan(Long plannerId, Long planId) {
        if (planId == null || !isActiveUser(plannerId, UserRole.PLANNER)) {
            throw new PlanNotFoundException();
        }
        return planRepository.findById(planId)
                .filter(plan -> plannerId.equals(plan.getPlannerId()))
                .orElseThrow(PlanNotFoundException::new);
    }

    /**
     * 担当プランナーの担当プラン一覧を、更新日時の新しい順で返す。
     * 削除済み・プランナー以外の利用者の場合は空の一覧を返す。
     */
    public List<Plan> findAssignedPlans(Long plannerId) {
        if (!isActiveUser(plannerId, UserRole.PLANNER)) {
            return List.of();
        }
        return planRepository.findByPlannerIdOrderByUpdatedAtDesc(plannerId);
    }

    /**
     * 削除されていない CUSTOMER かどうかを返す。
     */
    public boolean isActiveCustomer(Long customerId) {
        return isActiveUser(customerId, UserRole.CUSTOMER);
    }

    private boolean isActiveUser(Long userId, UserRole role) {
        if (userId == null) {
            return false;
        }
        return userRepository.findByUserIdAndRoleAndDeletedAtIsNull(userId, role).isPresent();
    }
}
