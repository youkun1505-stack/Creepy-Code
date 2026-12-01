package com.creepycode.common.storage;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * 添付ファイルを、保存先フォルダ（設定 app.storage.dir）に保存し、読み出す部品。
 *
 * - 保存するファイル名は、アプリが作る推測できない名前（UUID）＋拡張子。元の名前は使わない。
 * - 読み出しは、保存先フォルダの外へ出る場所（`..`・絶対パスなど）を見つけたら拒む。
 * - 種類は StoredFileType で、大きさは 10MB まで。
 */
@Service
public class FileStorageService {

    private static final Logger log = LoggerFactory.getLogger(FileStorageService.class);

    /** 1件の上限（バイト）。10MB。 */
    public static final int MAX_BYTES = 10 * 1024 * 1024;

    private static final String EMPTY_MESSAGE = "ファイルが空です。";
    private static final String TOO_LARGE_MESSAGE = "ファイルは10MB以下にしてください。";

    // 保存先フォルダ（絶対パス・正規化済み）
    private final Path root;

    public FileStorageService(@Value("${app.storage.dir}") String storageDir) {
        this.root = Path.of(storageDir).toAbsolutePath().normalize();
    }

    /**
     * 保存できるかを確かめる（空・10MB 超え・種類の誤り）。誤りは IllegalArgumentException（画面に出せる文）。
     * 保存する前に呼んでおくと、メッセージを書く前に止められる。
     */
    public void validate(String fileName, byte[] data) {
        if (data == null || data.length == 0) {
            throw new IllegalArgumentException(EMPTY_MESSAGE);
        }
        if (data.length > MAX_BYTES) {
            throw new IllegalArgumentException(TOO_LARGE_MESSAGE);
        }
        StoredFileType.detect(fileName, data);
    }

    /** ファイルを保存し、保存先からの場所・種類・大きさを返す。誤りは IllegalArgumentException。 */
    public StoredFile store(String fileName, byte[] data) {
        validate(fileName, data);
        StoredFileType type = StoredFileType.detect(fileName, data);
        String storedName = UUID.randomUUID() + "." + type.extension();
        Path target = root.resolve(storedName);
        try {
            Files.createDirectories(root);
            Files.write(target, data, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
        } catch (IOException e) {
            // 途中まで書けたものが残らないように消す（同じ名前の別ファイルは消さない）
            if (!(e instanceof FileAlreadyExistsException)) {
                deleteQuietly(target);
            }
            throw new UncheckedIOException("ファイルを保存できませんでした", e);
        }
        return new StoredFile(storedName, type, data.length);
    }

    /**
     * 保存先からの場所で、読み出すファイルを探す。
     * 保存先の外へ出る場所（絶対パス・`..` で外へ出るもの）・存在しないファイルは empty を返す。
     */
    public Optional<Path> find(String relativePath) {
        if (relativePath == null || relativePath.isBlank()) {
            return Optional.empty();
        }
        Path candidate;
        try {
            candidate = Path.of(relativePath);
        } catch (InvalidPathException e) {
            return Optional.empty();
        }
        if (candidate.isAbsolute() || candidate.getRoot() != null) {
            return Optional.empty();
        }
        // 正規化してから、保存先の下にあるかを確かめる（`..` を重ねても外には出られないように）
        Path resolved = root.resolve(candidate).normalize();
        if (resolved.equals(root) || !resolved.startsWith(root)) {
            return Optional.empty();
        }
        return Files.isRegularFile(resolved) ? Optional.of(resolved) : Optional.empty();
    }

    /** 保存したファイルを消す（取り消しのとき）。ないときや消せないときは、ログに残して続ける。 */
    public void delete(String relativePath) {
        find(relativePath).ifPresent(path -> deleteQuietly(path));
    }

    private void deleteQuietly(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException e) {
            log.warn("保存したファイルを消せませんでした：{}", path.getFileName().toString(), e);
        }
    }
}
