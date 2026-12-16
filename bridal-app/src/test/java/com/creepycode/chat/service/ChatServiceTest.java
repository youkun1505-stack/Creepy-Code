package com.creepycode.chat.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.bind.annotation.ResponseStatus;

import com.creepycode.auth.entity.User;
import com.creepycode.auth.entity.UserRole;
import com.creepycode.auth.repository.UserRepository;
import com.creepycode.chat.dto.ChatMessageRow;
import com.creepycode.chat.dto.ChatScreen;
import com.creepycode.chat.dto.PlannerChatScreen;
import com.creepycode.chat.entity.Message;
import com.creepycode.chat.entity.MessageType;
import com.creepycode.chat.entity.PlannerChatRead;
import com.creepycode.chat.repository.ChatFileRepository;
import com.creepycode.chat.repository.MessageRepository;
import com.creepycode.chat.repository.PlannerChatReadRepository;
import com.creepycode.plan.entity.Plan;
import com.creepycode.plan.entity.PlanStatus;
import com.creepycode.common.storage.FileStorageService;
import com.creepycode.plan.repository.PlanRepository;
import com.creepycode.plan.service.PlanAccessService;
import com.creepycode.plan.service.PlanDraft;
import com.creepycode.plan.service.PlanDraftJson;
import com.creepycode.plan.service.PlanItem;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * チャット（ChatService）の権限の確認・一覧・送信のテスト。DB には繋がず、Repository は偽物にする。
 */
class ChatServiceTest {

    private static final Long CUSTOMER_ID = 1L;
    private static final Long OTHER_CUSTOMER_ID = 2L;
    private static final Long PLANNER_ID = 5L;
    private static final Long OTHER_PLANNER_ID = 6L;
    private static final Long PLAN_ID = 10L;
    private static final Long OTHER_PLAN_ID = 11L;
    private static final LocalDateTime SENT_AT = LocalDateTime.of(2026, 11, 20, 9, 0);

    private final PlanRepository planRepository = mock(PlanRepository.class);
    private final MessageRepository messageRepository = mock(MessageRepository.class);
    private final UserRepository userRepository = mock(UserRepository.class);
    private final ChatFileRepository chatFileRepository = mock(ChatFileRepository.class);
    private final FileStorageService fileStorageService = mock(FileStorageService.class);
    private final PlannerChatReadRepository plannerChatReadRepository = mock(PlannerChatReadRepository.class);
    private final PlanDraftJson planDraftJson = new PlanDraftJson(new ObjectMapper());
    private final PlanAccessService planAccessService = new PlanAccessService(planRepository, userRepository);
    private final ChatService service = new ChatService(planAccessService, messageRepository, userRepository,
            chatFileRepository, fileStorageService, planDraftJson, plannerChatReadRepository);

    @BeforeEach
    void setUp() {
        when(userRepository.findByUserIdAndRoleAndDeletedAtIsNull(CUSTOMER_ID, UserRole.CUSTOMER))
                .thenReturn(Optional.of(user(CUSTOMER_ID, "山田 花子", null)));
        when(userRepository.findByUserIdAndRoleAndDeletedAtIsNull(PLANNER_ID, UserRole.PLANNER))
                .thenReturn(Optional.of(user(PLANNER_ID, "担当 太郎", null)));
    }

    // ---- 顧客 ----

    @Test
    void 顧客の一覧は_自分の送信かどうかと名前と本文と送信日時を持つ行で返す() {
        when(planRepository.findFirstByUserIdOrderByCreatedAtDesc(CUSTOMER_ID)).thenReturn(Optional.of(plan(PLAN_ID, CUSTOMER_ID, PLANNER_ID)));
        when(messageRepository.findByPlanIdOrderBySentAtAscMessageIdAsc(PLAN_ID)).thenReturn(List.of(
                message(PLAN_ID, CUSTOMER_ID, "よろしくお願いします", SENT_AT),
                message(PLAN_ID, PLANNER_ID, "承知しました", SENT_AT.plusMinutes(1))));
        when(userRepository.findById(CUSTOMER_ID)).thenReturn(Optional.of(user(CUSTOMER_ID, "山田 花子", null)));
        when(userRepository.findById(PLANNER_ID)).thenReturn(Optional.of(user(PLANNER_ID, "担当 太郎", null)));

        List<ChatMessageRow> rows = service.findMessagesForCustomer(CUSTOMER_ID);

        assertThat(rows).containsExactly(
                new ChatMessageRow(true, "山田 花子", "よろしくお願いします", SENT_AT),
                new ChatMessageRow(false, "担当 太郎", "承知しました", SENT_AT.plusMinutes(1)));
    }

