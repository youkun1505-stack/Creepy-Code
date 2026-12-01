package com.creepycode.admin.controller;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import com.creepycode.admin.service.AdminPlannerService;

/**
 * 管理者のプランナー管理（P-23）。プランナーごとの担当件数と稼働状況を表示する。
 * /admin/** は管理者だけが見られる（SecurityConfig で守っている）ので、ここでは役割を確かめない。
 */
@Controller
public class AdminPlannerController {

    private static final String VIEW = "admin/planners";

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
}
