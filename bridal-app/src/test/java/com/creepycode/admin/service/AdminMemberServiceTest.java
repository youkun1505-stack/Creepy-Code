package com.creepycode.admin.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import com.creepycode.admin.dto.AdminMemberDetail;
import com.creepycode.admin.dto.AdminMemberListItem;
import com.creepycode.admin.repository.MemberRepository;
import com.creepycode.auth.entity.User;
import com.creepycode.auth.entity.UserRole;
import com.creepycode.plan.entity.Plan;
import com.creepycode.plan.entity.PlanStatus;
import com.creepycode.plan.repository.PlanRepository;

/**
 * 会員情報管理（P-19）の一覧・検索と詳細（AdminMemberService）のテスト。DB は使わず、Repository は偽物にする。
 * 顧客だけ・削除済みを除くことは Repository の問い合わせで行い、ここでは「顧客の一覧を取る」ことと、キーワードの絞り込みを確かめる。
 */
class AdminMemberServiceTest {

    private final MemberRepository memberRepository = mock(MemberRepository.class);
    private final PlanRepository planRepository = mock(PlanRepository.class);
    private final AdminMemberService service = new AdminMemberService(memberRepository, planRepository);

    @Test
    void 顧客で_削除されていない会員だけを_Repositoryから取り出す() {
        when(memberRepository.findByRoleAndDeletedAtIsNullOrderByCreatedAtDesc(UserRole.CUSTOMER))
                .thenReturn(List.of());

        service.searchMembers(null);

        verify(memberRepository).findByRoleAndDeletedAtIsNullOrderByCreatedAtDesc(UserRole.CUSTOMER);
    }

    @Test
    void キーワードが無いか空白だけのときは_全員を出す() {
        stubCustomers(
                member(1L, "山田 花子", "hanako@example.com", "2026-11-05T10:00"),
                member(2L, "佐藤 太郎", "taro@example.com", "2026-10-01T09:30"));

        assertThat(service.searchMembers(null)).hasSize(2);
        assertThat(service.searchMembers("")).hasSize(2);
        assertThat(service.searchMembers("   ")).hasSize(2);
    }

    @Test
    void 氏名に含まれる会員を出す() {
        stubCustomers(
                member(1L, "山田 花子", "hanako@example.com", "2026-11-05T10:00"),
                member(2L, "佐藤 太郎", "taro@example.com", "2026-10-01T09:30"));

        List<AdminMemberListItem> result = service.searchMembers("花子");

        assertThat(result).extracting(AdminMemberListItem::id).containsExactly(1L);
    }

    @Test
    void メールアドレスに含まれる会員を出す() {
        stubCustomers(
                member(1L, "山田 花子", "hanako@example.com", "2026-11-05T10:00"),
                member(2L, "佐藤 太郎", "taro@sample.jp", "2026-10-01T09:30"));

        List<AdminMemberListItem> result = service.searchMembers("sample");

        assertThat(result).extracting(AdminMemberListItem::id).containsExactly(2L);
    }

    @Test
    void 大文字と小文字を区別せずに探す() {
        stubCustomers(
                member(1L, "Yamada Hanako", "Hanako@Example.COM", "2026-11-05T10:00"),
                member(2L, "佐藤 太郎", "taro@sample.jp", "2026-10-01T09:30"));

        assertThat(service.searchMembers("hanako")).extracting(AdminMemberListItem::id).containsExactly(1L);
        assertThat(service.searchMembers("EXAMPLE.com")).extracting(AdminMemberListItem::id).containsExactly(1L);
    }

    @Test
    void どちらにも含まれないときは_空の一覧になる() {
        stubCustomers(member(1L, "山田 花子", "hanako@example.com", "2026-11-05T10:00"));

        assertThat(service.searchMembers("存在しない")).isEmpty();
    }

    @Test
    void 登録日は_年_月_日の表示文字で返す() {
        stubCustomers(member(1L, "山田 花子", "hanako@example.com", "2026-11-05T10:00"));

        AdminMemberListItem item = service.searchMembers(null).get(0);

        assertThat(item.registeredOn()).isEqualTo("2026/11/05");
        assertThat(item.name()).isEqualTo("山田 花子");
        assertThat(item.email()).isEqualTo("hanako@example.com");
    }

