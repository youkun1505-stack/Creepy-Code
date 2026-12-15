package com.creepycode.plan.dto;

import java.time.LocalDateTime;

/**
 * プランナー用のプラン詳細（P-16）の「お客様と AI の会話」の1発言（読むだけ）。
 *
 * @param speaker 発言者の表示名（「お客様」または「AI」）
 * @param createdAt 発言の日時
 * @param content 発言の本文（画面では文字として出す）
 * @param deepDive 深掘りの発言なら true（AI の質問とお客様の答え）。相談なら false（お客様の質問と AI の返事）
 */
public record PlannerChatMessageView(String speaker, LocalDateTime createdAt, String content, boolean deepDive) {

    /** 深掘りの指定が無いときは相談として扱う（既存の3つの値の呼び方をそのまま使えるようにする）。 */
    public PlannerChatMessageView(String speaker, LocalDateTime createdAt, String content) {
        this(speaker, createdAt, content, false);
    }

    /** null の本文は空の文字にそろえる（画面で本文の有無を気にしなくてよいようにする）。 */
    public PlannerChatMessageView {
        content = content == null ? "" : content;
    }
}
