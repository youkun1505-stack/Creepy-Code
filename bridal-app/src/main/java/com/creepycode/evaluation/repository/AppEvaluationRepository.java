package com.creepycode.evaluation.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.creepycode.evaluation.entity.AppEvaluation;

/**
 * アプリ満足度（T-13 APP_EVALUATIONS）の DB アクセス。
 */
public interface AppEvaluationRepository extends JpaRepository<AppEvaluation, Long> {

    /** そのプランのいちばん新しいアプリ評価（EVAL_SEQ がいちばん大きい行）を返す。評価が1件も無いときは空。前回の評価を画面に出すために使う。 */
    Optional<AppEvaluation> findFirstByPlanIdOrderByEvalSeqDesc(Long planId);

    /** そのプランのアプリ評価の枝番のいちばん大きい値を返す（評価が1件も無いときは NULL）。新しい枝番を決めるために使う。 */
    @Query("select max(e.evalSeq) from AppEvaluation e where e.planId = :planId")
    Integer findMaxEvalSeqByPlanId(@Param("planId") Long planId);
}
