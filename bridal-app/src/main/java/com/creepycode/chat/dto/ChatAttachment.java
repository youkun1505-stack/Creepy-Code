package com.creepycode.chat.dto;

/**
 * 送信するときの添付ファイル1件（Controller が受け取り、Service に渡す）。
 *
 * @param fileName 元のファイル名（パスは含めない）
 * @param data     中身
 */
public record ChatAttachment(String fileName, byte[] data) {
}
