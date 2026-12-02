package com.creepycode.admin.controller;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.creepycode.admin.dto.AdminMemberEditForm;
import com.creepycode.admin.service.AdminMemberService;
import com.creepycode.admin.service.AdminMemberService.UpdateResult;

import jakarta.validation.Valid;

/**
 * 会員情報管理（P-19）の一覧・検索・詳細・変更（氏名とメールアドレス）の画面。
 * 管理者だけが開ける（/admin/** は SecurityConfig で管理者だけに限っている。基本設計書 8-1）。
 * ここでは権限を確かめず、一覧や詳細を作って画面に返すだけにする（AdminDashboardController と同じ考え方）。
 */
@Controller
public class AdminMemberController {

    private static final String VIEW = "admin/members";
    private static final String DETAIL_VIEW = "admin/member-detail";
    private static final String EDIT_VIEW = "admin/member-edit";
    private static final String NOT_FOUND_MESSAGE = "その会員は見つかりませんでした。";
    private static final String SAVED_MESSAGE = "変更しました";
    private static final String EMAIL_TAKEN_MESSAGE = "このメールアドレスは、ほかの会員がすでに使っています";
    private static final String DELETED_MESSAGE = "削除しました";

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

    /** 変更画面を表示する。今の氏名とメールアドレスを入れる。対象が無いときは一覧へ戻す。 */
    @GetMapping("/admin/members/{id}/edit")
    public String showEdit(@PathVariable("id") Long id, Model model, RedirectAttributes redirectAttributes) {
        return adminMemberService.findEditForm(id)
                .map(form -> {
                    model.addAttribute("editForm", form);
                    model.addAttribute("memberId", id);
                    return EDIT_VIEW;
                })
                .orElseGet(() -> notFound(redirectAttributes));
    }

    /**
     * 氏名とメールアドレスを保存する。入力に誤りがあるとき、同じ会員が重複するとき（メールアドレス）は、保存せず入力画面へ戻す。
     * 保存できたら詳細へ戻し、「変更しました」を出す。対象が無いときは一覧へ戻す。
     */
    @PostMapping("/admin/members/{id}/edit")
    public String saveEdit(@PathVariable("id") Long id,
            @Valid @ModelAttribute("editForm") AdminMemberEditForm editForm, BindingResult bindingResult,
            Model model, RedirectAttributes redirectAttributes) {
        if (bindingResult.hasErrors()) {
            // 入力に誤りがあっても、対象が無ければ入力画面は出さない
            if (adminMemberService.findEditForm(id).isEmpty()) {
                return notFound(redirectAttributes);
            }
            return showEditAgain(id, model);
        }

        UpdateResult result = adminMemberService.updateMember(id, editForm);
        return switch (result) {
            case NOT_FOUND -> notFound(redirectAttributes);
            case EMAIL_TAKEN -> {
                bindingResult.rejectValue("email", "duplicate", EMAIL_TAKEN_MESSAGE);
                yield showEditAgain(id, model);
            }
            case SAVED -> {
                redirectAttributes.addFlashAttribute("flashMessage", SAVED_MESSAGE);
                yield "redirect:/admin/members/" + id;
            }
        };
    }

    /**
     * 会員を論理削除する（POST。CSRF は Spring Security が確かめる）。削除できたら一覧へ戻し「削除しました」を出す。
     * 対象が無い（管理者自身・プランナー・削除済み・存在しない id を含む）ときは削除せず、一覧へ戻してその旨を出す。
     */
    @PostMapping("/admin/members/{id}/delete")
    public String delete(@PathVariable("id") Long id, RedirectAttributes redirectAttributes) {
        if (!adminMemberService.deleteMember(id)) {
            return notFound(redirectAttributes);
        }
        redirectAttributes.addFlashAttribute("flashMessage", DELETED_MESSAGE);
        return "redirect:/admin/members";
    }

    /** 入力し直してもらうために、変更画面をもう一度出す。入力した値は残る（BindingResult と一緒に model にある）。 */
    private String showEditAgain(Long id, Model model) {
        model.addAttribute("memberId", id);
        return EDIT_VIEW;
    }

    /** 対象が無いときは、一覧へ戻して知らせを出す（F-2 と同じ）。 */
    private String notFound(RedirectAttributes redirectAttributes) {
        redirectAttributes.addFlashAttribute("flashMessage", NOT_FOUND_MESSAGE);
        return "redirect:/admin/members";
    }
}
