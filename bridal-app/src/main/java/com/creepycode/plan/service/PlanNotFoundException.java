package com.creepycode.plan.service;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * プランが見つからない（存在しない・担当外・担当未定）ときの例外。
 * 担当外と存在しないプランを区別しない（あるかどうかを知らせないため）。404 で返す。
 * 判定の決まりは chat の ChatService.findAssignedPlan と同じ。
 */
@ResponseStatus(HttpStatus.NOT_FOUND)
public class PlanNotFoundException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public PlanNotFoundException() {
        super("プランが見つかりません");
    }
}
