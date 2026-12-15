package com.creepycode.evaluation.entity;

import java.time.LocalDateTime;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * プランナー評価に付いた任意コメント（T-14 EVAL_COMMENTS）。1つのプランナー評価につき1件まで。
 * 列の名前と型は db/01_create_tables.sql の定義に合わせる（テーブルの定義は変えない）。
 */
@Entity
@Table(name = "eval_comments")
public class EvalComment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long commentId;

    // コメントが紐づくプランナー評価（PLANNER_EVALUATIONS.EVAL_ID）
    private Long evalId;

    // 顧客が書いたコメント本文
    private String commentText;

    private LocalDateTime createdAt;

    /** JPA が使うための引数なしの作成。 */
    protected EvalComment() {
    }

    /** 新しいコメントの行を作る（COMMENT_ID は保存時に決まる）。 */
    public EvalComment(Long evalId, String commentText, LocalDateTime createdAt) {
        this.evalId = evalId;
        this.commentText = commentText;
        this.createdAt = createdAt;
    }

    public Long getCommentId() {
        return commentId;
    }

    public Long getEvalId() {
        return evalId;
    }

    public String getCommentText() {
        return commentText;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }
}
