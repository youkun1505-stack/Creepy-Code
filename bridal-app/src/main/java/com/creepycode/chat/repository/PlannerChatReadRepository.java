package com.creepycode.chat.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.creepycode.chat.entity.PlannerChatRead;

/**
 * プランナーのチャットの「見た」記録（PLANNER_CHAT_READS）の DB アクセス。主キーはプランの ID。
 */
public interface PlannerChatReadRepository extends JpaRepository<PlannerChatRead, Long> {
}
