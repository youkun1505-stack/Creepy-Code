package com.creepycode.admin.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.creepycode.plan.entity.Plan;

/**
 * 管理者の画面（P-19 の会員詳細など）で使うプラン（T-04 PLANS）の問い合わせ。
 * PlanRepository（プラン側の担当）は変えず、管理者側で必要な問い合わせだけをここに置く。
 */
public interface AdminPlanRepository extends JpaRepository<Plan, Long> {

    /** その顧客のプランを、更新日時の新しい順に取り出す（過去のプランも含む。同じ日時なら、プラン番号の大きい順）。 */
    List<Plan> findByUserIdOrderByUpdatedAtDescPlanIdDesc(Long userId);
}
