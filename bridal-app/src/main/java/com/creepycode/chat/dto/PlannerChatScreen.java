package com.creepycode.chat.dto;

import java.util.List;

/**
 * プランナーのチャット画面（P-17）に出す中身。
 *
 * @param customerName お客様の名前（見つからないときは「（不明）」）
 * @param messages     メッセージ一覧（送信日時の古い順）
 */
public record PlannerChatScreen(String customerName, List<ChatMessageRow> messages) {
}
