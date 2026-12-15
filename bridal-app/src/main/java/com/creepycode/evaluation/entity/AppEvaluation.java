package com.creepycode.evaluation.entity;

import java.time.LocalDate;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * アプリ（本システム）に対する顧客満足度スコア（T-13 APP_EVALUATIONS）。
 * 再評価は EVAL_SEQ（枝番）を増やして追加するので、同じプランに複数の行がありうる。
 * 列の名前と型は db/01_create_tables.sql の定義に合わせる（テーブルの定義は変えない）。
 */
@Entity
@Table(name = "app_evaluations")
public class AppEvaluation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long appEvalId;

    // 評価した顧客（USERS.USER_ID）
    private Long userId;

    // 評価の対象となったプラン（PLANS.PLAN_ID）
    private Long planId;

    // 評価の枝番（初回 = 1、再評価 = 2…）
    private Integer evalSeq;

    // アプリの満足度スコア（1〜5の整数）
    private Integer appScore;

    private LocalDate evalDate;

    /** JPA が使うための引数なしの作成。 */
    protected AppEvaluation() {
    }

    /** 新しいアプリ評価の行を作る（APP_EVAL_ID は保存時に決まる）。 */
    public AppEvaluation(Long userId, Long planId, Integer evalSeq, Integer appScore, LocalDate evalDate) {
        this.userId = userId;
        this.planId = planId;
        this.evalSeq = evalSeq;
        this.appScore = appScore;
        this.evalDate = evalDate;
    }

    public Long getAppEvalId() {
        return appEvalId;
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

    public Integer getAppScore() {
        return appScore;
    }

    public LocalDate getEvalDate() {
        return evalDate;
    }
}
