package com.creepycode.admin.repository;

import java.util.List;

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
}
