package com.creepycode.chat.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import com.fasterxml.jackson.databind.ObjectMapper;

import com.creepycode.auth.entity.User;
import com.creepycode.auth.entity.UserRole;
import com.creepycode.auth.repository.UserRepository;
import com.creepycode.chat.dto.ChatAttachment;
import com.creepycode.chat.dto.ChatFileDownload;
import com.creepycode.chat.dto.ChatMessageRow;
import com.creepycode.chat.entity.ChatFile;
import com.creepycode.chat.entity.Message;
import com.creepycode.chat.repository.ChatFileRepository;
import com.creepycode.chat.repository.MessageRepository;
import com.creepycode.chat.repository.PlannerChatReadRepository;
import com.creepycode.common.storage.FileStorageService;
import com.creepycode.common.storage.StoredFileType;
import com.creepycode.plan.entity.Plan;
import com.creepycode.plan.entity.PlanStatus;
import com.creepycode.plan.repository.PlanRepository;
import com.creepycode.plan.service.PlanAccessService;
import com.creepycode.plan.service.PlanDraftJson;

/**
 * 添付ファイル（F-4）の送信とダウンロードの Service のテスト。
 * DB は使わず（Repository は偽物）、保存先は一時フォルダの本物の FileStorageService を使う。
 */
class ChatAttachmentServiceTest {

    private static final byte[] PNG = { (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00 };
    // %PDF-1
    private static final byte[] PDF = { 0x25, 0x50, 0x44, 0x46, 0x2D, 0x31 };
    private static final Long CUSTOMER_ID = 1L;
    private static final Long PLANNER_ID = 2L;
    private static final Long PLAN_ID = 10L;
    private static final Long OTHER_PLAN_ID = 99L;
    private static final Long MESSAGE_ID = 5L;
    private static final Long FILE_ID = 7L;
    private static final LocalDateTime SENT_AT = LocalDateTime.of(2026, 11, 20, 9, 0);

    @TempDir
    Path tempDir;

    private final PlanRepository planRepository = mock(PlanRepository.class);
    private final MessageRepository messageRepository = mock(MessageRepository.class);
    private final UserRepository userRepository = mock(UserRepository.class);
    private final ChatFileRepository chatFileRepository = mock(ChatFileRepository.class);

    @BeforeEach
    void setUp() {
        User customer = new User();
        customer.setRole(UserRole.CUSTOMER);
        when(userRepository.findByUserIdAndRoleAndDeletedAtIsNull(CUSTOMER_ID, UserRole.CUSTOMER))
                .thenReturn(Optional.of(customer));
        User planner = new User();
        planner.setRole(UserRole.PLANNER);
        when(userRepository.findByUserIdAndRoleAndDeletedAtIsNull(PLANNER_ID, UserRole.PLANNER))
                .thenReturn(Optional.of(planner));
    }

    private Path storageRoot() throws IOException {
        Path root = tempDir.resolve("uploads");
        Files.createDirectories(root);
        return root;
    }

    private ChatService service() throws IOException {
        return new ChatService(new PlanAccessService(planRepository, userRepository), messageRepository, userRepository,
                chatFileRepository, new FileStorageService(storageRoot().toString()),
                new PlanDraftJson(new ObjectMapper()), mock(PlannerChatReadRepository.class));
    }

    // ---- 送信 ----

    @Test
    void 添付つきの送信は_メッセージを保存し_保存先に書いてから_FILESに元の名前と種類を書く() throws IOException {
        when(planRepository.findFirstByUserIdOrderByCreatedAtDesc(CUSTOMER_ID))
                .thenReturn(Optional.of(plan(PLAN_ID, CUSTOMER_ID, PLANNER_ID)));
        when(messageRepository.save(any(Message.class))).thenAnswer(invocation -> {
            Message saved = invocation.getArgument(0);
            ReflectionTestUtils.setField(saved, "messageId", MESSAGE_ID);
            return saved;
        });

        service().sendByCustomer(CUSTOMER_ID, "写真を送ります", new ChatAttachment("写真 テスト.png", PNG));

        ArgumentCaptor<ChatFile> captor = ArgumentCaptor.forClass(ChatFile.class);
        verify(chatFileRepository).save(captor.capture());
        ChatFile saved = captor.getValue();
        assertThat(saved.getMessageId()).isEqualTo(MESSAGE_ID);
        // 元の名前は FILE_NAME に、保存先からの場所は FILE_URL に入る（推測できない名前）
        assertThat(saved.getFileName()).isEqualTo("写真 テスト.png");
        assertThat(saved.getFileUrl()).matches("[0-9a-f\\-]{36}\\.png");
        assertThat(saved.getFileType()).isEqualTo("png");
        assertThat(saved.getFileSize()).isEqualTo(PNG.length);
        assertThat(Files.readAllBytes(storageRoot().resolve(saved.getFileUrl()))).isEqualTo(PNG);
    }

    @Test
    void 本文が空でも_添付があれば送れる() throws IOException {
        when(planRepository.findFirstByUserIdOrderByCreatedAtDesc(CUSTOMER_ID))
                .thenReturn(Optional.of(plan(PLAN_ID, CUSTOMER_ID, PLANNER_ID)));
        when(messageRepository.save(any(Message.class))).thenAnswer(invocation -> {
            Message saved = invocation.getArgument(0);
            ReflectionTestUtils.setField(saved, "messageId", MESSAGE_ID);
            return saved;
        });

        service().sendByCustomer(CUSTOMER_ID, "  ", new ChatAttachment("資料.pdf", PDF));

        ArgumentCaptor<Message> messageCaptor = ArgumentCaptor.forClass(Message.class);
        verify(messageRepository).save(messageCaptor.capture());
        assertThat(messageCaptor.getValue().getContent()).isEmpty();
        verify(chatFileRepository).save(any(ChatFile.class));
    }

    @Test
    void 本文も添付も無い送信は拒み_何も保存しない() throws IOException {
        when(planRepository.findFirstByUserIdOrderByCreatedAtDesc(CUSTOMER_ID))
                .thenReturn(Optional.of(plan(PLAN_ID, CUSTOMER_ID, PLANNER_ID)));

        assertThatThrownBy(() -> service().sendByCustomer(CUSTOMER_ID, " ", null))
                .isInstanceOf(ChatInputException.class);
        verify(messageRepository, never()).save(any());
        verify(chatFileRepository, never()).save(any());
    }

    @Test
    void 種類の誤り_拡張子だけ偽った中身は_書く前に理由を返し_保存しない() throws IOException {
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan(PLAN_ID, CUSTOMER_ID, PLANNER_ID)));
        ChatService service = service();

