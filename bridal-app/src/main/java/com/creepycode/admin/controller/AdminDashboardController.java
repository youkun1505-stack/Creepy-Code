package com.creepycode.admin.controller;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import com.creepycode.admin.service.AdminDashboardService;

/**
 * 管理者ダッシュボード（P-18）の画面。
 * 管理者だけが開ける（/admin/** は SecurityConfig で管理者だけに限っている。基本設計書 8-1）。
 * ここでは権限を確かめず、数字を入れて画面を返すだけにする（権限の確かめを二重に書くと、ずれたときに気づきにくいため）。
 */
@Controller
public class AdminDashboardController {

    private static final String VIEW = "admin/dashboard";

    private final AdminDashboardService adminDashboardService;

    public AdminDashboardController(AdminDashboardService adminDashboardService) {
        this.adminDashboardService = adminDashboardService;
    }

    /** 管理者ダッシュボードを表示する。4つの数字（summary）を画面に渡す。 */
    @GetMapping("/admin/dashboard")
    public String show(Model model) {
        model.addAttribute("summary", adminDashboardService.summarize());
        return VIEW;
    }
}
