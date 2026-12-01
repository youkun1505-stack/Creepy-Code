package com.creepycode.chat.controller;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.multipart.MultipartFile;

import com.creepycode.chat.dto.ChatAttachment;
import com.creepycode.chat.dto.ChatFileDownload;
import com.creepycode.chat.service.ChatInputException;

/**
 * チャットの顧客・プランナーの Controller で共通に使う、添付の受け取りと返し方。
 */
final class ChatAttachments {

    // ブラウザに中身の種類を推測させないための印
    private static final String NOSNIFF_HEADER = "X-Content-Type-Options";

    private ChatAttachments() {
    }

    /**
     * 届いたファイル欄を1件の添付にする。ファイルを選んでいない欄（名前も中身も空）は null（添付なし）。
     * 中身を読めないときは ChatInputException（画面に理由を出す）。
     */
    static ChatAttachment toAttachment(MultipartFile file) {
        if (file == null) {
            return null;
        }
        String name = file.getOriginalFilename();
        if (file.isEmpty() && (name == null || name.isBlank())) {
            return null;
        }
        try {
            return new ChatAttachment(baseName(name), file.getBytes());
        } catch (IOException e) {
            throw new ChatInputException("ファイルを読み込めませんでした。もう一度選んでください。");
        }
    }

    /**
     * 添付ファイルの応答を作る。画像は inline（画面に表示）、PDF は attachment（保存）にする。
     * Content-Type は保存した種類から決め、nosniff を付ける。ファイル名は UTF-8 で正しく付ける（日本語も壊れない）。
     */
    static ResponseEntity<Resource> toResponse(ChatFileDownload download) {
        ContentDisposition disposition = download.type().isImage()
                ? ContentDisposition.inline().filename(download.fileName(), StandardCharsets.UTF_8).build()
                : ContentDisposition.attachment().filename(download.fileName(), StandardCharsets.UTF_8).build();
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(download.type().contentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .header(NOSNIFF_HEADER, "nosniff")
                .body(new FileSystemResource(download.path()));
    }

    // ブラウザによっては「C:\...\a.png」のようなパスで届くので、名前の部分だけにする
    private static String baseName(String name) {
        if (name == null) {
            return "";
        }
        int slash = Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\'));
        return name.substring(slash + 1);
    }
}
