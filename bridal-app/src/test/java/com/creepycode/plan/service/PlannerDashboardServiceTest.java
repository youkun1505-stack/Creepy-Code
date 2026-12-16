package com.creepycode.plan.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.lang.reflect.Method;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import com.creepycode.auth.entity.User;
import com.creepycode.auth.entity.UserRole;
import com.creepycode.auth.repository.UserRepository;
import com.creepycode.chat.entity.PlannerChatRead;
import com.creepycode.chat.repository.MessageRepository;
import com.creepycode.chat.repository.PlannerChatReadRepository;
import com.creepycode.plan.dto.PlannerPlanRow;
import com.creepycode.plan.entity.Plan;
import com.creepycode.plan.entity.PlanStatus;
import com.creepycode.plan.repository.PlanRepository;

/**
 * プランナーダッシュボード（P-15）の一覧（PlannerDashboardService）のテスト。DB は使わず、Repository は偽物にする。
 */
class PlannerDashboardServiceTest {

    private static final Long PLANNER_ID = 5L;

    private final PlanRepository planRepository = mock(PlanRepository.class);
    private final UserRepository userRepository = mock(UserRepository.class);
    private final MessageRepository messageRepository = mock(MessageRepository.class);
    private final PlannerChatReadRepository plannerChatReadRepository = mock(PlannerChatReadRepository.class);
    private final PlanAccessService planAccessService = new PlanAccessService(planRepository, userRepository);
    private final PlannerDashboardService service = new PlannerDashboardService(
            planAccessService, userRepository, messageRepository, plannerChatReadRepository);

    @BeforeEach
    void setUp() {
        User planner = new User();
        planner.setRole(UserRole.PLANNER);
        when(userRepository.findByUserIdAndRoleAndDeletedAtIsNull(PLANNER_ID, UserRole.PLANNER))
                .thenReturn(Optional.of(planner));
    }

    @Test
    void 担当プランを_お客様の名前とステータスの表示名と更新日時にして返す() throws Exception {
        Plan plan = plan(10L, 1L, PlanStatus.PLANNER_PREPARING, LocalDateTime.of(2026, 11, 20, 9, 0));
        when(planRepository.findByPlannerIdOrderByUpdatedAtDesc(PLANNER_ID)).thenReturn(List.of(plan));
        when(userRepository.findById(1L)).thenReturn(Optional.of(customer(1L, "山田 花子", null)));

        List<PlannerPlanRow> rows = service.findPlans(PLANNER_ID);

        assertThat(rows).containsExactly(
                new PlannerPlanRow(10L, "山田 花子", "詳細プランの作成待ち", LocalDateTime.of(2026, 11, 20, 9, 0), false));
    }

    @Test
    void 詳細プランの作成待ちのプランは_一覧の上に出て_ほかは更新日時の新しい順のまま() {
        Plan reviewing = plan(10L, 1L, PlanStatus.CUSTOMER_REVIEWING, LocalDateTime.of(2026, 11, 25, 8, 0));
        Plan preparingOlder = plan(11L, 2L, PlanStatus.PLANNER_PREPARING, LocalDateTime.of(2026, 11, 10, 8, 0));
        Plan agreed = plan(12L, 3L, PlanStatus.AGREED, LocalDateTime.of(2026, 11, 20, 8, 0));
        Plan preparingNewer = plan(13L, 4L, PlanStatus.PLANNER_PREPARING, LocalDateTime.of(2026, 11, 5, 8, 0));
        when(planRepository.findByPlannerIdOrderByUpdatedAtDesc(PLANNER_ID))
                .thenReturn(List.of(reviewing, preparingOlder, agreed, preparingNewer));
        when(userRepository.findById(1L)).thenReturn(Optional.of(customer(1L, "佐藤", null)));
        when(userRepository.findById(2L)).thenReturn(Optional.of(customer(2L, "鈴木", null)));
        when(userRepository.findById(3L)).thenReturn(Optional.of(customer(3L, "高橋", null)));
        when(userRepository.findById(4L)).thenReturn(Optional.of(customer(4L, "田中", null)));

        List<PlannerPlanRow> rows = service.findPlans(PLANNER_ID);

        assertThat(rows).extracting(PlannerPlanRow::planId).containsExactly(11L, 13L, 10L, 12L);
        assertThat(rows).extracting(PlannerPlanRow::statusLabel).containsExactly(
                "詳細プランの作成待ち", "詳細プランの作成待ち", "お客様が確認中", "合意済み");
    }

