package com.creepycode.evaluation.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.creepycode.evaluation.entity.EvalComment;

/**
 * プランナー評価のコメント（T-14 EVAL_COMMENTS）の DB アクセス。
 */
public interface EvalCommentRepository extends JpaRepository<EvalComment, Long> {

    /** そのプランナー評価に付いたコメントのうち、いちばん新しい1件を返す。コメントが無いときは空。 */
    Optional<EvalComment> findFirstByEvalIdOrderByCommentIdDesc(Long evalId);
}
