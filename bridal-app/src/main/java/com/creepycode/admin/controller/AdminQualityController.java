package com.creepycode.admin.controller;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import com.creepycode.admin.service.AdminQualityService;

/**
 * 管理者のプランナー品質ダッシュボード（P-20）の画面。
 * プランナーごとの満足度の平均と修正差分数の合計を、表で一覧にする。
 * /admin/** は管理者だけが見られる（SecurityConfig で守っている）ので、ここでは役割を確かめない。
 * プランナーが1人もいないときは、画面で「まだいません」と出す。
 */
@Controller
public class AdminQualityController {

    private static final String VIEW = "admin/quality";

    private final AdminQualityService adminQualityService;

    public AdminQualityController(AdminQualityService adminQualityService) {
        this.adminQualityService = adminQualityService;
    }

    /** プランナー品質の一覧を表示する。1行が1人のプランナー（USER_ID の順）。 */
    @GetMapping("/admin/quality")
    public String show(Model model) {
        model.addAttribute("rows", adminQualityService.findRows());
        return VIEW;
    }
}
