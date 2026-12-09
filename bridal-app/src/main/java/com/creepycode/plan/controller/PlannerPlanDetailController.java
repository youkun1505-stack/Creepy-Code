package com.creepycode.plan.controller;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.creepycode.auth.service.LoginUser;
import com.creepycode.plan.dto.PlanEditInput;
import com.creepycode.plan.service.PlanEditException;
import com.creepycode.plan.service.PlannerPlanDetailService;

/**
 * プランナー用のプラン詳細（P-16）。担当プランの大枠と価値観の要点を読み、準備中なら3項目を編集して保存する。
 * /planner/** はプランナーだけが見られる（SecurityConfig で守っている）ので、ここでは役割を確かめない。
 * 担当外・存在しないプランは PlannerPlanDetailService が PlanNotFoundException を投げ、404 で返る。
 * 保存に失敗したとき（準備中以外・入力の誤り）は、理由と入力した文字を付けて同じ画面に戻す。
 */
@Controller
public class PlannerPlanDetailController {

    private static final String VIEW = "plan/planner-plan-detail";

    private final PlannerPlanDetailService plannerPlanDetailService;

    public PlannerPlanDetailController(PlannerPlanDetailService plannerPlanDetailService) {
        this.plannerPlanDetailService = plannerPlanDetailService;
    }

    /**
     * 担当プランの詳細を表示する。編集欄は、保存に失敗して戻ったとき（flash の edit）はその入力を、
     * そうでなければ保存されている文字を出す。
     */
    @GetMapping("/planner/plans/{planId}")
    public String show(@AuthenticationPrincipal LoginUser loginUser, @PathVariable("planId") Long planId,
            Model model) {
        model.addAttribute("detail", plannerPlanDetailService.findDetail(loginUser.getUserId(), planId));
        if (!model.containsAttribute("edit")) {
            model.addAttribute("edit", plannerPlanDetailService.findEdit(loginUser.getUserId(), planId));
        }
        return VIEW;
    }

    /**
     * 3項目を保存して、同じ画面に戻す。成功なら「保存しました」、失敗なら理由を errorMessage に入れ、入力を edit に残す。
     * 担当外・存在しないプランは PlanNotFoundException（404）になり、何も保存しない。
     */
    @PostMapping("/planner/plans/{planId}")
    public String save(@AuthenticationPrincipal LoginUser loginUser, @PathVariable("planId") Long planId,
            @RequestParam(name = "aiDraft", required = false) String aiDraft,
            @RequestParam(name = "valueSummary", required = false) String valueSummary,
            @RequestParam(name = "plannerPlan", required = false) String plannerPlan,
            RedirectAttributes redirectAttributes) {
        PlanEditInput input = new PlanEditInput(aiDraft, valueSummary, plannerPlan);
        try {
            plannerPlanDetailService.save(loginUser.getUserId(), planId, input);
            redirectAttributes.addFlashAttribute("saved", true);
        } catch (PlanEditException e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
            redirectAttributes.addFlashAttribute("edit",
                    plannerPlanDetailService.findEdit(loginUser.getUserId(), planId).withInput(input));
        }
        return "redirect:/planner/plans/" + planId;
    }
}