    @Test
    void 全部の担当プランが作成待ちのときは_一覧の上に並べ替えず_更新日時の新しい順のまま() {
        Plan newer = plan(10L, 1L, PlanStatus.PLANNER_PREPARING, LocalDateTime.of(2026, 11, 20, 8, 0));
        Plan older = plan(11L, 2L, PlanStatus.PLANNER_PREPARING, LocalDateTime.of(2026, 11, 10, 8, 0));
        when(planRepository.findByPlannerIdOrderByUpdatedAtDesc(PLANNER_ID)).thenReturn(List.of(newer, older));
        when(userRepository.findById(1L)).thenReturn(Optional.of(customer(1L, "佐藤", null)));
        when(userRepository.findById(2L)).thenReturn(Optional.of(customer(2L, "鈴木", null)));

        List<PlannerPlanRow> rows = service.findPlans(PLANNER_ID);

        assertThat(rows).extracting(PlannerPlanRow::planId).containsExactly(10L, 11L);
        assertThat(rows).extracting(PlannerPlanRow::statusLabel)
                .containsExactly("詳細プランの作成待ち", "詳細プランの作成待ち");
    }

    @Test
    void 作成待ちのプランが_1件もないときは_更新日時の新しい順のまま() {
        Plan reviewing = plan(10L, 1L, PlanStatus.CUSTOMER_REVIEWING, LocalDateTime.of(2026, 11, 25, 8, 0));
        Plan agreed = plan(11L, 2L, PlanStatus.AGREED, LocalDateTime.of(2026, 11, 20, 8, 0));
        Plan draftReview = plan(12L, 3L, PlanStatus.CUSTOMER_DRAFT_REVIEW, LocalDateTime.of(2026, 11, 1, 8, 0));
        when(planRepository.findByPlannerIdOrderByUpdatedAtDesc(PLANNER_ID))
                .thenReturn(List.of(reviewing, agreed, draftReview));
        when(userRepository.findById(1L)).thenReturn(Optional.of(customer(1L, "佐藤", null)));
        when(userRepository.findById(2L)).thenReturn(Optional.of(customer(2L, "鈴木", null)));
        when(userRepository.findById(3L)).thenReturn(Optional.of(customer(3L, "高橋", null)));

        List<PlannerPlanRow> rows = service.findPlans(PLANNER_ID);

        assertThat(rows).extracting(PlannerPlanRow::planId).containsExactly(10L, 11L, 12L);
    }

    @Test
    void 状態の言葉は_プランナー向けの言葉になる() {
        assertThat(PlanStatus.CREATING.getPlannerLabel()).isEqualTo("お客様がAI提案を作成中");
        assertThat(PlanStatus.CUSTOMER_DRAFT_REVIEW.getPlannerLabel()).isEqualTo("お客様がAI提案を確認中");
        assertThat(PlanStatus.PLANNER_ASSIGNING.getPlannerLabel()).isEqualTo("担当の割り当て待ち");
        assertThat(PlanStatus.PLANNER_PREPARING.getPlannerLabel()).isEqualTo("詳細プランの作成待ち");
        assertThat(PlanStatus.CUSTOMER_REVIEWING.getPlannerLabel()).isEqualTo("お客様が確認中");
        assertThat(PlanStatus.AGREED.getPlannerLabel()).isEqualTo("合意済み");
    }

    @Test
    void 顧客向けの_getLabelの言葉は変わらない() {
        assertThat(PlanStatus.PLANNER_PREPARING.getLabel()).isEqualTo("担当プランナーが準備中");
        assertThat(PlanStatus.CUSTOMER_REVIEWING.getLabel()).isEqualTo("プランナーの提案を確認中");
    }

    @Test
    void 担当プランの順は_リポジトリが返した更新日時の新しい順のまま() {
        Plan newer = plan(10L, 1L, PlanStatus.CUSTOMER_REVIEWING, LocalDateTime.of(2026, 11, 22, 8, 0));
        Plan older = plan(11L, 2L, PlanStatus.AGREED, LocalDateTime.of(2026, 11, 1, 8, 0));
        when(planRepository.findByPlannerIdOrderByUpdatedAtDesc(PLANNER_ID)).thenReturn(List.of(newer, older));
        when(userRepository.findById(1L)).thenReturn(Optional.of(customer(1L, "佐藤", null)));
        when(userRepository.findById(2L)).thenReturn(Optional.of(customer(2L, "鈴木", null)));

        List<PlannerPlanRow> rows = service.findPlans(PLANNER_ID);

        assertThat(rows).extracting(PlannerPlanRow::customerName).containsExactly("佐藤", "鈴木");
        assertThat(rows).extracting(PlannerPlanRow::updatedAt)
                .containsExactly(LocalDateTime.of(2026, 11, 22, 8, 0), LocalDateTime.of(2026, 11, 1, 8, 0));
    }

