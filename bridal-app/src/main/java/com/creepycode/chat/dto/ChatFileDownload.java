package com.creepycode.chat.dto;

import java.nio.file.Path;

import com.creepycode.common.storage.StoredFileType;

/**
 * 添付ファイルを返すための情報（権限を確かめたあとに作る）。
 *
 * @param fileName 元のファイル名（Content-Disposition に使う）
 * @param type     ファイルの種類（Content-Type と、表示か保存かの決まりに使う）
 * @param path     保存先フォルダの中のファイル
 */
public record ChatFileDownload(String fileName, StoredFileType type, Path path) {
}
