package com.creepycode.admin.controller;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.creepycode.admin.service.AdminPlanDetailService;

/**
 * 管理者用のプラン詳細（F-1）。1つのプランの状態・お客様・担当・日時・大枠・詳細プラン・答え・見積を読むだけ。
 * /admin/** は管理者だけが見られる（SecurityConfig で守っている）ので、ここでは役割を確かめない。
 * 対象のプランが無いときは 404 にせず、プランナー管理（/admin/planners）へ戻して知らせる。
 */
@Controller
public class AdminPlanDetailController {

    private static final String VIEW = "admin/plan-detail";
    private static final String URL_PLANNERS = "redirect:/admin/planners";

    static final String MESSAGE_NOT_FOUND = "そのプランは見つかりませんでした。";

    private final AdminPlanDetailService adminPlanDetailService;

    public AdminPlanDetailController(AdminPlanDetailService adminPlanDetailService) {
        this.adminPlanDetailService = adminPlanDetailService;
    }

    /** 1件のプランの中身を表示する。無ければプランナー管理へ戻して「見つかりませんでした」を出す。 */
    @GetMapping("/admin/plans/{planId}")
    public String show(@PathVariable("planId") Long planId, Model model, RedirectAttributes redirectAttributes) {
        return adminPlanDetailService.findDetail(planId)
                .map(detail -> {
                    model.addAttribute("detail", detail);
                    return VIEW;
                })
                .orElseGet(() -> {
                    redirectAttributes.addFlashAttribute("flashError", MESSAGE_NOT_FOUND);
                    return URL_PLANNERS;
                });
    }
}
