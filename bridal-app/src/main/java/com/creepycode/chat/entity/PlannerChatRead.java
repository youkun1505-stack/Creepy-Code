package com.creepycode.chat.entity;

import java.time.LocalDateTime;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * プランナーが最後にチャット（P-17）を開いた記録（PLANNER_CHAT_READS）。1プランにつき1行。
 * 担当が替わったときに前の担当の「見た」を引き継がないように、担当プランナーの ID も持つ。
 * 主キーはプランの ID（PLANS.PLAN_ID）で、番号は自動で付けない（保存するプランの ID をそのまま使う）。
 */
@Entity
@Table(name = "planner_chat_reads")
public class PlannerChatRead {

    // このチャットのプラン（PLANS.PLAN_ID）。1プランに1行
    @Id
    private Long planId;

    // 最後に開いたプランナー（USERS.USER_ID）。担当が替わったら、今の担当と違うので記録なしと同じに扱う
    private Long plannerId;

    // 最後に開いた日時
    private LocalDateTime lastReadAt;

    public PlannerChatRead() {
    }

    public PlannerChatRead(Long planId, Long plannerId, LocalDateTime lastReadAt) {
        this.planId = planId;
        this.plannerId = plannerId;
        this.lastReadAt = lastReadAt;
    }

    /** 開いた人と開いた日時を入れ直す（同じプランの行を更新するとき）。 */
    public void update(Long plannerId, LocalDateTime lastReadAt) {
        this.plannerId = plannerId;
        this.lastReadAt = lastReadAt;
    }

    public Long getPlanId() {
        return planId;
    }

    public Long getPlannerId() {
        return plannerId;
    }

    public LocalDateTime getLastReadAt() {
        return lastReadAt;
    }
}