    @Test
    void 顧客の一覧と送信は_自分の一番新しいプランだけを使い_他のプランのメッセージは混ざらない() {
        when(planRepository.findFirstByUserIdOrderByCreatedAtDesc(CUSTOMER_ID)).thenReturn(Optional.of(plan(PLAN_ID, CUSTOMER_ID, PLANNER_ID)));
        when(messageRepository.findByPlanIdOrderBySentAtAscMessageIdAsc(PLAN_ID)).thenReturn(List.of());

        service.findMessagesForCustomer(CUSTOMER_ID);
        service.sendByCustomer(CUSTOMER_ID, "こんにちは", null);

        verify(messageRepository).findByPlanIdOrderBySentAtAscMessageIdAsc(PLAN_ID);
        verify(messageRepository, never()).findByPlanIdOrderBySentAtAscMessageIdAsc(OTHER_PLAN_ID);
        ArgumentCaptor<Message> saved = ArgumentCaptor.forClass(Message.class);
        verify(messageRepository).save(saved.capture());
        assertThat(saved.getValue().getPlanId()).isEqualTo(PLAN_ID);
    }

    @Test
    void 顧客の画面は_お客様確認中で担当が決まっていれば合意できると返す() {
        Plan plan = plan(PLAN_ID, CUSTOMER_ID, PLANNER_ID);
        plan.setStatus(PlanStatus.CUSTOMER_REVIEWING);
        when(planRepository.findFirstByUserIdOrderByCreatedAtDesc(CUSTOMER_ID)).thenReturn(Optional.of(plan));
        when(messageRepository.findByPlanIdOrderBySentAtAscMessageIdAsc(PLAN_ID)).thenReturn(List.of());

        ChatScreen screen = service.findScreenForCustomer(CUSTOMER_ID);

        assertThat(screen.agreeable()).isTrue();
        assertThat(screen.agreed()).isFalse();
    }

    @Test
    void 顧客の画面は_準備中なら合意できず_合意済みなら合意済みと返す() {
        Plan preparing = plan(PLAN_ID, CUSTOMER_ID, PLANNER_ID);
        when(planRepository.findFirstByUserIdOrderByCreatedAtDesc(CUSTOMER_ID)).thenReturn(Optional.of(preparing));
        when(messageRepository.findByPlanIdOrderBySentAtAscMessageIdAsc(PLAN_ID)).thenReturn(List.of());

        ChatScreen preparingScreen = service.findScreenForCustomer(CUSTOMER_ID);
        assertThat(preparingScreen.agreeable()).isFalse();
        assertThat(preparingScreen.agreed()).isFalse();

        Plan agreed = plan(PLAN_ID, CUSTOMER_ID, PLANNER_ID);
        agreed.setStatus(PlanStatus.AGREED);
        when(planRepository.findFirstByUserIdOrderByCreatedAtDesc(CUSTOMER_ID)).thenReturn(Optional.of(agreed));

        ChatScreen agreedScreen = service.findScreenForCustomer(CUSTOMER_ID);
        assertThat(agreedScreen.agreeable()).isFalse();
        assertThat(agreedScreen.agreed()).isTrue();
    }

    @Test
    void 顧客の送信は_送信者を顧客本人にして_前後の空白を取った本文を保存する() {
        when(planRepository.findFirstByUserIdOrderByCreatedAtDesc(CUSTOMER_ID)).thenReturn(Optional.of(plan(PLAN_ID, CUSTOMER_ID, PLANNER_ID)));

        service.sendByCustomer(CUSTOMER_ID, "  式場の希望日について相談です  ", null);

        ArgumentCaptor<Message> saved = ArgumentCaptor.forClass(Message.class);
        verify(messageRepository).save(saved.capture());
        assertThat(saved.getValue().getPlanId()).isEqualTo(PLAN_ID);
        assertThat(saved.getValue().getSenderId()).isEqualTo(CUSTOMER_ID);
        assertThat(saved.getValue().getContent()).isEqualTo("式場の希望日について相談です");
        assertThat(saved.getValue().getSentAt()).isNotNull();
    }

