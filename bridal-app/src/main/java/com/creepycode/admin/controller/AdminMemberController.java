package com.creepycode.admin.controller;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.creepycode.admin.service.AdminMemberService;

/**
 * 会員情報管理（P-19）の一覧・検索と詳細の画面。
 * 管理者だけが開ける（/admin/** は SecurityConfig で管理者だけに限っている。基本設計書 8-1）。
 * ここでは権限を確かめず、一覧や詳細を作って画面に返すだけにする（AdminDashboardController と同じ考え方）。
 */
@Controller
public class AdminMemberController {

    private static final String VIEW = "admin/members";
    private static final String DETAIL_VIEW = "admin/member-detail";
    private static final String NOT_FOUND_MESSAGE = "その会員は見つかりませんでした。";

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

    /**
     * 会員の詳細を表示する。顧客でない・削除済み・存在しない id のときは、詳細を出さずに一覧へ戻して、その旨を出す（メンバーの決定により 404 ではなくこちら）。
     */
    @GetMapping("/admin/members/{id}")
    public String showDetail(@PathVariable("id") Long id, Model model, RedirectAttributes redirectAttributes) {
        return adminMemberService.findDetail(id)
                .map(member -> {
                    model.addAttribute("member", member);
                    return DETAIL_VIEW;
                })
                .orElseGet(() -> {
                    redirectAttributes.addFlashAttribute("flashMessage", NOT_FOUND_MESSAGE);
                    return "redirect:/admin/members";
                });
    }
}
