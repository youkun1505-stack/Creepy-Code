package com.creepycode.admin.dto;

/**
 * 会員詳細（P-19）のプラン一覧の1行。過去のプランを含む、その会員の全プランのうちの1件。
 * planId は F-1 の管理者用プラン詳細（/admin/plans/{planId}）へのリンクに使う。
 * plannerName は担当プランナーの名前（担当が未定なら「未定」、見つからなければ「（不明）」）。
 * updatedOn は「2026/11/20 08:00」のような表示文字（無いときは「-」）。
 */
public record AdminMemberPlanRow(
        Long planId,
        String statusLabel,
        String plannerName,
        String updatedOn) {
}
