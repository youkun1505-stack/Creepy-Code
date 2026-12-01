package com.creepycode.admin.service;

import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.creepycode.admin.dto.AdminMemberListItem;
import com.creepycode.admin.repository.MemberRepository;
import com.creepycode.auth.entity.User;
import com.creepycode.auth.entity.UserRole;

/**
 * 会員情報管理（P-19）の会員一覧と検索を作る。
 * 対象は顧客（CUSTOMER）で論理削除されていない会員だけ（プランナー・管理者・削除済みは出さない。メンバーの決定）。
 */
@Service
public class AdminMemberService {

    private static final String NO_DATE = "-";
    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("yyyy/MM/dd");

    private final MemberRepository memberRepository;

    public AdminMemberService(MemberRepository memberRepository) {
        this.memberRepository = memberRepository;
    }

    /**
     * 会員の一覧を返す。keyword が空（または空白だけ）なら全員。
     * 入れた文字が氏名かメールアドレスに含まれる会員を出す（大文字・小文字は区別しない。メンバーの決定）。
     */
    @Transactional(readOnly = true)
    public List<AdminMemberListItem> searchMembers(String keyword) {
        String word = keyword == null ? "" : keyword.trim().toLowerCase(Locale.ROOT);
        return memberRepository.findByRoleAndDeletedAtIsNullOrderByCreatedAtDesc(UserRole.CUSTOMER).stream()
                .filter(user -> word.isEmpty()
                        || containsIgnoreCase(user.getName(), word)
                        || containsIgnoreCase(user.getEmail(), word))
                .map(this::toListItem)
                .toList();
    }

    /** 文字（氏名・メール）に word（小文字にしてある）が含まれるかを返す。文字が無いときは含まないとする。 */
    private boolean containsIgnoreCase(String text, String word) {
        return text != null && text.toLowerCase(Locale.ROOT).contains(word);
    }

    private AdminMemberListItem toListItem(User user) {
        String registeredOn = user.getCreatedAt() == null
                ? NO_DATE
                : user.getCreatedAt().format(DATE_FORMAT);
        return new AdminMemberListItem(user.getUserId(), user.getName(), user.getEmail(), registeredOn);
    }
}
