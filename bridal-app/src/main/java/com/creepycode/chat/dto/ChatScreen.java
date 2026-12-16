package com.creepycode.chat.dto;

import java.util.List;

/**
 * 顧客のチャット画面（P-14）に出す中身。
 *
 * @param plannerAssigned 担当プランナーが決まっているなら true（false なら入力欄を出さず、説明を出す）
 * @param messages        メッセージ一覧（送信日時の古い順）
 * @param agreeable       ［このプランで合意する］を出すなら true（お客様確認中で、担当が決まっているとき。Issue #124）
 * @param agreed          プランが合意済みなら true（合意済みの説明と、満足度評価への案内を出す）
 */
public record ChatScreen(boolean plannerAssigned, List<ChatMessageRow> messages, boolean agreeable, boolean agreed) {

    /** 合意の表示が要らないとき（合意の前のプラン・テスト）に使う。合意のボタンも合意済みの説明も出さない。 */
    public ChatScreen(boolean plannerAssigned, List<ChatMessageRow> messages) {
        this(plannerAssigned, messages, false, false);
    }
}
