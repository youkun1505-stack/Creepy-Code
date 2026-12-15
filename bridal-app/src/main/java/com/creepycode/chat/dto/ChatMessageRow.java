package com.creepycode.chat.dto;

import java.time.LocalDateTime;

import com.creepycode.chat.entity.MessageType;

/**
 * チャット画面の1行。送った人が自分か相手か、送った人の名前、本文、送信日時、添付（あれば）、種類を持つ。
 *
 * @param messageId   メッセージの番号
 * @param mine        見ている人が送ったメッセージなら true
 * @param senderName  送った人の名前（見つからないときは「（不明）」）
 * @param content     本文（添付だけのときは空）
 * @param sentAt      送信日時
 * @param fileId      添付ファイルの番号（ダウンロードの URL に使う）。添付が無いときは null
 * @param fileName    添付の元の名前。添付が無いときは null
 * @param image       添付が画像（JPEG・PNG）なら true（画面で表示する）
 * @param messageType メッセージの種類（TEXT または PLAN）。プランの要点のメッセージは PLAN
 */
public record ChatMessageRow(Long messageId, boolean mine, String senderName, String content, LocalDateTime sentAt,
        Long fileId, String fileName, boolean image, MessageType messageType) {

    /** 種類を指定しないとき（普通の文章として扱う）の作り方。既存の呼び出しのため残している。 */
    public ChatMessageRow(Long messageId, boolean mine, String senderName, String content, LocalDateTime sentAt,
            Long fileId, String fileName, boolean image) {
        this(messageId, mine, senderName, content, sentAt, fileId, fileName, image, MessageType.TEXT);
    }

    /** 添付も番号も無いメッセージ用（添付の無い行を作るとき）。 */
    public ChatMessageRow(boolean mine, String senderName, String content, LocalDateTime sentAt) {
        this(null, mine, senderName, content, sentAt, null, null, false, MessageType.TEXT);
    }

    /** 添付があるかどうか。 */
    public boolean hasFile() {
        return fileId != null;
    }

    /** プランの要点のメッセージかどうか（画面で見出しと枠を付けるために使う）。 */
    public boolean isPlan() {
        return messageType == MessageType.PLAN;
    }
}
