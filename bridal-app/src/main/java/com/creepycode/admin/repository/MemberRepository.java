package com.creepycode.admin.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.creepycode.auth.entity.User;
import com.creepycode.auth.entity.UserRole;

/**
 * 会員情報管理（P-19）で使う利用者（T-01 USERS）の DB アクセス。
 * auth の UserRepository は変えず、管理者側の一覧・検索・更新に使う問い合わせをここに置く。
 */
public interface MemberRepository extends JpaRepository<User, Long> {

    /** その種別で、論理削除されていない利用者を新しい登録順に取り出す（P-19 の一覧に使う）。 */
    List<User> findByRoleAndDeletedAtIsNullOrderByCreatedAtDesc(UserRole role);

    /** その id・種別で、論理削除されていない利用者を探す（P-19 の詳細に使う。無ければ空）。 */
    Optional<User> findByUserIdAndRoleAndDeletedAtIsNull(Long userId, UserRole role);

    /**
     * そのメールアドレスが、ほかの利用者（userId 以外）に使われているかを返す（大文字・小文字は区別しない）。
     * 削除済みの利用者も含める。USERS.EMAIL は UNIQUE なので、削除済みでも同じアドレスは使えないため（F-3 の重複チェック）。
     */
    boolean existsByEmailIgnoreCaseAndUserIdNot(String email, Long userId);
}
