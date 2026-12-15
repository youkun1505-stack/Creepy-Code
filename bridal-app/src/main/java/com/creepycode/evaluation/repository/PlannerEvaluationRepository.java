package com.creepycode.evaluation.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.creepycode.evaluation.entity.PlannerEvaluation;

/**
 * プランナーごとの満足度評価（T-11 PLANNER_EVALUATIONS）の DB アクセス。
 */
public interface PlannerEvaluationRepository extends JpaRepository<PlannerEvaluation, Long> {

    /** そのプランのいちばん新しい評価（EVAL_SEQ がいちばん大きい行）を返す。評価が1件も無いときは空。前回の評価を画面に出すために使う。 */
    Optional<PlannerEvaluation> findFirstByPlanIdOrderByEvalSeqDesc(Long planId);

    /**
     * プランごとに、いちばん新しい評価（EVAL_SEQ がいちばん大きい行）だけを返す。
     * 再評価があるプランは、最後の評価だけを数えるため（管理者ダッシュボードの満足度の平均）。
     */
    @Query("select e from PlannerEvaluation e where e.evalSeq = "
            + "(select max(e2.evalSeq) from PlannerEvaluation e2 where e2.planId = e.planId)")
    List<PlannerEvaluation> findLatestPerPlan();

    /** そのプランの評価の枝番のいちばん大きい値を返す（評価が1件も無いときは NULL）。新しい枝番を決めるために使う。 */
    @Query("select max(e.evalSeq) from PlannerEvaluation e where e.planId = :planId")
    Integer findMaxEvalSeqByPlanId(@Param("planId") Long planId);
}
