package com.creepycode.admin.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import com.creepycode.admin.dto.AdminMemberListItem;
import com.creepycode.admin.repository.MemberRepository;
import com.creepycode.auth.entity.User;
import com.creepycode.auth.entity.UserRole;

/**
 * 会員情報管理（P-19）の一覧と検索（AdminMemberService）のテスト。DB は使わず、Repository は偽物にする。
 * 顧客だけ・削除済みを除くことは Repository の問い合わせで行い、ここでは「顧客の一覧を取る」ことと、キーワードの絞り込みを確かめる。
 */
class AdminMemberServiceTest {

    private final MemberRepository memberRepository = mock(MemberRepository.class);
    private final AdminMemberService service = new AdminMemberService(memberRepository);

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

    private void stubCustomers(User... users) {
        when(memberRepository.findByRoleAndDeletedAtIsNullOrderByCreatedAtDesc(UserRole.CUSTOMER))
                .thenReturn(List.of(users));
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
}
