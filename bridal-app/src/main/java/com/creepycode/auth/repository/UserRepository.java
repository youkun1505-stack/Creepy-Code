package com.creepycode.auth.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.creepycode.auth.entity.User;
import com.creepycode.auth.entity.UserRole;

/**
 * 利用者（T-01 USERS）の DB アクセス。
 * メールアドレスは大文字・小文字を区別せずに探す（手で入れたデータに大文字が混ざっていても見つけるため）。
 */
public interface UserRepository extends JpaRepository<User, Long> {

    /** ログインに使う：削除されていない利用者を、メールアドレスで探す。 */
    Optional<User> findByEmailIgnoreCaseAndDeletedAtIsNull(String email);

    /** 会員登録に使う：そのメールアドレスの利用者がいるかを返す（削除済みも含む。EMAIL は削除済みでも重ねて登録できないため）。 */
    boolean existsByEmailIgnoreCase(String email);

    /** 管理者ダッシュボードの会員数に使う：その種別で、削除されていない利用者の件数を返す。 */
    long countByRoleAndDeletedAtIsNull(UserRole role);

    /** 管理者のプランナー管理に使う：削除されていない、その種別の利用者を、会員番号の小さい順に取り出す。 */
    List<User> findByRoleAndDeletedAtIsNullOrderByUserIdAsc(UserRole role);

    /** 管理者の担当割り当てに使う：その会員番号の、削除されていない、その種別の利用者を探す（違えば空）。 */
    Optional<User> findByUserIdAndRoleAndDeletedAtIsNull(Long userId, UserRole role);
}
