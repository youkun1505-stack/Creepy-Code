package com.creepycode.chat.entity;

import java.time.LocalDateTime;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * チャットの添付ファイル（T-08 FILES）。1件のメッセージに1件まで添付する。
 * 中身は保存先フォルダに置き、ここには場所・元の名前・種類・大きさを保存する。
 */
@Entity
@Table(name = "files")
public class ChatFile {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long fileId;

    // この添付が付いているメッセージ（MESSAGES.MESSAGE_ID）
    private Long messageId;

    // 保存先フォルダからの場所（アプリが作った名前）
    private String fileUrl;

    // 元のファイル名
    private String fileName;

    // 種類（jpeg / png / pdf）
    private String fileType;

    // 大きさ（バイト）
    private Integer fileSize;

    // アップロード日時
    private LocalDateTime uploadedAt;

    public ChatFile() {
    }

    public ChatFile(Long messageId, String fileUrl, String fileName, String fileType, int fileSize,
            LocalDateTime uploadedAt) {
        this.messageId = messageId;
        this.fileUrl = fileUrl;
        this.fileName = fileName;
        this.fileType = fileType;
        this.fileSize = fileSize;
        this.uploadedAt = uploadedAt;
    }

    public Long getFileId() {
        return fileId;
    }

    public Long getMessageId() {
        return messageId;
    }

    public String getFileUrl() {
        return fileUrl;
    }

    public String getFileName() {
        return fileName;
    }

    public String getFileType() {
        return fileType;
    }

    public Integer getFileSize() {
        return fileSize;
    }

    public LocalDateTime getUploadedAt() {
        return uploadedAt;
    }
}
