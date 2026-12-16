package com.creepycode.chat.repository;

import java.time.LocalDateTime;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.creepycode.chat.entity.Message;

/**
 * チャットのメッセージ（T-07 MESSAGES）の DB アクセス。
 */
public interface MessageRepository extends JpaRepository<Message, Long> {

    /**
     * そのプランのメッセージを、送信日時の古い順に取り出す（上が古く、下が新しい）。
     * 同じ送信日時のときは、メッセージ ID の小さい順（先に作られたもの）にして、並びが毎回同じになるようにする。
     */
    List<Message> findByPlanIdOrderBySentAtAscMessageIdAsc(Long planId);

    /** そのプランで、その送信者のメッセージが1件でもあるか（P-15 の新着の目印に使う）。 */
    boolean existsByPlanIdAndSenderId(Long planId, Long senderId);

    /** そのプランで、その送信者のメッセージのうち、指定の日時より後に送られたものがあるか（P-15 の新着の目印に使う）。 */
    boolean existsByPlanIdAndSenderIdAndSentAtAfter(Long planId, Long senderId, LocalDateTime sentAt);
}
