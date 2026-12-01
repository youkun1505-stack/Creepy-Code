package com.creepycode.evaluation.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import com.creepycode.evaluation.entity.PlannerEvaluation;

/**
 * プランナーごとの満足度評価（T-11 PLANNER_EVALUATIONS）の DB アクセス。
 */
public interface PlannerEvaluationRepository extends JpaRepository<PlannerEvaluation, Long> {

    /**
     * プランごとに、いちばん新しい評価（EVAL_SEQ がいちばん大きい行）だけを返す。
     * 再評価があるプランは、最後の評価だけを数えるため（管理者ダッシュボードの満足度の平均）。
     */
    @Query("select e from PlannerEvaluation e where e.evalSeq = "
            + "(select max(e2.evalSeq) from PlannerEvaluation e2 where e2.planId = e.planId)")
    List<PlannerEvaluation> findLatestPerPlan();
}
