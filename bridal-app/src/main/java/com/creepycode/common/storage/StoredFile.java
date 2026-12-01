package com.creepycode.common.storage;

/**
 * 保存し終えたファイル。
 *
 * @param relativePath 保存先フォルダからの場所（アプリが作った推測できない名前。FILES.FILE_URL に入れる）
 * @param type         ファイルの種類
 * @param size         ファイルサイズ（バイト）
 */
public record StoredFile(String relativePath, StoredFileType type, int size) {
}
