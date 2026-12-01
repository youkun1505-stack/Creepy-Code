package com.creepycode.chat.dto;

import java.util.List;

/**
 * 顧客のチャット画面（P-14）に出す中身。
 *
 * @param plannerAssigned 担当プランナーが決まっているなら true（false なら入力欄を出さず、説明を出す）
 * @param messages        メッセージ一覧（送信日時の古い順）
 */
public record ChatScreen(boolean plannerAssigned, List<ChatMessageRow> messages) {
}