    @Test
    void 詳細は_プランがあれば_状態の表示名と担当プランナーの名前を出す() {
        User customer = member(1L, "山田 花子", "hanako@example.com", "2026-11-05T10:00");
        customer.setUpdatedAt(LocalDateTime.parse("2026-11-20T08:00"));
        stubDetailCustomer(1L, customer);
        when(planRepository.findFirstByUserIdOrderByCreatedAtDesc(1L))
                .thenReturn(Optional.of(plan(PlanStatus.PLANNER_PREPARING, 9L)));
        when(memberRepository.findById(9L)).thenReturn(Optional.of(member(9L, "山本 太郎", "taro@planner.jp", "2026-01-01T00:00")));

        AdminMemberDetail detail = service.findDetail(1L).orElseThrow();

        assertThat(detail.id()).isEqualTo(1L);
        assertThat(detail.name()).isEqualTo("山田 花子");
        assertThat(detail.email()).isEqualTo("hanako@example.com");
        assertThat(detail.registeredOn()).isEqualTo("2026/11/05");
        assertThat(detail.updatedOn()).isEqualTo("2026/11/20");
        assertThat(detail.hasPlan()).isTrue();
        assertThat(detail.planStatusLabel()).isEqualTo(PlanStatus.PLANNER_PREPARING.getLabel());
        assertThat(detail.plannerName()).isEqualTo("山本 太郎");
    }

    @Test
    void 詳細で_担当プランナーが未定なら_未定と出す() {
        stubDetailCustomer(1L, member(1L, "山田 花子", "hanako@example.com", "2026-11-05T10:00"));
        when(planRepository.findFirstByUserIdOrderByCreatedAtDesc(1L))
                .thenReturn(Optional.of(plan(PlanStatus.PLANNER_ASSIGNING, null)));

        AdminMemberDetail detail = service.findDetail(1L).orElseThrow();

        assertThat(detail.hasPlan()).isTrue();
        assertThat(detail.planStatusLabel()).isEqualTo(PlanStatus.PLANNER_ASSIGNING.getLabel());
        assertThat(detail.plannerName()).isEqualTo("未定");
    }

    @Test
    void 詳細で_プランが無いときは_hasPlanがfalseで_プランの項目は空になる() {
        stubDetailCustomer(1L, member(1L, "山田 花子", "hanako@example.com", "2026-11-05T10:00"));
        when(planRepository.findFirstByUserIdOrderByCreatedAtDesc(1L)).thenReturn(Optional.empty());

        AdminMemberDetail detail = service.findDetail(1L).orElseThrow();

        assertThat(detail.hasPlan()).isFalse();
        assertThat(detail.planStatusLabel()).isEmpty();
        assertThat(detail.plannerName()).isEmpty();
    }

    @Test
    void 詳細で_担当の利用者が見つからないときは_不明と出す() {
        stubDetailCustomer(1L, member(1L, "山田 花子", "hanako@example.com", "2026-11-05T10:00"));
        when(planRepository.findFirstByUserIdOrderByCreatedAtDesc(1L))
                .thenReturn(Optional.of(plan(PlanStatus.PLANNER_PREPARING, 9L)));
        when(memberRepository.findById(9L)).thenReturn(Optional.empty());

        AdminMemberDetail detail = service.findDetail(1L).orElseThrow();

        assertThat(detail.plannerName()).isEqualTo("（不明）");
    }

    @Test
    void 詳細で_該当する顧客がいないとき_空を返す() {
        // 存在しない id・顧客でない id・削除済みの id は、Repository が見つけないので空になる
        when(memberRepository.findByUserIdAndRoleAndDeletedAtIsNull(anyLong(), eq(UserRole.CUSTOMER)))
                .thenReturn(Optional.empty());

        assertThat(service.findDetail(99L)).isEmpty();
    }

    private void stubCustomers(User... users) {
        when(memberRepository.findByRoleAndDeletedAtIsNullOrderByCreatedAtDesc(UserRole.CUSTOMER))
                .thenReturn(List.of(users));
    }

    private void stubDetailCustomer(Long id, User user) {
        when(memberRepository.findByUserIdAndRoleAndDeletedAtIsNull(id, UserRole.CUSTOMER))
                .thenReturn(Optional.of(user));
    }

    /** 偽の会員を作る。userId は DB が付ける番号なので、テストでは ReflectionTestUtils で書き込む。 */
    private User member(Long id, String name, String email, String createdAt) {
        User user = new User();
        ReflectionTestUtils.setField(user, "userId", id);
        user.setName(name);
        user.setEmail(email);
        user.setRole(UserRole.CUSTOMER);
        user.setCreatedAt(LocalDateTime.parse(createdAt));
        return user;
    }

    /** 偽のプランを作る。plannerId は setter が無いので、テストでは ReflectionTestUtils で書き込む。 */
    private Plan plan(PlanStatus status, Long plannerId) {
        Plan plan = new Plan();
        plan.setStatus(status);
        ReflectionTestUtils.setField(plan, "plannerId", plannerId);
        return plan;
    }
}
