package com.creepycode.chat.entity;

import java.time.LocalDateTime;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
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

    // メッセージの種類（MESSAGES.MESSAGE_TYPE。TEXT または PLAN）。決まっていないときは TEXT として扱う
    @Enumerated(EnumType.STRING)
    private MessageType messageType;

    public Message() {
    }

    /** 普通の文章（TEXT）のメッセージを作る。 */
    public Message(Long planId, Long senderId, String content, LocalDateTime sentAt) {
        this(planId, senderId, content, sentAt, MessageType.TEXT);
    }

    /** 種類を指定してメッセージを作る（プランの要点を送るとき PLAN にする）。 */
    public Message(Long planId, Long senderId, String content, LocalDateTime sentAt, MessageType messageType) {
        this.planId = planId;
        this.senderId = senderId;
        this.content = content;
        this.sentAt = sentAt;
        this.messageType = messageType;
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

    /** メッセージの種類を返す。決まっていないとき（列が空など）は TEXT を返す。 */
    public MessageType getMessageType() {
        return messageType == null ? MessageType.TEXT : messageType;
    }
}
