package com.creepycode.plan.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.creepycode.plan.entity.Plan;
import com.creepycode.plan.entity.PlanStatus;

/**
 * プラン（T-04 PLANS）の DB アクセス。
 */
public interface PlanRepository extends JpaRepository<Plan, Long> {

    /** その顧客の、いちばん新しいプランを探す（作り直しは同じ行で行うので、ふつうは1件だけ）。 */
    Optional<Plan> findFirstByUserIdOrderByCreatedAtDesc(Long userId);

    /** その担当プランナーのプランを、更新日時の新しい順に取り出す（担当が無いときは空）。 */
    List<Plan> findByPlannerIdOrderByUpdatedAtDesc(Long plannerId);

    /** 指定のステータスのプランの件数を返す（管理者ダッシュボードの担当未定のプラン数と、プランナー管理のアサイン中の件数に使う）。 */
    long countByStatus(PlanStatus status);

    /** 担当プランナーが指定された人たちのプランを、まとめて取り出す（管理者のプランナー管理で件数を数えるため）。 */
    List<Plan> findByPlannerIdIn(Collection<Long> plannerIds);

    /** その状態のプランを、更新日時の古い順に取り出す（管理者の担当割り当ての一覧で、古いものから並べるため）。 */
    List<Plan> findByStatusOrderByUpdatedAtAsc(PlanStatus status);

    /** プランIDと顧客IDに一致するプランを取得する。 */
    Optional<Plan> findByPlanIdAndUserId(Long planId, Long userId);
}
