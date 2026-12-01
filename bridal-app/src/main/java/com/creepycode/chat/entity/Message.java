package com.creepycode.chat.entity;

import java.time.LocalDateTime;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * チャットのメッセージ（T-07 MESSAGES）。顧客と担当プランナーのやり取りを、プランごとに1件ずつ保存する。
 */
@Entity
@Table(name = "messages")
public class Message {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long messageId;

    // このメッセージが属するプラン（PLANS.PLAN_ID）
    private Long planId;

    // 送信者（USERS.USER_ID。顧客またはその担当プランナー）
    private Long senderId;

    // メッセージ本文（テキスト）
    private String content;

    // 送信日時
    private LocalDateTime sentAt;

    public Message() {
    }

    public Message(Long planId, Long senderId, String content, LocalDateTime sentAt) {
        this.planId = planId;
        this.senderId = senderId;
        this.content = content;
        this.sentAt = sentAt;
    }

    public Long getMessageId() {
        return messageId;
    }

    public Long getPlanId() {
        return planId;
    }

    public Long getSenderId() {
        return senderId;
    }

    public String getContent() {
        return content;
    }

    public LocalDateTime getSentAt() {
        return sentAt;
    }
}