    @Test
    void 顧客にプランが無いときは_一覧も送信も_プランが無い例外で拒む() {
        when(planRepository.findFirstByUserIdOrderByCreatedAtDesc(CUSTOMER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.findMessagesForCustomer(CUSTOMER_ID))
                .isInstanceOf(ChatPlanNotFoundException.class);
        assertThatThrownBy(() -> service.sendByCustomer(CUSTOMER_ID, "こんにちは", null))
                .isInstanceOf(ChatPlanNotFoundException.class);
        verify(messageRepository, never()).save(any());
    }

    @Test
    void 担当プランナーが未定の送信は_拒み_入力の誤りとは別の例外にして_保存しない() {
        when(planRepository.findFirstByUserIdOrderByCreatedAtDesc(CUSTOMER_ID)).thenReturn(Optional.of(plan(PLAN_ID, CUSTOMER_ID, null)));

        assertThatThrownBy(() -> service.sendByCustomer(CUSTOMER_ID, "こんにちは", null))
                .isInstanceOf(ChatPlannerNotAssignedException.class)
                .hasMessage("担当プランナーが決まるとチャットを使えます")
                .isNotInstanceOf(ChatInputException.class);
        verify(messageRepository, never()).save(any());
    }

    @Test
    void 担当プランナーが未定でも_一覧は見られる() {
        when(planRepository.findFirstByUserIdOrderByCreatedAtDesc(CUSTOMER_ID)).thenReturn(Optional.of(plan(PLAN_ID, CUSTOMER_ID, null)));
        when(messageRepository.findByPlanIdOrderBySentAtAscMessageIdAsc(PLAN_ID)).thenReturn(List.of());

        assertThat(service.findMessagesForCustomer(CUSTOMER_ID)).isEmpty();
    }

    @Test
    void 顧客の画面の中身は_担当が決まっているかと一覧を持つ() {
        when(planRepository.findFirstByUserIdOrderByCreatedAtDesc(CUSTOMER_ID)).thenReturn(Optional.of(plan(PLAN_ID, CUSTOMER_ID, PLANNER_ID)));
        when(messageRepository.findByPlanIdOrderBySentAtAscMessageIdAsc(PLAN_ID)).thenReturn(List.of(
                message(PLAN_ID, CUSTOMER_ID, "よろしくお願いします", SENT_AT)));
        when(userRepository.findById(CUSTOMER_ID)).thenReturn(Optional.of(user(CUSTOMER_ID, "山田 花子", null)));

        ChatScreen screen = service.findScreenForCustomer(CUSTOMER_ID);

        assertThat(screen.plannerAssigned()).isTrue();
        assertThat(screen.messages()).containsExactly(
                new ChatMessageRow(true, "山田 花子", "よろしくお願いします", SENT_AT));
    }

    @Test
    void 顧客の画面の中身は_担当未定なら_担当未定として一覧も返す() {
        when(planRepository.findFirstByUserIdOrderByCreatedAtDesc(CUSTOMER_ID)).thenReturn(Optional.of(plan(PLAN_ID, CUSTOMER_ID, null)));
        when(messageRepository.findByPlanIdOrderBySentAtAscMessageIdAsc(PLAN_ID)).thenReturn(List.of());

        ChatScreen screen = service.findScreenForCustomer(CUSTOMER_ID);

        assertThat(screen.plannerAssigned()).isFalse();
        assertThat(screen.messages()).isEmpty();
    }

    @Test
    void 顧客にプランが無いときは_画面の中身も_プランが無い例外で返す() {
        when(planRepository.findFirstByUserIdOrderByCreatedAtDesc(CUSTOMER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.findScreenForCustomer(CUSTOMER_ID))
                .isInstanceOf(ChatPlanNotFoundException.class);
    }

    // ---- プランナー ----

    @Test
    void 担当プランナーの一覧は_自分の送信かどうかと名前を付けて返す() {
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan(PLAN_ID, CUSTOMER_ID, PLANNER_ID)));
        when(messageRepository.findByPlanIdOrderBySentAtAscMessageIdAsc(PLAN_ID)).thenReturn(List.of(
                message(PLAN_ID, CUSTOMER_ID, "質問です", SENT_AT),
                message(PLAN_ID, PLANNER_ID, "お答えします", SENT_AT.plusMinutes(1))));
        when(userRepository.findById(CUSTOMER_ID)).thenReturn(Optional.of(user(CUSTOMER_ID, "山田 花子", null)));
        when(userRepository.findById(PLANNER_ID)).thenReturn(Optional.of(user(PLANNER_ID, "担当 太郎", null)));

        List<ChatMessageRow> rows = service.findMessagesForPlanner(PLANNER_ID, PLAN_ID);

        assertThat(rows).containsExactly(
                new ChatMessageRow(false, "山田 花子", "質問です", SENT_AT),
                new ChatMessageRow(true, "担当 太郎", "お答えします", SENT_AT.plusMinutes(1)));
    }

