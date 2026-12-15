package com.creepycode.admin.dto;

import java.util.Map;

import com.creepycode.plan.entity.PlanStatus;

/**
 * 管理者のプランナー管理（P-23）の1行。plannerId はプランナーの会員番号（詳細へのリンクに使う）、
 * name はプランナーの名前、activeCount は担当中の件数
 * （準備中＋お客様確認中。合意済みは含めない）、countByStatus は状態ごとの件数
 * （画面に出す状態の列は PlannerOverview.statusColumns）。
 */
public record PlannerLoadRow(Long plannerId, String name, int activeCount, Map<PlanStatus, Integer> countByStatus) {

    /** 指定した状態の件数を返す（その状態の担当が無ければ 0）。 */
    public int countOf(PlanStatus status) {
        return countByStatus.getOrDefault(status, 0);
    }
}
