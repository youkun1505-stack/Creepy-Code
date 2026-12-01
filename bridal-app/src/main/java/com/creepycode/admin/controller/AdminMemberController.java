package com.creepycode.admin.controller;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import com.creepycode.admin.service.AdminMemberService;

/**
 * 会員情報管理（P-19）の一覧と検索の画面。
 * 管理者だけが開ける（/admin/** は SecurityConfig で管理者だけに限っている。基本設計書 8-1）。
 * ここでは権限を確かめず、一覧を作って画面に返すだけにする（AdminDashboardController と同じ考え方）。
 */
@Controller
public class AdminMemberController {

    private static final String VIEW = "admin/members";

    private final AdminMemberService adminMemberService;

    public AdminMemberController(AdminMemberService adminMemberService) {
        this.adminMemberService = adminMemberService;
    }

    /** 会員の一覧を表示する。keyword が無いときは全員を出す。入力欄には入れた文字を残す。 */
    @GetMapping("/admin/members")
    public String show(@RequestParam(name = "keyword", required = false) String keyword, Model model) {
        model.addAttribute("keyword", keyword == null ? "" : keyword);
        model.addAttribute("members", adminMemberService.searchMembers(keyword));
        return VIEW;
    }
}
