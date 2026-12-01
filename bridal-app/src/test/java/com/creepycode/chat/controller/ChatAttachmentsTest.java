package com.creepycode.chat.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockMultipartFile;

import com.creepycode.chat.dto.ChatAttachment;
import com.creepycode.chat.dto.ChatFileDownload;
import com.creepycode.common.storage.StoredFileType;

/**
 * 添付の名前の安全（パスを含む名前の扱い）と、Content-Disposition の作り方のテスト。
 */
class ChatAttachmentsTest {

    private static final byte[] PNG = { (byte) 0x89, 0x50, 0x4E, 0x47, 1, 2, 3 };

    @Test
    void Windows形式のパス付きの名前は_名前の部分だけにする() {
        ChatAttachment attachment = attachmentNamed("C:\\x\\a.png");

        assertThat(attachment.fileName()).isEqualTo("a.png");
    }

    @Test
    void 上の階層をたどるパスの名前は_名前の部分だけにする() {
        assertThat(attachmentNamed("../a.png").fileName()).isEqualTo("a.png");
        assertThat(attachmentNamed("..\\..\\secret\\a.png").fileName()).isEqualTo("a.png");
    }

    @Test
    void スラッシュ付きのパスの名前は_名前の部分だけにする() {
        assertThat(attachmentNamed("/tmp/b.pdf").fileName()).isEqualTo("b.pdf");
    }

    @Test
    void パスの無い名前は_そのまま残す() {
        assertThat(attachmentNamed("写真 テスト.png").fileName()).isEqualTo("写真 テスト.png");
    }

    @Test
    void 改行と引用符を含む名前でも_Content_Dispositionに生の改行は入らず_元の名前に戻せる() {
        String name = "a\nb\"c.png";

        String disposition = contentDispositionOf(name);

        assertThat(disposition).doesNotContain("\n").doesNotContain("\r");
        assertThat(ContentDisposition.parse(disposition).getFilename()).isEqualTo(name);
    }

    @Test
    void 日本語の名前は_Content_Dispositionで元の名前に戻せる() {
        String name = "写真 テスト.png";

        assertThat(ContentDisposition.parse(contentDispositionOf(name)).getFilename()).isEqualTo(name);
    }

    private static ChatAttachment attachmentNamed(String originalName) {
        MockMultipartFile file = new MockMultipartFile("file", originalName, "image/png", PNG);
        return ChatAttachments.toAttachment(file);
    }

    private static String contentDispositionOf(String fileName) {
        ResponseEntity<Resource> response = ChatAttachments.toResponse(
                new ChatFileDownload(fileName, StoredFileType.PNG, Path.of("unused.png")));
        return response.getHeaders().getFirst(HttpHeaders.CONTENT_DISPOSITION);
    }
}
