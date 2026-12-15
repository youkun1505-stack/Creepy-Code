package com.creepycode.evaluation.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.creepycode.evaluation.entity.EvalComment;

/**
 * プランナー評価のコメント（T-14 EVAL_COMMENTS）の DB アクセス。
 */
public interface EvalCommentRepository extends JpaRepository<EvalComment, Long> {
}
