package com.creepycode.common.storage;

import java.util.Locale;

/**
 * 保存できるファイルの種類（JPEG・PNG・PDF のみ）。
 * 拡張子と、ファイル先頭のバイト（中身の印）の両方が合ったときだけ受け付ける。
 * 届いた Content-Type は信用しない（偽ることができるため）。
 */
public enum StoredFileType {

    JPEG("jpeg", "image/jpeg", "jpg", new int[] { 0xFF, 0xD8, 0xFF }, true),
    PNG("png", "image/png", "png", new int[] { 0x89, 0x50, 0x4E, 0x47 }, true),
    PDF("pdf", "application/pdf", "pdf", new int[] { 0x25, 0x50, 0x44, 0x46 }, false);

    private static final String UNSUPPORTED_MESSAGE = "添付できるのは PNG・JPEG・PDF のファイルだけです。";
    private static final String MISMATCH_MESSAGE = "ファイルの中身が、ファイル名の種類（.png など）と合っていません。";

    // DB（FILES.FILE_TYPE）に入れる名前
    private final String code;
    private final String contentType;
    // 保存するときの拡張子（アプリが付ける）
    private final String extension;
    private final int[] head;
    private final boolean image;

    StoredFileType(String code, String contentType, String extension, int[] head, boolean image) {
        this.code = code;
        this.contentType = contentType;
        this.extension = extension;
        this.head = head;
        this.image = image;
    }

    public String code() {
        return code;
    }

    public String contentType() {
        return contentType;
    }

    public String extension() {
        return extension;
    }

    public boolean isImage() {
        return image;
    }

    /**
     * ファイル名の拡張子と中身の先頭バイトの両方から、種類を決める。
     * 対象外の拡張子・どちらかが合わないときは IllegalArgumentException（画面に出せる文）。
     */
    public static StoredFileType detect(String fileName, byte[] data) {
        StoredFileType byName = byExtension(extensionOf(fileName));
        if (byName == null) {
            throw new IllegalArgumentException(UNSUPPORTED_MESSAGE);
        }
        if (!byName.matchesHead(data)) {
            throw new IllegalArgumentException(MISMATCH_MESSAGE);
        }
        return byName;
    }

    /** DB に入れてある名前（code）から種類を決める。知らない名前は IllegalArgumentException。 */
    public static StoredFileType fromCode(String code) {
        for (StoredFileType type : values()) {
            if (type.code.equals(code)) {
                return type;
            }
        }
        throw new IllegalArgumentException("未対応のファイル形式です：" + code);
    }

    private static StoredFileType byExtension(String extension) {
        return switch (extension) {
            case "jpg", "jpeg" -> JPEG;
            case "png" -> PNG;
            case "pdf" -> PDF;
            default -> null;
        };
    }

    private static String extensionOf(String fileName) {
        if (fileName == null) {
            return "";
        }
        int dot = fileName.lastIndexOf('.');
        return dot < 0 ? "" : fileName.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private boolean matchesHead(byte[] data) {
        if (data == null || data.length < head.length) {
            return false;
        }
        for (int i = 0; i < head.length; i++) {
            if ((data[i] & 0xFF) != head[i]) {
                return false;
            }
        }
        return true;
    }
}
