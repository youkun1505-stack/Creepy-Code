package com.creepycode.plan.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import com.creepycode.plan.entity.PlanRevision;

/**
 * プランの修正履歴（T-12 PLAN_REVISIONS）の Repository。
 */
@Repository
public interface PlanRevisionRepository extends JpaRepository<PlanRevision, Long> {
}