    @Test
    void 担当プランナーの送信は_送信者をプランナー本人にして保存する() {
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan(PLAN_ID, CUSTOMER_ID, PLANNER_ID)));

        service.sendByPlanner(PLANNER_ID, PLAN_ID, "見積もりをお送りします", null);

        ArgumentCaptor<Message> saved = ArgumentCaptor.forClass(Message.class);
        verify(messageRepository).save(saved.capture());
        assertThat(saved.getValue().getPlanId()).isEqualTo(PLAN_ID);
        assertThat(saved.getValue().getSenderId()).isEqualTo(PLANNER_ID);
        assertThat(saved.getValue().getContent()).isEqualTo("見積もりをお送りします");
    }

    @Test
    void 担当外のプランナーは_一覧も送信も_404の例外で拒み_保存しない() {
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan(PLAN_ID, CUSTOMER_ID, PLANNER_ID)));

        assertThatThrownBy(() -> service.findMessagesForPlanner(OTHER_PLANNER_ID, PLAN_ID))
                .isInstanceOf(ChatPlanNotFoundException.class);
        assertThatThrownBy(() -> service.sendByPlanner(OTHER_PLANNER_ID, PLAN_ID, "こんにちは", null))
                .isInstanceOf(ChatPlanNotFoundException.class);
        verify(messageRepository, never()).findByPlanIdOrderBySentAtAscMessageIdAsc(any());
        verify(messageRepository, never()).save(any());
    }

    @Test
    void 担当未定のプランは_プランナーにとっても担当外として拒む() {
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan(PLAN_ID, CUSTOMER_ID, null)));

        assertThatThrownBy(() -> service.findMessagesForPlanner(PLANNER_ID, PLAN_ID))
                .isInstanceOf(ChatPlanNotFoundException.class);
        assertThatThrownBy(() -> service.sendByPlanner(PLANNER_ID, PLAN_ID, "こんにちは", null))
                .isInstanceOf(ChatPlanNotFoundException.class);
        verify(messageRepository, never()).save(any());
    }

    @Test
    void 削除されたプランナーは_PLANNER_IDが一致しても404の例外で拒み_保存しない() {
        when(userRepository.findByUserIdAndRoleAndDeletedAtIsNull(PLANNER_ID, UserRole.PLANNER))
                .thenReturn(Optional.empty());
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan(PLAN_ID, CUSTOMER_ID, PLANNER_ID)));

        assertThatThrownBy(() -> service.findMessagesForPlanner(PLANNER_ID, PLAN_ID))
                .isInstanceOf(ChatPlanNotFoundException.class);
        assertThatThrownBy(() -> service.sendByPlanner(PLANNER_ID, PLAN_ID, "こんにちは", null))
                .isInstanceOf(ChatPlanNotFoundException.class);
        verify(messageRepository, never()).save(any());
    }

    @Test
    void 存在しないプランは_担当外と同じ例外で拒む() {
        when(planRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.findMessagesForPlanner(PLANNER_ID, 99L))
                .isInstanceOf(ChatPlanNotFoundException.class);
        assertThatThrownBy(() -> service.sendByPlanner(PLANNER_ID, 99L, "こんにちは", null))
                .isInstanceOf(ChatPlanNotFoundException.class);
        verify(messageRepository, never()).save(any());
    }

    @Test
    void 担当外や存在しないプランの例外は_404で返せる印を付けている() {
        ResponseStatus status = ChatPlanNotFoundException.class.getAnnotation(ResponseStatus.class);

        assertThat(status).isNotNull();
        assertThat(status.value()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    // ---- 本文の確かめ ----

    @Test
    void 空や空白だけの本文は_入力の誤りとして拒み_保存しない() {
        when(planRepository.findFirstByUserIdOrderByCreatedAtDesc(CUSTOMER_ID)).thenReturn(Optional.of(plan(PLAN_ID, CUSTOMER_ID, PLANNER_ID)));

        for (String content : new String[] {null, "", "   ", "　　"}) {
            assertThatThrownBy(() -> service.sendByCustomer(CUSTOMER_ID, content, null))
                    .isInstanceOf(ChatInputException.class)
                    .hasMessage("メッセージを入力してください");
        }
        verify(messageRepository, never()).save(any());
    }

    @Test
    void 本文が2000文字ちょうどなら_送れる() {
        when(planRepository.findFirstByUserIdOrderByCreatedAtDesc(CUSTOMER_ID)).thenReturn(Optional.of(plan(PLAN_ID, CUSTOMER_ID, PLANNER_ID)));

        service.sendByCustomer(CUSTOMER_ID, "あ".repeat(ChatService.MAX_CONTENT_LENGTH), null);

        verify(messageRepository).save(any(Message.class));
    }

    @Test
    void 本文が2001文字なら_入力の誤りとして拒み_保存しない() {
        when(planRepository.findFirstByUserIdOrderByCreatedAtDesc(CUSTOMER_ID)).thenReturn(Optional.of(plan(PLAN_ID, CUSTOMER_ID, PLANNER_ID)));

        assertThatThrownBy(() -> service.sendByCustomer(CUSTOMER_ID, "あ".repeat(ChatService.MAX_CONTENT_LENGTH + 1), null))
                .isInstanceOf(ChatInputException.class)
                .hasMessage("メッセージは2000文字以内で入力してください");
        verify(messageRepository, never()).save(any());
    }

    @Test
    void 本文の上限は_前後の空白を取ったあとの文字数で数える() {
        when(planRepository.findFirstByUserIdOrderByCreatedAtDesc(CUSTOMER_ID)).thenReturn(Optional.of(plan(PLAN_ID, CUSTOMER_ID, PLANNER_ID)));

        service.sendByCustomer(CUSTOMER_ID, "  " + "あ".repeat(ChatService.MAX_CONTENT_LENGTH) + "  ", null);

        verify(messageRepository).save(any(Message.class));
    }

    // ---- 送信者の名前 ----

    @Test
    void 送信者が削除済みや見つからないときは_名前を不明にして一覧に残す() {
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan(PLAN_ID, CUSTOMER_ID, PLANNER_ID)));
        when(messageRepository.findByPlanIdOrderBySentAtAscMessageIdAsc(PLAN_ID)).thenReturn(List.of(
                message(PLAN_ID, CUSTOMER_ID, "削除された人の発言", SENT_AT),
                message(PLAN_ID, OTHER_CUSTOMER_ID, "見つからない人の発言", SENT_AT)));
        when(userRepository.findById(CUSTOMER_ID)).thenReturn(Optional.of(user(CUSTOMER_ID, "削除済み", LocalDateTime.of(2026, 11, 1, 0, 0))));
        when(userRepository.findById(OTHER_CUSTOMER_ID)).thenReturn(Optional.empty());

        List<ChatMessageRow> rows = service.findMessagesForPlanner(PLANNER_ID, PLAN_ID);

        assertThat(rows).extracting(ChatMessageRow::senderName).containsExactly("（不明）", "（不明）");
        assertThat(rows).extracting(ChatMessageRow::content).containsExactly("削除された人の発言", "見つからない人の発言");
    }

    // ---- プランナーの画面 ----

    @Test
    void プランナーの画面の中身は_お客様の名前と一覧を持つ() {
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan(PLAN_ID, CUSTOMER_ID, PLANNER_ID)));
        when(messageRepository.findByPlanIdOrderBySentAtAscMessageIdAsc(PLAN_ID)).thenReturn(List.of(
                message(PLAN_ID, CUSTOMER_ID, "よろしくお願いします", SENT_AT),
                message(PLAN_ID, PLANNER_ID, "承知しました", SENT_AT.plusMinutes(1))));
        when(userRepository.findById(CUSTOMER_ID)).thenReturn(Optional.of(user(CUSTOMER_ID, "山田 花子", null)));
        when(userRepository.findById(PLANNER_ID)).thenReturn(Optional.of(user(PLANNER_ID, "担当 太郎", null)));

        PlannerChatScreen screen = service.findScreenForPlanner(PLANNER_ID, PLAN_ID);

        assertThat(screen.customerName()).isEqualTo("山田 花子");
        assertThat(screen.messages()).containsExactly(
                new ChatMessageRow(false, "山田 花子", "よろしくお願いします", SENT_AT),
                new ChatMessageRow(true, "担当 太郎", "承知しました", SENT_AT.plusMinutes(1)));
    }

    @Test
    void プランナーの画面の中身は_担当外のプランなら_404の例外で拒み_一覧を読まない() {
        when(planRepository.findById(OTHER_PLAN_ID)).thenReturn(Optional.of(plan(OTHER_PLAN_ID, OTHER_CUSTOMER_ID, OTHER_PLANNER_ID)));

        assertThatThrownBy(() -> service.findScreenForPlanner(PLANNER_ID, OTHER_PLAN_ID))
                .isInstanceOf(ChatPlanNotFoundException.class);
        verify(messageRepository, never()).findByPlanIdOrderBySentAtAscMessageIdAsc(any());
    }

    @Test
    void プランナーの画面の中身は_存在しないプランなら_404の例外で拒む() {
        when(planRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.findScreenForPlanner(PLANNER_ID, 99L))
                .isInstanceOf(ChatPlanNotFoundException.class);
    }

    // ---- 「見た」の記録（P-17 を開いたとき） ----

    @Test
    void 担当プランナーがP17を開くと_記録が無ければ_プランと担当と今の時刻の行を作る() {
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan(PLAN_ID, CUSTOMER_ID, PLANNER_ID)));
        when(plannerChatReadRepository.findById(PLAN_ID)).thenReturn(Optional.empty());
        LocalDateTime before = LocalDateTime.now();

        service.findScreenForPlanner(PLANNER_ID, PLAN_ID);

        ArgumentCaptor<PlannerChatRead> saved = ArgumentCaptor.forClass(PlannerChatRead.class);
        verify(plannerChatReadRepository).save(saved.capture());
        assertThat(saved.getValue().getPlanId()).isEqualTo(PLAN_ID);
        assertThat(saved.getValue().getPlannerId()).isEqualTo(PLANNER_ID);
        assertThat(saved.getValue().getLastReadAt()).isBetween(before, LocalDateTime.now());
    }

    @Test
    void 担当プランナーがP17を開くと_記録が有れば_担当と時刻を今のものに更新する() {
        LocalDateTime old = LocalDateTime.of(2026, 12, 1, 8, 0);
        PlannerChatRead existing = new PlannerChatRead(PLAN_ID, PLANNER_ID, old);
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan(PLAN_ID, CUSTOMER_ID, PLANNER_ID)));
        when(plannerChatReadRepository.findById(PLAN_ID)).thenReturn(Optional.of(existing));
        LocalDateTime before = LocalDateTime.now();

        service.findScreenForPlanner(PLANNER_ID, PLAN_ID);

        ArgumentCaptor<PlannerChatRead> saved = ArgumentCaptor.forClass(PlannerChatRead.class);
        verify(plannerChatReadRepository).save(saved.capture());
        assertThat(saved.getValue()).isSameAs(existing);
        assertThat(saved.getValue().getPlannerId()).isEqualTo(PLANNER_ID);
        assertThat(saved.getValue().getLastReadAt()).isAfter(old).isBetween(before, LocalDateTime.now());
    }

    @Test
    void 担当が替わったあと_新しい担当がP17を開くと_記録の担当が新しい担当になる() {
        PlannerChatRead existing = new PlannerChatRead(PLAN_ID, OTHER_PLANNER_ID,
                LocalDateTime.of(2026, 12, 1, 8, 0));
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan(PLAN_ID, CUSTOMER_ID, PLANNER_ID)));
        when(plannerChatReadRepository.findById(PLAN_ID)).thenReturn(Optional.of(existing));

        service.findScreenForPlanner(PLANNER_ID, PLAN_ID);

        ArgumentCaptor<PlannerChatRead> saved = ArgumentCaptor.forClass(PlannerChatRead.class);
        verify(plannerChatReadRepository).save(saved.capture());
        assertThat(saved.getValue().getPlannerId()).isEqualTo(PLANNER_ID);
    }

    @Test
    void 担当外のプランナーがP17を開いても_記録は作らず_404の例外で拒む() {
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan(PLAN_ID, CUSTOMER_ID, PLANNER_ID)));

        assertThatThrownBy(() -> service.findScreenForPlanner(OTHER_PLANNER_ID, PLAN_ID))
                .isInstanceOf(ChatPlanNotFoundException.class);
        verify(plannerChatReadRepository, never()).findById(any());
        verify(plannerChatReadRepository, never()).save(any());
    }

    // ---- 現在のプランを送る ----

    @Test
    void 顧客がプランを送ると_種類PLANで_状態の名前と大枠の項目を本文にして保存する() {
        Plan plan = plan(PLAN_ID, CUSTOMER_ID, PLANNER_ID);
        plan.setAiDraft(draftJson("海辺の小さな式"));
        when(planRepository.findFirstByUserIdOrderByCreatedAtDesc(CUSTOMER_ID)).thenReturn(Optional.of(plan));

        service.sendPlanByCustomer(CUSTOMER_ID);

        ArgumentCaptor<Message> saved = ArgumentCaptor.forClass(Message.class);
        verify(messageRepository).save(saved.capture());
        Message message = saved.getValue();
        assertThat(message.getPlanId()).isEqualTo(PLAN_ID);
        assertThat(message.getSenderId()).isEqualTo(CUSTOMER_ID);
        assertThat(message.getMessageType()).isEqualTo(MessageType.PLAN);
        assertThat(message.getSentAt()).isNotNull();
        assertThat(message.getContent().lines()).hasSize(13);
        assertThat(message.getContent()).startsWith("現在のプランの状態：担当プランナーが準備中\n大枠の提案：\n");
        assertThat(message.getContent()).contains("・コンセプト：海辺の小さな式\n");
        assertThat(message.getContent()).contains("・予算の配分の目安：海辺の小さな式");
        assertThat(message.getContent()).doesNotContain("/plan").doesNotContain("reason");
    }

    @Test
    void 担当プランナーがプランを送ると_送信者はプランナー本人で_種類はPLANになる() {
        Plan plan = plan(PLAN_ID, CUSTOMER_ID, PLANNER_ID);
        plan.setAiDraft(draftJson("落ち着いた式"));
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan));

        service.sendPlanByPlanner(PLANNER_ID, PLAN_ID);

        ArgumentCaptor<Message> saved = ArgumentCaptor.forClass(Message.class);
        verify(messageRepository).save(saved.capture());
        assertThat(saved.getValue().getPlanId()).isEqualTo(PLAN_ID);
        assertThat(saved.getValue().getSenderId()).isEqualTo(PLANNER_ID);
        assertThat(saved.getValue().getMessageType()).isEqualTo(MessageType.PLAN);
        assertThat(saved.getValue().getContent()).contains("・挙式スタイル：落ち着いた式");
    }

    @Test
    void プランの要点の提案は_40字で切って送る() {
        Plan plan = plan(PLAN_ID, CUSTOMER_ID, PLANNER_ID);
        plan.setAiDraft(draftJson("あ".repeat(41)));
        when(planRepository.findFirstByUserIdOrderByCreatedAtDesc(CUSTOMER_ID)).thenReturn(Optional.of(plan));

        service.sendPlanByCustomer(CUSTOMER_ID);

        ArgumentCaptor<Message> saved = ArgumentCaptor.forClass(Message.class);
        verify(messageRepository).save(saved.capture());
        assertThat(saved.getValue().getContent()).contains("・コンセプト：" + "あ".repeat(40) + "\n");
        assertThat(saved.getValue().getContent()).doesNotContain("あ".repeat(41));
    }

    @Test
    void 大枠がまだ無いプランは_状態の名前と_大枠はまだありませんを送る() {
        Plan plan = plan(PLAN_ID, CUSTOMER_ID, PLANNER_ID);
        plan.setAiDraft(null);
        when(planRepository.findFirstByUserIdOrderByCreatedAtDesc(CUSTOMER_ID)).thenReturn(Optional.of(plan));

        service.sendPlanByCustomer(CUSTOMER_ID);

        ArgumentCaptor<Message> saved = ArgumentCaptor.forClass(Message.class);
        verify(messageRepository).save(saved.capture());
        assertThat(saved.getValue().getContent()).isEqualTo("現在のプランの状態：担当プランナーが準備中\n大枠はまだありません");
        assertThat(saved.getValue().getMessageType()).isEqualTo(MessageType.PLAN);
    }

    @Test
    void 大枠が読めないプランも_大枠はまだありませんを送る() {
        Plan plan = plan(PLAN_ID, CUSTOMER_ID, PLANNER_ID);
        plan.setAiDraft("これは JSON ではありません");
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan));

        service.sendPlanByPlanner(PLANNER_ID, PLAN_ID);

        ArgumentCaptor<Message> saved = ArgumentCaptor.forClass(Message.class);
        verify(messageRepository).save(saved.capture());
        assertThat(saved.getValue().getContent()).endsWith("大枠はまだありません");
    }

    @Test
    void 担当プランナーが未定の顧客は_プランを送れず_保存しない() {
        Plan plan = plan(PLAN_ID, CUSTOMER_ID, null);
        plan.setAiDraft(draftJson("海辺の小さな式"));
        when(planRepository.findFirstByUserIdOrderByCreatedAtDesc(CUSTOMER_ID)).thenReturn(Optional.of(plan));

        assertThatThrownBy(() -> service.sendPlanByCustomer(CUSTOMER_ID))
                .isInstanceOf(ChatPlannerNotAssignedException.class)
                .isNotInstanceOf(ChatInputException.class);
        verify(messageRepository, never()).save(any());
    }

    @Test
    void 顧客にプランが無いときは_プランを送れず_保存しない() {
        when(planRepository.findFirstByUserIdOrderByCreatedAtDesc(CUSTOMER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.sendPlanByCustomer(CUSTOMER_ID))
                .isInstanceOf(ChatPlanNotFoundException.class);
        verify(messageRepository, never()).save(any());
    }

    @Test
    void 担当外のプランナーは_プランを送れず_保存しない() {
        Plan plan = plan(PLAN_ID, CUSTOMER_ID, PLANNER_ID);
        plan.setAiDraft(draftJson("海辺の小さな式"));
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan));

        assertThatThrownBy(() -> service.sendPlanByPlanner(OTHER_PLANNER_ID, PLAN_ID))
                .isInstanceOf(ChatPlanNotFoundException.class);
        verify(messageRepository, never()).save(any());
    }

    @Test
    void 担当未定のプランは_プランナーからも送れず_保存しない() {
        Plan plan = plan(PLAN_ID, CUSTOMER_ID, null);
        plan.setAiDraft(draftJson("海辺の小さな式"));
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan));

        assertThatThrownBy(() -> service.sendPlanByPlanner(PLANNER_ID, PLAN_ID))
                .isInstanceOf(ChatPlanNotFoundException.class);
        verify(messageRepository, never()).save(any());
    }

    @Test
    void 一覧では_プランの要点のメッセージを種類PLANとして見分けられる() {
        when(planRepository.findFirstByUserIdOrderByCreatedAtDesc(CUSTOMER_ID)).thenReturn(Optional.of(plan(PLAN_ID, CUSTOMER_ID, PLANNER_ID)));
        when(messageRepository.findByPlanIdOrderBySentAtAscMessageIdAsc(PLAN_ID)).thenReturn(List.of(
                message(PLAN_ID, CUSTOMER_ID, "よろしくお願いします", SENT_AT),
                new Message(PLAN_ID, CUSTOMER_ID, "現在のプランの状態：担当プランナーが準備中", SENT_AT.plusMinutes(1), MessageType.PLAN)));
        when(userRepository.findById(CUSTOMER_ID)).thenReturn(Optional.of(user(CUSTOMER_ID, "山田 花子", null)));

        List<ChatMessageRow> rows = service.findMessagesForCustomer(CUSTOMER_ID);

        assertThat(rows).extracting(ChatMessageRow::isPlan).containsExactly(false, true);
        assertThat(rows.get(1).messageType()).isEqualTo(MessageType.PLAN);
    }

    @Test
    void メッセージの種類は_決まっていないときTEXTになる() {
        assertThat(new Message().getMessageType()).isEqualTo(MessageType.TEXT);
        assertThat(new Message(PLAN_ID, CUSTOMER_ID, "こんにちは", SENT_AT).getMessageType()).isEqualTo(MessageType.TEXT);
        assertThat(new Message(PLAN_ID, CUSTOMER_ID, "こんにちは", SENT_AT, MessageType.PLAN).getMessageType())
                .isEqualTo(MessageType.PLAN);
    }

    // ---- 作りの補助 ----

    /** 11項目すべての提案を同じ文にした大枠の JSON（AI_DRAFT に入れる形）を作る。 */
    private String draftJson(String proposal) {
        List<PlanDraft.Item> items = Arrays.stream(PlanItem.values())
                .map(item -> new PlanDraft.Item(item, proposal, "理由"))
                .toList();
        return planDraftJson.toDraftJson(new PlanDraft(items));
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
        return new Message(planId, senderId, content, sentAt);
    }

    private User user(Long userId, String name, LocalDateTime deletedAt) {
        User user = new User();
        ReflectionTestUtils.setField(user, "userId", userId);
        user.setName(name);
        user.setDeletedAt(deletedAt);
        return user;
    }
}
