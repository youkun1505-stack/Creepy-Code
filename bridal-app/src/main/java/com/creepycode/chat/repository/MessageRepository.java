package com.creepycode.chat.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.creepycode.chat.entity.Message;

/**
 * チャットのメッセージ（T-07 MESSAGES）の DB アクセス。
 */
public interface MessageRepository extends JpaRepository<Message, Long> {

    /** そのプランのメッセージを、送信日時の古い順（画面では上から新しい順に読める順）に取り出す。 */
    List<Message> findByPlanIdOrderBySentAtAsc(Long planId);
}