    @Test
    void 担当プランが無いときは_空の一覧を返す() {
        when(planRepository.findByPlannerIdOrderByUpdatedAtDesc(PLANNER_ID)).thenReturn(List.of());

        assertThat(service.findPlans(PLANNER_ID)).isEmpty();
    }

    @Test
    void お客様が見つからないとき_削除済みのとき_例外にせず_名前を不明にして一覧に残す() {
        Plan missing = plan(10L, 1L, PlanStatus.PLANNER_PREPARING, LocalDateTime.of(2026, 11, 20, 9, 0));
        Plan deleted = plan(11L, 2L, PlanStatus.AGREED, LocalDateTime.of(2026, 11, 19, 9, 0));
        when(planRepository.findByPlannerIdOrderByUpdatedAtDesc(PLANNER_ID)).thenReturn(List.of(missing, deleted));
        when(userRepository.findById(1L)).thenReturn(Optional.empty());
        when(userRepository.findById(2L)).thenReturn(Optional.of(customer(2L, "削除された人", LocalDateTime.of(2026, 11, 1, 0, 0))));

        List<PlannerPlanRow> rows = service.findPlans(PLANNER_ID);

        assertThat(rows).extracting(PlannerPlanRow::customerName).containsExactly("（不明）", "（不明）");
        assertThat(rows).extracting(PlannerPlanRow::statusLabel).containsExactly("詳細プランの作成待ち", "合意済み");
    }

    @Test
    void 担当プランナーの_更新日時の新しい順で取り出すメソッドがある() throws Exception {
        Method method = PlanRepository.class.getMethod("findByPlannerIdOrderByUpdatedAtDesc", Long.class);

        assertThat(method.getReturnType()).isEqualTo(List.class);
    }

    @Test
    void 担当プランの行には_チャットへのリンクに使うプランIDが入る() {
        Plan plan = plan(10L, 1L, PlanStatus.PLANNER_PREPARING, LocalDateTime.of(2026, 11, 20, 9, 0));
        when(planRepository.findByPlannerIdOrderByUpdatedAtDesc(PLANNER_ID)).thenReturn(List.of(plan));
        when(userRepository.findById(1L)).thenReturn(Optional.of(customer(1L, "山田 花子", null)));

        List<PlannerPlanRow> rows = service.findPlans(PLANNER_ID);

        assertThat(rows).extracting(PlannerPlanRow::planId).containsExactly(10L);
    }

    @Test
    void 新着の目印_記録が無く_お客様のメッセージが1件でもあれば_出る() {
        Plan plan = plan(10L, 1L, PlanStatus.CUSTOMER_REVIEWING, LocalDateTime.of(2026, 11, 25, 8, 0));
        when(planRepository.findByPlannerIdOrderByUpdatedAtDesc(PLANNER_ID)).thenReturn(List.of(plan));
        when(userRepository.findById(1L)).thenReturn(Optional.of(customer(1L, "佐藤", null)));
        when(plannerChatReadRepository.findById(10L)).thenReturn(Optional.empty());
        when(messageRepository.existsByPlanIdAndSenderId(10L, 1L)).thenReturn(true);

        List<PlannerPlanRow> rows = service.findPlans(PLANNER_ID);

        assertThat(rows).extracting(PlannerPlanRow::hasNewMessage).containsExactly(true);
    }

    @Test
    void 新着の目印_記録より新しいお客様のメッセージがあれば_出る() {
        LocalDateTime lastRead = LocalDateTime.of(2026, 11, 20, 10, 0);
        Plan plan = plan(10L, 1L, PlanStatus.CUSTOMER_REVIEWING, LocalDateTime.of(2026, 11, 25, 8, 0));
        when(planRepository.findByPlannerIdOrderByUpdatedAtDesc(PLANNER_ID)).thenReturn(List.of(plan));
        when(userRepository.findById(1L)).thenReturn(Optional.of(customer(1L, "佐藤", null)));
        when(plannerChatReadRepository.findById(10L)).thenReturn(Optional.of(new PlannerChatRead(10L, PLANNER_ID, lastRead)));
        when(messageRepository.existsByPlanIdAndSenderIdAndSentAtAfter(10L, 1L, lastRead)).thenReturn(true);

        List<PlannerPlanRow> rows = service.findPlans(PLANNER_ID);

        assertThat(rows).extracting(PlannerPlanRow::hasNewMessage).containsExactly(true);
    }

