package com.creepycode.plan.entity;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * プランの修正履歴（T-12 PLAN_REVISIONS）。プランナーが保存したときの、項目ごとの修正前後の内容。
 * 修正した項目は FIELD_NAME（AI_DRAFT・VALUE_SUMMARY・PLANNER_PLAN）で表す。
 */
@Entity
@Table(name = "plan_revisions")
public class PlanRevision {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "revision_id")
    private Long revisionId;

    // この修正が行われたプラン（PLANS.PLAN_ID）
    @Column(name = "plan_id", nullable = false)
    private Long planId;

    // 修正したプランナー（USERS.USER_ID）
    @Column(name = "editor_id", nullable = false)
    private Long editorId;

    // 修正した項目の列名（AI_DRAFT・VALUE_SUMMARY・PLANNER_PLAN）
    @Column(name = "field_name", nullable = false, length = 50)
    private String fieldName;

    // 修正前の内容（無いときは NULL）
    @Column(name = "before_text")
    private String beforeText;

    // 修正後の内容（空にしたときは NULL）
    @Column(name = "after_text")
    private String afterText;

    @Column(name = "edited_at", nullable = false)
    private LocalDateTime editedAt;

    public PlanRevision() {
    }

    public PlanRevision(Long planId, Long editorId, String fieldName, String beforeText, String afterText,
            LocalDateTime editedAt) {
        this.planId = planId;
        this.editorId = editorId;
        this.fieldName = fieldName;
        this.beforeText = beforeText;
        this.afterText = afterText;
        this.editedAt = editedAt;
    }

    public Long getRevisionId() {
        return revisionId;
    }

    public void setRevisionId(Long revisionId) {
        this.revisionId = revisionId;
    }

    public Long getPlanId() {
        return planId;
    }

    public void setPlanId(Long planId) {
        this.planId = planId;
    }

    public Long getEditorId() {
        return editorId;
    }

    public void setEditorId(Long editorId) {
        this.editorId = editorId;
    }

    public String getFieldName() {
        return fieldName;
    }

    public void setFieldName(String fieldName) {
        this.fieldName = fieldName;
    }

    public String getBeforeText() {
        return beforeText;
    }

    public void setBeforeText(String beforeText) {
        this.beforeText = beforeText;
    }

    public String getAfterText() {
        return afterText;
    }

    public void setAfterText(String afterText) {
        this.afterText = afterText;
    }

    public LocalDateTime getEditedAt() {
        return editedAt;
    }

    public void setEditedAt(LocalDateTime editedAt) {
        this.editedAt = editedAt;
    }
}
