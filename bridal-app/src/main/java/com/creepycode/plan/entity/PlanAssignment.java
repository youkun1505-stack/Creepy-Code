package com.creepycode.plan.entity;

import java.time.LocalDateTime;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * プランの担当プランナー割り当て・交代履歴（T-17 PLAN_ASSIGNMENTS）。
 * UNASSIGNED_AT が NULL の行が現在の担当を表す。
 */
@Entity
@Table(name = "plan_assignments")
public class PlanAssignment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long assignmentId;

    private Long planId;

    private Long plannerId;

    private LocalDateTime assignedAt;

    private LocalDateTime unassignedAt;

    public PlanAssignment() {
    }

    public PlanAssignment(Long planId, Long plannerId, LocalDateTime assignedAt) {
        this.planId = planId;
        this.plannerId = plannerId;
        this.assignedAt = assignedAt;
    }

    public Long getAssignmentId() {
        return assignmentId;
    }

    public Long getPlanId() {
        return planId;
    }

    public void setPlanId(Long planId) {
        this.planId = planId;
    }

    public Long getPlannerId() {
        return plannerId;
    }

    public void setPlannerId(Long plannerId) {
        this.plannerId = plannerId;
    }

    public LocalDateTime getAssignedAt() {
        return assignedAt;
    }

    public void setAssignedAt(LocalDateTime assignedAt) {
        this.assignedAt = assignedAt;
    }

    public LocalDateTime getUnassignedAt() {
        return unassignedAt;
    }

    public void setUnassignedAt(LocalDateTime unassignedAt) {
        this.unassignedAt = unassignedAt;
    }
}