    @Test
    void 新着の目印_記録より古いお客様のメッセージだけなら_出ない() {
        LocalDateTime lastRead = LocalDateTime.of(2026, 11, 20, 10, 0);
        Plan plan = plan(10L, 1L, PlanStatus.CUSTOMER_REVIEWING, LocalDateTime.of(2026, 11, 25, 8, 0));
        when(planRepository.findByPlannerIdOrderByUpdatedAtDesc(PLANNER_ID)).thenReturn(List.of(plan));
        when(userRepository.findById(1L)).thenReturn(Optional.of(customer(1L, "佐藤", null)));
        when(plannerChatReadRepository.findById(10L)).thenReturn(Optional.of(new PlannerChatRead(10L, PLANNER_ID, lastRead)));
        when(messageRepository.existsByPlanIdAndSenderIdAndSentAtAfter(10L, 1L, lastRead)).thenReturn(false);

        List<PlannerPlanRow> rows = service.findPlans(PLANNER_ID);

        assertThat(rows).extracting(PlannerPlanRow::hasNewMessage).containsExactly(false);
    }

    @Test
    void 新着の目印_プランナーのメッセージだけなら_出ない() {
        Plan plan = plan(10L, 1L, PlanStatus.CUSTOMER_REVIEWING, LocalDateTime.of(2026, 11, 25, 8, 0));
        when(planRepository.findByPlannerIdOrderByUpdatedAtDesc(PLANNER_ID)).thenReturn(List.of(plan));
        when(userRepository.findById(1L)).thenReturn(Optional.of(customer(1L, "佐藤", null)));
        when(plannerChatReadRepository.findById(10L)).thenReturn(Optional.empty());
        // プランナー（PLANNER_ID）のメッセージは数えない。お客様（1L）のメッセージだけを見る
        when(messageRepository.existsByPlanIdAndSenderId(10L, PLANNER_ID)).thenReturn(true);
        when(messageRepository.existsByPlanIdAndSenderId(10L, 1L)).thenReturn(false);

        List<PlannerPlanRow> rows = service.findPlans(PLANNER_ID);

        assertThat(rows).extracting(PlannerPlanRow::hasNewMessage).containsExactly(false);
    }

    @Test
    void 新着の目印_記録の担当が今の担当と違えば_記録なしと同じに扱う() {
        Plan plan = plan(10L, 1L, PlanStatus.CUSTOMER_REVIEWING, LocalDateTime.of(2026, 11, 25, 8, 0));
        when(planRepository.findByPlannerIdOrderByUpdatedAtDesc(PLANNER_ID)).thenReturn(List.of(plan));
        when(userRepository.findById(1L)).thenReturn(Optional.of(customer(1L, "佐藤", null)));
        // 前の担当（99L）が開いた記録。今の担当は開いていないので、記録なしとして全体のメッセージを見る
        when(plannerChatReadRepository.findById(10L))
                .thenReturn(Optional.of(new PlannerChatRead(10L, 99L, LocalDateTime.of(2026, 11, 26, 10, 0))));
        when(messageRepository.existsByPlanIdAndSenderId(10L, 1L)).thenReturn(true);

        List<PlannerPlanRow> rows = service.findPlans(PLANNER_ID);

        assertThat(rows).extracting(PlannerPlanRow::hasNewMessage).containsExactly(true);
        verify(messageRepository, never()).existsByPlanIdAndSenderIdAndSentAtAfter(
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }

    private Plan plan(Long planId, Long userId, PlanStatus status, LocalDateTime updatedAt) {
        Plan plan = new Plan();
        ReflectionTestUtils.setField(plan, "planId", planId);
        ReflectionTestUtils.setField(plan, "plannerId", PLANNER_ID);
        plan.setUserId(userId);
        plan.setStatus(status);
        plan.setUpdatedAt(updatedAt);
        return plan;
    }

    private User customer(Long userId, String name, LocalDateTime deletedAt) {
        User user = new User();
        ReflectionTestUtils.setField(user, "userId", userId);
        user.setName(name);
        user.setDeletedAt(deletedAt);
        return user;
    }
}
