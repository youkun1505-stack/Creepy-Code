package com.creepycode.chat.entity;

/**
 * チャットのメッセージの種類（MESSAGES.MESSAGE_TYPE）。
 * TEXT は普通の文章。PLAN は「現在のプランを送る」で送った、プランの要点のメッセージ。
 * 決まっていない（列が無い・空の）ときは TEXT として扱う。
 */
public enum MessageType {

    /** 普通の文章（今までのメッセージはすべてこれ）。 */
    TEXT,
    /** 送ったときのプランの要点（状態の名前と大枠の項目）。 */
    PLAN
}
