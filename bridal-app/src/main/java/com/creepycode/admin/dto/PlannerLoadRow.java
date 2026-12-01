package com.creepycode.admin.dto;

import java.util.Map;

import com.creepycode.plan.entity.PlanStatus;

/**
 * 管理者のプランナー管理（P-23）の1行。name はプランナーの名前、totalCount は担当プランの合計、
 * countByStatus は状態ごとの件数（画面に出す状態の列は PlannerOverview.statusColumns）。
 */
public record PlannerLoadRow(String name, int totalCount, Map<PlanStatus, Integer> countByStatus) {

    /** 指定した状態の件数を返す（その状態の担当が無ければ 0）。 */
    public int countOf(PlanStatus status) {
        return countByStatus.getOrDefault(status, 0);
    }
}
