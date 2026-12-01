package com.creepycode.common.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * 添付ファイルの保存・読み出しの部品のテスト。一時フォルダだけを使い、DB や自分のホームには触らない。
 */
class FileStorageServiceTest {

    private static final byte[] PNG = { (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00 };
    private static final byte[] JPEG = { (byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0x00, 0x10 };
    // %PDF-1
    private static final byte[] PDF = { 0x25, 0x50, 0x44, 0x46, 0x2D, 0x31 };
    private static final byte[] TEXT = "これはテキストです".getBytes(StandardCharsets.UTF_8);

    @TempDir
    Path tempDir;

    /** 保存先は一時フォルダの中の uploads（テストの中の他のファイルと分けるため）。 */
    private Path storageRoot() throws IOException {
        Path root = tempDir.resolve("uploads");
        Files.createDirectories(root);
        return root;
    }

    @Test
    void 保存すると_推測できない名前と拡張子で書き_種類と大きさを返す() throws IOException {
        FileStorageService storage = new FileStorageService(storageRoot().toString());

        StoredFile stored = storage.store("写真 テスト.png", PNG);

        assertThat(stored.type()).isEqualTo(StoredFileType.PNG);
        assertThat(stored.size()).isEqualTo(PNG.length);
        // 元の名前（日本語・空白）は使わず、UUID と拡張子だけの名前になる
        assertThat(stored.relativePath()).matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.png");
        assertThat(Files.readAllBytes(storageRoot().resolve(stored.relativePath()))).isEqualTo(PNG);
    }

    @Test
    void JPEG_PDFも_拡張子と中身が合えば保存できる() throws IOException {
        FileStorageService storage = new FileStorageService(storageRoot().toString());

        assertThat(storage.store("a.JPG", JPEG).type()).isEqualTo(StoredFileType.JPEG);
        assertThat(storage.store("a.jpeg", JPEG).type()).isEqualTo(StoredFileType.JPEG);
        assertThat(storage.store("資料.pdf", PDF).type()).isEqualTo(StoredFileType.PDF);
    }

    @Test
    void 拡張子だけ偽った中身は拒み_何も書かない() throws IOException {
        Path root = storageRoot();
        FileStorageService storage = new FileStorageService(root.toString());

        // 拡張子は png だが中身は PDF
        assertThatThrownBy(() -> storage.store("偽物.png", PDF)).isInstanceOf(IllegalArgumentException.class);
        // 拡張子は pdf だが中身は PNG
        assertThatThrownBy(() -> storage.store("偽物.pdf", PNG)).isInstanceOf(IllegalArgumentException.class);
        // 中身がテキストの png
        assertThatThrownBy(() -> storage.store("偽物.png", TEXT)).isInstanceOf(IllegalArgumentException.class);
        // 対象外の拡張子（中身が PNG でも拒む）
        assertThatThrownBy(() -> storage.store("a.txt", PNG)).isInstanceOf(IllegalArgumentException.class);
        // 拡張子が無い
        assertThatThrownBy(() -> storage.store("png", PNG)).isInstanceOf(IllegalArgumentException.class);

        try (Stream<Path> files = Files.list(root)) {
            assertThat(files).isEmpty();
        }
    }

    @Test
    void 空のファイルは拒む() throws IOException {
        FileStorageService storage = new FileStorageService(storageRoot().toString());

        assertThatThrownBy(() -> storage.store("a.png", new byte[0])).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> storage.store("a.png", null)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void 上限の10MBまでは保存でき_10MBを超えると拒む() throws IOException {
        FileStorageService storage = new FileStorageService(storageRoot().toString());

        byte[] exactly = new byte[FileStorageService.MAX_BYTES];
        System.arraycopy(PNG, 0, exactly, 0, PNG.length);
        assertThat(storage.store("上限ちょうど.png", exactly).size()).isEqualTo(FileStorageService.MAX_BYTES);

        byte[] tooLarge = new byte[FileStorageService.MAX_BYTES + 1];
        System.arraycopy(PNG, 0, tooLarge, 0, PNG.length);
        assertThatThrownBy(() -> storage.store("大きすぎ.png", tooLarge))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("10MB");
    }

    @Test
    void 保存先の外へ出る場所は読まず_保存先の中のファイルは読める() throws IOException {
        Path root = storageRoot();
        // 保存先の外（一時フォルダの直下）に置いたファイル。読めてはいけない
        Files.write(tempDir.resolve("secret.txt"), TEXT);
        FileStorageService storage = new FileStorageService(root.toString());
        StoredFile stored = storage.store("a.png", PNG);

        assertThat(storage.find(stored.relativePath())).isPresent();
        assertThat(storage.find("../secret.txt")).isEmpty();
        assertThat(storage.find("sub/../../secret.txt")).isEmpty();
        assertThat(storage.find(tempDir.resolve("secret.txt").toAbsolutePath().toString())).isEmpty();
        assertThat(storage.find("..")).isEmpty();
        assertThat(storage.find("")).isEmpty();
        assertThat(storage.find(null)).isEmpty();
        assertThat(storage.find("無い.png")).isEmpty();
    }

    @Test
    void 取り消しの削除は_保存したファイルを消す() throws IOException {
        Path root = storageRoot();
        FileStorageService storage = new FileStorageService(root.toString());
        StoredFile stored = storage.store("a.png", PNG);

        storage.delete(stored.relativePath());

        assertThat(Files.exists(root.resolve(stored.relativePath()))).isFalse();
        assertThat(Arrays.asList(root.toFile().list())).isEmpty();
    }
}
