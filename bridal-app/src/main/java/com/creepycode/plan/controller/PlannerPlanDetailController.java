package com.creepycode.plan.controller;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

import com.creepycode.auth.service.LoginUser;
import com.creepycode.plan.service.PlannerPlanDetailService;

/**
 * プランナー用のプラン詳細（P-16）。担当プランの大枠と価値観の要点を読むだけ。
 * /planner/** はプランナーだけが見られる（SecurityConfig で守っている）ので、ここでは役割を確かめない。
 * 担当外・存在しないプランは PlannerPlanDetailService が PlanNotFoundException を投げ、404 で返る。
 */
@Controller
public class PlannerPlanDetailController {

    private static final String VIEW = "plan/planner-plan-detail";

    private final PlannerPlanDetailService plannerPlanDetailService;

    public PlannerPlanDetailController(PlannerPlanDetailService plannerPlanDetailService) {
        this.plannerPlanDetailService = plannerPlanDetailService;
    }

    /** 担当プランの詳細を表示する。 */
    @GetMapping("/planner/plans/{planId}")
    public String show(@AuthenticationPrincipal LoginUser loginUser, @PathVariable("planId") Long planId,
            Model model) {
        model.addAttribute("detail", plannerPlanDetailService.findDetail(loginUser.getUserId(), planId));
        return VIEW;
    }
}
