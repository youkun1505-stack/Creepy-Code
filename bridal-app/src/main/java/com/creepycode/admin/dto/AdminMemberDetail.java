package com.creepycode.admin.dto;

import java.util.List;

/**
 * 会員情報管理（P-19）の詳細の中身。パスワードのハッシュなど、画面に出さない情報は入れない。
 * registeredOn・updatedOn は「2026/11/05」のような表示文字（無いときは「-」）。
 * hasPlan は最新プランがあるかどうか。planStatusLabel はプランの状態の表示名、plannerName は担当プランナーの名前
 * （担当が決まっていないときは「未定」）。hasPlan が false のときは planStatusLabel と plannerName は空。
 * plans は、過去のプランを含むその会員の全プランの一覧（更新日時の新しい順。プランが無いときは空の一覧）。
 */
public record AdminMemberDetail(
        Long id,
        String name,
        String email,
        String registeredOn,
        String updatedOn,
        boolean hasPlan,
        String planStatusLabel,
        String plannerName,
        List<AdminMemberPlanRow> plans) {
}