        // 拡張子は png、中身は PDF
        assertThatThrownBy(() -> service.sendByPlanner(PLANNER_ID, PLAN_ID, "見てください",
                new ChatAttachment("偽物.png", PDF)))
                .isInstanceOf(ChatInputException.class);

        verify(messageRepository, never()).save(any());
        verify(chatFileRepository, never()).save(any());
        try (Stream<Path> files = Files.list(storageRoot())) {
            assertThat(files).isEmpty();
        }
    }

    @Test
    void 大きすぎる添付は_理由を返して拒む() throws IOException {
        when(planRepository.findFirstByUserIdOrderByCreatedAtDesc(CUSTOMER_ID))
                .thenReturn(Optional.of(plan(PLAN_ID, CUSTOMER_ID, PLANNER_ID)));
        byte[] tooLarge = new byte[FileStorageService.MAX_BYTES + 1];
        System.arraycopy(PNG, 0, tooLarge, 0, PNG.length);

        assertThatThrownBy(() -> service().sendByCustomer(CUSTOMER_ID, "大きい写真", new ChatAttachment("大.png", tooLarge)))
                .isInstanceOf(ChatInputException.class)
                .hasMessageContaining("10MB");
        verify(messageRepository, never()).save(any());
    }

    @Test
    void 添付の保存のあとで取り消されたら_書いたファイルを消す() throws IOException {
        when(planRepository.findFirstByUserIdOrderByCreatedAtDesc(CUSTOMER_ID))
                .thenReturn(Optional.of(plan(PLAN_ID, CUSTOMER_ID, PLANNER_ID)));
        when(messageRepository.save(any(Message.class))).thenAnswer(invocation -> {
            Message saved = invocation.getArgument(0);
            ReflectionTestUtils.setField(saved, "messageId", MESSAGE_ID);
            return saved;
        });
        // FILES の書き込みが失敗して取り消されたことを、同期の登録に対して再現する
        when(chatFileRepository.save(any(ChatFile.class))).thenThrow(new IllegalStateException("DB の失敗"));
        ChatService service = service();

        TransactionSynchronizationManager.initSynchronization();
        try {
            assertThatThrownBy(() -> service.sendByCustomer(CUSTOMER_ID, "写真", new ChatAttachment("a.png", PNG)))
                    .isInstanceOf(IllegalStateException.class);
            List<TransactionSynchronization> syncs = TransactionSynchronizationManager.getSynchronizations();
            syncs.forEach(sync -> sync.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK));
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }

        try (Stream<Path> files = Files.list(storageRoot())) {
            assertThat(files).isEmpty();
        }
    }

    // ---- 一覧 ----

    @Test
    void 一覧の行に_添付の番号と名前と画像かどうかが入る() throws IOException {
        when(planRepository.findFirstByUserIdOrderByCreatedAtDesc(CUSTOMER_ID))
                .thenReturn(Optional.of(plan(PLAN_ID, CUSTOMER_ID, PLANNER_ID)));
        Message message = message(PLAN_ID, CUSTOMER_ID, "写真です", SENT_AT);
        ReflectionTestUtils.setField(message, "messageId", MESSAGE_ID);
        when(messageRepository.findByPlanIdOrderBySentAtAscMessageIdAsc(PLAN_ID)).thenReturn(List.of(message));
        ChatFile file = new ChatFile(MESSAGE_ID, "x.png", "写真.png", "png", PNG.length, SENT_AT);
        ReflectionTestUtils.setField(file, "fileId", FILE_ID);
        when(chatFileRepository.findByMessageIdIn(anyList())).thenReturn(List.of(file));

        List<ChatMessageRow> rows = service().findMessagesForCustomer(CUSTOMER_ID);

        assertThat(rows).hasSize(1);
        ChatMessageRow row = rows.get(0);
        assertThat(row.messageId()).isEqualTo(MESSAGE_ID);
        assertThat(row.hasFile()).isTrue();
        assertThat(row.fileId()).isEqualTo(FILE_ID);
        assertThat(row.fileName()).isEqualTo("写真.png");
        assertThat(row.image()).isTrue();
    }

    // ---- ダウンロード（権限） ----

    @Test
    void 顧客は_自分のプランの添付を受け取れる() throws IOException {
        ChatService service = service();
        ChatFile file = storedFile(service, "写真.png", PNG, MESSAGE_ID);
        when(planRepository.findFirstByUserIdOrderByCreatedAtDesc(CUSTOMER_ID))
                .thenReturn(Optional.of(plan(PLAN_ID, CUSTOMER_ID, PLANNER_ID)));
        when(chatFileRepository.findById(FILE_ID)).thenReturn(Optional.of(file));
        when(messageRepository.findById(MESSAGE_ID)).thenReturn(Optional.of(message(PLAN_ID, CUSTOMER_ID, "写真", SENT_AT)));

        ChatFileDownload download = service.findFileForCustomer(CUSTOMER_ID, FILE_ID);

        assertThat(download.fileName()).isEqualTo("写真.png");
        assertThat(download.type()).isEqualTo(StoredFileType.PNG);
        assertThat(download.path()).exists();
    }

    @Test
    void 顧客は_別のプランの添付を受け取れず_404になる() throws IOException {
        ChatService service = service();
        ChatFile file = storedFile(service, "他人.png", PNG, MESSAGE_ID);
        when(planRepository.findFirstByUserIdOrderByCreatedAtDesc(CUSTOMER_ID))
                .thenReturn(Optional.of(plan(PLAN_ID, CUSTOMER_ID, PLANNER_ID)));
        when(chatFileRepository.findById(FILE_ID)).thenReturn(Optional.of(file));
        // 添付のメッセージは別のプラン（他の顧客のプラン）
        when(messageRepository.findById(MESSAGE_ID)).thenReturn(Optional.of(message(OTHER_PLAN_ID, 3L, "他人", SENT_AT)));

        assertThatThrownBy(() -> service.findFileForCustomer(CUSTOMER_ID, FILE_ID))
                .isInstanceOf(ChatFileNotFoundException.class);
    }

    @Test
    void 担当外のプランナーは_添付も受け取れず_404になる() throws IOException {
        ChatService service = service();
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan(PLAN_ID, CUSTOMER_ID, PLANNER_ID)));

        assertThatThrownBy(() -> service.findFileForPlanner(3L, PLAN_ID, FILE_ID))
                .isInstanceOf(ChatPlanNotFoundException.class);
        verify(chatFileRepository, never()).findById(any());
    }

    @Test
    void 担当プランナーでも_担当プランに属さない添付は_404になる() throws IOException {
        ChatService service = service();
        ChatFile file = storedFile(service, "別.png", PNG, MESSAGE_ID);
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan(PLAN_ID, CUSTOMER_ID, PLANNER_ID)));
        when(chatFileRepository.findById(FILE_ID)).thenReturn(Optional.of(file));
        when(messageRepository.findById(MESSAGE_ID)).thenReturn(Optional.of(message(OTHER_PLAN_ID, 3L, "別", SENT_AT)));

        assertThatThrownBy(() -> service.findFileForPlanner(PLANNER_ID, PLAN_ID, FILE_ID))
                .isInstanceOf(ChatFileNotFoundException.class);
    }

    @Test
    void 担当プランナーは_担当プランの添付を受け取れる() throws IOException {
        ChatService service = service();
        ChatFile file = storedFile(service, "資料.pdf", PDF, MESSAGE_ID);
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan(PLAN_ID, CUSTOMER_ID, PLANNER_ID)));
        when(chatFileRepository.findById(FILE_ID)).thenReturn(Optional.of(file));
        when(messageRepository.findById(MESSAGE_ID)).thenReturn(Optional.of(message(PLAN_ID, PLANNER_ID, "資料", SENT_AT)));

        ChatFileDownload download = service.findFileForPlanner(PLANNER_ID, PLAN_ID, FILE_ID);

        assertThat(download.type()).isEqualTo(StoredFileType.PDF);
        assertThat(download.fileName()).isEqualTo("資料.pdf");
    }

    @Test
    void 存在しない添付と_保存先に無い添付は_404になる() throws IOException {
        ChatService service = service();
        when(planRepository.findFirstByUserIdOrderByCreatedAtDesc(CUSTOMER_ID))
                .thenReturn(Optional.of(plan(PLAN_ID, CUSTOMER_ID, PLANNER_ID)));
        when(chatFileRepository.findById(FILE_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.findFileForCustomer(CUSTOMER_ID, FILE_ID))
                .isInstanceOf(ChatFileNotFoundException.class);

        // FILES には行があるが、保存先のファイルが無い
        ChatFile lost = new ChatFile(MESSAGE_ID, "無い.png", "無い.png", "png", PNG.length, SENT_AT);
        when(chatFileRepository.findById(FILE_ID)).thenReturn(Optional.of(lost));
        when(messageRepository.findById(MESSAGE_ID)).thenReturn(Optional.of(message(PLAN_ID, CUSTOMER_ID, "x", SENT_AT)));

        assertThatThrownBy(() -> service.findFileForCustomer(CUSTOMER_ID, FILE_ID))
                .isInstanceOf(ChatFileNotFoundException.class);
    }

    // ---- 作りの補助 ----

    /** 保存先に実際にファイルを書き、そのファイルを指す FILES の行（番号つき）を作る。 */
    private ChatFile storedFile(ChatService service, String fileName, byte[] data, Long messageId) {
        // 保存は FileStorageService を通して行う（ChatService の内部と同じ場所に書く）
        FileStorageService storage = new FileStorageService(tempDir.resolve("uploads").toString());
        var stored = storage.store(fileName, data);
        ChatFile file = new ChatFile(messageId, stored.relativePath(), fileName, stored.type().code(), stored.size(), SENT_AT);
        ReflectionTestUtils.setField(file, "fileId", FILE_ID);
        return file;
    }

    private Plan plan(Long planId, Long userId, Long plannerId) {
        Plan plan = new Plan();
        ReflectionTestUtils.setField(plan, "planId", planId);
        ReflectionTestUtils.setField(plan, "plannerId", plannerId);
        plan.setUserId(userId);
        plan.setStatus(PlanStatus.PLANNER_PREPARING);
        return plan;
    }

    private Message message(Long planId, Long senderId, String content, LocalDateTime sentAt) {
        Message message = new Message(planId, senderId, content, sentAt);
        ReflectionTestUtils.setField(message, "messageId", MESSAGE_ID);
        return message;
    }
}
