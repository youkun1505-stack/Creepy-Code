package com.creepycode.admin.dto;

/**
 * 管理者ダッシュボード（P-18）の4つの数字。画面の行き先ごとに1つずつ横に出す。
 * customerCount は会員数（P-19）、unassignedPlanCount は担当未定のプラン数（P-23）、
 * priceMasterCount は料金マスタの件数（P-24）、satisfactionAverage は満足度の平均（P-20）の表示文字列。
 * satisfactionAverage は評価が無いときは「まだありません」、あるときは「4.3点」のように小数1桁の文字にする。
 */
public record AdminDashboardSummary(
        long customerCount,
        long unassignedPlanCount,
        long priceMasterCount,
        String satisfactionAverage) {
}
