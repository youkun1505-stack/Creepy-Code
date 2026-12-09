package com.creepycode.admin.dto;

import java.util.List;
import java.util.Map;

import com.creepycode.plan.entity.PlanStatus;

/**
 * 管理者用のプランナー詳細（F-2 の /admin/planners/{plannerId}）に出す中身。
 * name はプランナーの名前。statusColumns は状態の列（PlannerOverview と同じ並び）。
 * countByStatus は状態ごとの件数（その状態の担当が無ければ 0 として扱う）。
 * plans は担当プランの一覧（更新日時の新しい順。担当が無ければ空）。
 */
public record AdminPlannerDetail(
        String name,
        List<PlanStatus> statusColumns,
        Map<PlanStatus, Integer> countByStatus,
        List<PlannerPlanRow> plans) {

    /** 指定した状態の件数を返す（その状態の担当が無ければ 0）。 */
    public int countOf(PlanStatus status) {
        return countByStatus.getOrDefault(status, 0);
    }

    /** null は空にそろえる（画面で一覧の有無だけを見ればよいようにする）。 */
    public AdminPlannerDetail {
        statusColumns = statusColumns == null ? List.of() : List.copyOf(statusColumns);
        countByStatus = countByStatus == null ? Map.of() : Map.copyOf(countByStatus);
        plans = plans == null ? List.of() : List.copyOf(plans);
    }
}
