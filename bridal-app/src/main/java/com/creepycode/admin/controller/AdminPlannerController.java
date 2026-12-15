package com.creepycode.admin.controller;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.creepycode.admin.service.AdminPlannerService;

/**
 * 管理者のプランナー管理（P-23）。プランナーごとの担当件数と稼働状況を表示する（一覧）。
 * 一覧のプランナー名から、担当プランの一覧（詳細・F-2）を開ける。
 * /admin/** は管理者だけが見られる（SecurityConfig で守っている）ので、ここでは役割を確かめない。
 * 対象のプランナーが無いときは 404 にせず、一覧へ戻して知らせる。
 */
@Controller
public class AdminPlannerController {

    private static final String VIEW = "admin/planners";
    private static final String DETAIL_VIEW = "admin/planner-detail";
    private static final String URL_PLANNERS = "redirect:/admin/planners";

    static final String MESSAGE_NOT_FOUND = "そのプランナーは見つかりませんでした。";

    private final AdminPlannerService adminPlannerService;

    public AdminPlannerController(AdminPlannerService adminPlannerService) {
        this.adminPlannerService = adminPlannerService;
    }

    /** プランナー管理の一覧を表示する。プランナーが0人のときは画面で「まだいません」と出す。 */
    @GetMapping("/admin/planners")
    public String show(Model model) {
        model.addAttribute("overview", adminPlannerService.findOverview());
        return VIEW;
    }

    /** 1人のプランナーの担当プランの一覧を表示する。プランナーでない・削除済み・無ければ一覧へ戻して知らせる。 */
    @GetMapping("/admin/planners/{plannerId}")
    public String showDetail(@PathVariable("plannerId") Long plannerId, Model model,
            RedirectAttributes redirectAttributes) {
        return adminPlannerService.findDetail(plannerId)
                .map(detail -> {
                    model.addAttribute("detail", detail);
                    return DETAIL_VIEW;
                })
                .orElseGet(() -> {
                    redirectAttributes.addFlashAttribute("flashError", MESSAGE_NOT_FOUND);
                    return URL_PLANNERS;
                });
    }
}
