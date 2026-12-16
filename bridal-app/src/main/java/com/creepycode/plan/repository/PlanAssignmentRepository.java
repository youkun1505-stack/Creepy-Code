package com.creepycode.plan.repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.creepycode.plan.entity.PlanAssignment;

/**
 * プランの担当プランナー割り当て・交代履歴（T-17 PLAN_ASSIGNMENTS）の DB アクセス。
 */
public interface PlanAssignmentRepository extends JpaRepository<PlanAssignment, Long> {

    /** いま担当している履歴（UNASSIGNED_AT が NULL）を取り出す。 */
    Optional<PlanAssignment> findFirstByPlanIdAndUnassignedAtIsNullOrderByAssignedAtDescAssignmentIdDesc(Long planId);

    /** 指定プランの割り当て履歴を、割り当て日時の古い順に取り出す。 */
    List<PlanAssignment> findByPlanIdOrderByAssignedAtAscAssignmentIdAsc(Long planId);

    /** 既存の担当中の履歴を閉じる（UNASSIGNED_AT を入れる）。交代や再割り当ての直前に呼ぶ。 */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update PlanAssignment a set a.unassignedAt = :now where a.planId = :planId and a.unassignedAt is null")
    int closeActiveAssignments(@Param("planId") Long planId, @Param("now") LocalDateTime now);
}
