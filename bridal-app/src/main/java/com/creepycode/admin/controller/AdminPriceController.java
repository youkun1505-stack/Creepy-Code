package com.creepycode.admin.controller;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import com.creepycode.admin.service.AdminPriceService;

/**
 * 料金ダッシュボード（P-24）の一覧の画面。
 * 管理者だけが開ける（/admin/** は SecurityConfig で管理者だけに限っている。基本設計書 8-1）。
 * ここでは権限を確かめず、一覧を入れて画面を返すだけにする（AdminDashboardController と同じ考え方）。
 */
@Controller
public class AdminPriceController {

    private static final String VIEW = "admin/prices";

    private final AdminPriceService adminPriceService;

    public AdminPriceController(AdminPriceService adminPriceService) {
        this.adminPriceService = adminPriceService;
    }

    /** 削除されていない料金アイテムの一覧を表示する。 */
    @GetMapping("/admin/prices")
    public String list(Model model) {
        model.addAttribute("prices", adminPriceService.listActivePrices());
        return VIEW;
    }
}
