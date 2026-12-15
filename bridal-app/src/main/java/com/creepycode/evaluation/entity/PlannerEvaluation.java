package com.creepycode.evaluation.entity;

import java.time.LocalDate;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * プランナーごとの顧客満足度スコア（T-11 PLANNER_EVALUATIONS）。
 * 再評価は EVAL_SEQ（枝番）を増やして追加するので、同じプランに複数の行がありうる。
 * 列の名前と型は db/01_create_tables.sql の定義に合わせる（テーブルの定義は変えない）。
 */
@Entity
@Table(name = "planner_evaluations")
public class PlannerEvaluation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long evalId;

    // 評価対象のプランナー（USERS.USER_ID）
    private Long plannerId;

    // 評価した顧客（USERS.USER_ID）
    private Long userId;

    // 評価の対象となったプラン（PLANS.PLAN_ID）
    private Long planId;

    // 評価の枝番（初回 = 1、再評価 = 2…）
    private Integer evalSeq;

    // 顧客満足度スコア（1〜5の整数）
    private Integer satisfactionScore;

    // AI雛形の修正差分数（初回の行にだけ入る。再評価ではNULL）
    private Integer aiDiffCount;

    private LocalDate evalDate;

    /** JPA と、既存のテスト用に残す引数なしの作成。値は下の引数付きの作成を使う。 */
    public PlannerEvaluation() {
    }

    /** 新しい評価の行を作る（EVAL_ID は保存時に決まる）。 */
    public PlannerEvaluation(Long plannerId, Long userId, Long planId, Integer evalSeq, Integer satisfactionScore,
            Integer aiDiffCount, LocalDate evalDate) {
        this.plannerId = plannerId;
        this.userId = userId;
        this.planId = planId;
        this.evalSeq = evalSeq;
        this.satisfactionScore = satisfactionScore;
        this.aiDiffCount = aiDiffCount;
        this.evalDate = evalDate;
    }

    public Long getEvalId() {
        return evalId;
    }

    public Long getPlannerId() {
        return plannerId;
    }

    public Long getUserId() {
        return userId;
    }

    public Long getPlanId() {
        return planId;
    }

    public Integer getEvalSeq() {
        return evalSeq;
    }

    public Integer getSatisfactionScore() {
        return satisfactionScore;
    }

    public Integer getAiDiffCount() {
        return aiDiffCount;
    }

    public LocalDate getEvalDate() {
        return evalDate;
    }
}
