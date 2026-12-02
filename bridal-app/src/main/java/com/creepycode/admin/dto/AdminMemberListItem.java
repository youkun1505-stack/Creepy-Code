package com.creepycode.admin.dto;

/**
 * 会員情報管理（P-19）の一覧の1行。
 * registeredOn は登録日を「2026/11/05」のような表示文字にしたもの（登録日が無いときは「-」）。
 * id は詳細へのリンク（/admin/members/{id}）に使う。
 */
public record AdminMemberListItem(
        Long id,
        String name,
        String email,
        String registeredOn) {
}
