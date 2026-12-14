package com.creepycode.admin.dto;

/**
 * 管理者のプランナー品質ダッシュボード（P-20）の1行。
 * plannerId はプランナーの会員番号、name はプランナーの名前、
 * evaluatedPlanCount は評価されたプランの数（プランごとの最新の評価で数える）。
 * satisfactionAverage は満足度の平均の表示文字（小数1桁＋「点」。評価が無ければ「まだありません」）。
 * aiDiffTotal は修正差分数の合計の表示文字（単位付き。例「12件」。値が1件も無ければ「まだありません」）。
 */
public record AdminQualityRow(
        Long plannerId,
        String name,
        int evaluatedPlanCount,
        String satisfactionAverage,
        String aiDiffTotal) {
}
