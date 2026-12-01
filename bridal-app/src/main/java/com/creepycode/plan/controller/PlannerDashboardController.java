package com.creepycode.plan.controller;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import com.creepycode.auth.service.LoginUser;
import com.creepycode.plan.service.PlannerDashboardService;

/**
 * プランナーダッシュボード（P-15）。担当しているプランの一覧とステータスを表示する。
 * /planner/** はプランナーだけが見られる（SecurityConfig で守っている）ので、ここでは役割を確かめない。
 */
@Controller
public class PlannerDashboardController {

    private static final String VIEW = "plan/planner-dashboard";

    private final PlannerDashboardService plannerDashboardService;

    public PlannerDashboardController(PlannerDashboardService plannerDashboardService) {
        this.plannerDashboardService = plannerDashboardService;
    }

    /** 担当プランの一覧を表示する。担当が無いときは一覧が空になり、画面で「まだありません」と出す。 */
    @GetMapping("/planner/dashboard")
    public String show(@AuthenticationPrincipal LoginUser loginUser, Model model) {
        model.addAttribute("plans", plannerDashboardService.findPlans(loginUser.getUserId()));
        return VIEW;
    }
}
