package com.creepycode.plan.entity;

import java.time.LocalDateTime;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * プラン（T-04 PLANS）。AI が作ったプランの大枠・価値観の要点・プランナーの詳細プラン・ステータス。
 */
@Entity
@Table(name = "plans")
public class Plan {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long planId;

    // このプランの顧客（USERS.USER_ID）
    private Long userId;

    // 担当プランナー（割り当て前は NULL）
    private Long plannerId;

    // このプランの元になった回答（ONBOARDING_ANSWERS.ANSWER_ID。1回答につき1プラン）
    private Long answerId;

    @Enumerated(EnumType.STRING)
    private PlanStatus status;

    // AI が作ったプランの大枠（JSON。11項目の提案と理由）
    private String aiDraft;

    // AI が整理した価値観の要点（JSON。大事にしていること・削ってもよい部分・削ってよい順）
    private String valueSummary;

    // プランナーが作った詳細プラン
    private String plannerPlan;

    // 担当プランナーが P-16 で直している大枠（作業中の版。JSON）。お客様には出さない。
    // 保存する前と、提出したあとは NULL（提出のときに aiDraft へ写して空に戻す）
    private String editingAiDraft;

    // 担当プランナーが P-16 で直している価値観の要点（作業中の版。JSON）。扱いは editingAiDraft と同じ
    private String editingValueSummary;

    // 合意済みになった日時（未合意は NULL）
    private LocalDateTime agreedAt;

    // プランナーを割り当てた日時（未割り当ては NULL）
    private LocalDateTime assignedAt;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;

    /** プランが合意済みかどうかを判定する。合意済みプランは価格改定の影響を受けない。 */
    public boolean isAgreed() {
        return this.status == PlanStatus.AGREED || this.agreedAt != null;
    }

    public Long getPlanId() {
        return planId;
    }

    public void setPlanId(Long planId) {
        this.planId = planId;
    }

    public Long getUserId() {
        return userId;
    }

    public void setUserId(Long userId) {
        this.userId = userId;
    }

    public Long getPlannerId() {
        return plannerId;
    }

    // 担当プランナーと割り当て日時を入れる（状態・updatedAt は呼ぶ側で決める）
    public void assign(Long plannerId, LocalDateTime assignedAt) {
        this.plannerId = plannerId;
        this.assignedAt = assignedAt;
    }

    public LocalDateTime getAssignedAt() {
        return assignedAt;
    }

    public void setPlannerId(Long plannerId) {
        this.plannerId = plannerId;
    }

    public Long getAnswerId() {
        return answerId;
    }

    public void setAnswerId(Long answerId) {
        this.answerId = answerId;
    }

    public PlanStatus getStatus() {
        return status;
    }

    public void setStatus(PlanStatus status) {
        this.status = status;
    }

    public String getAiDraft() {
        return aiDraft;
    }

    public void setAiDraft(String aiDraft) {
        this.aiDraft = aiDraft;
    }

    public String getValueSummary() {
        return valueSummary;
    }

    public void setValueSummary(String valueSummary) {
        this.valueSummary = valueSummary;
    }

    public String getPlannerPlan() {
        return plannerPlan;
    }

    public void setPlannerPlan(String plannerPlan) {
        this.plannerPlan = plannerPlan;
    }

    public String getEditingAiDraft() {
        return editingAiDraft;
    }

    public void setEditingAiDraft(String editingAiDraft) {
        this.editingAiDraft = editingAiDraft;
    }

    public String getEditingValueSummary() {
        return editingValueSummary;
    }

    public void setEditingValueSummary(String editingValueSummary) {
        this.editingValueSummary = editingValueSummary;
    }

    /**
     * プランナー側で見る大枠を返す。作業中の版があればそれ、無ければお客様に見せている aiDraft。
     * お客様の画面では使わない（お客様には、提出するまで作業中の版を見せない。Issue #203）。
     */
    public String plannerWorkingAiDraft() {
        return editingAiDraft != null ? editingAiDraft : aiDraft;
    }

    /** プランナー側で見る価値観の要点を返す。作業中の版があればそれ、無ければ valueSummary。 */
    public String plannerWorkingValueSummary() {
        return editingValueSummary != null ? editingValueSummary : valueSummary;
    }

    public LocalDateTime getAgreedAt() {
        return agreedAt;
    }

    public void setAgreedAt(LocalDateTime agreedAt) {
        this.agreedAt = agreedAt;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(LocalDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }
}
