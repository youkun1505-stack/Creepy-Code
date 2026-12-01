package com.creepycode.admin.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * 管理者ダッシュボード（P-18）の画面。
 * 管理者だけが開ける（/admin/** は SecurityConfig で管理者だけに限っている。基本設計書 8-1）。
 * ここでは権限を確かめず、画面を返すだけにする（権限の確かめを二重に書くと、ずれたときに気づきにくいため）。
 */
@Controller
public class AdminDashboardController {

    private static final String VIEW = "admin/dashboard";

    /** 管理者ダッシュボードを表示する。 */
    @GetMapping("/admin/dashboard")
    public String show() {
        return VIEW;
    }
}
