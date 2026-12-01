package com.creepycode.chat.dto;

import java.time.LocalDateTime;

/**
 * チャット画面の1行。送った人が自分か相手か、送った人の名前、本文、送信日時を持つ。
 *
 * @param mine       見ている人が送ったメッセージなら true
 * @param senderName 送った人の名前（見つからないときは「（不明）」）
 * @param content    本文
 * @param sentAt     送信日時
 */
public record ChatMessageRow(boolean mine, String senderName, String content, LocalDateTime sentAt) {
}
