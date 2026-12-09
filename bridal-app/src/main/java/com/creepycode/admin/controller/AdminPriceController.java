package com.creepycode.admin.controller;

import java.util.Optional;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.creepycode.admin.dto.AdminPriceForm;
import com.creepycode.admin.dto.AdminPriceUsage;
import com.creepycode.admin.service.AdminPriceService;

import jakarta.validation.Valid;

/**
 * 料金ダッシュボード（P-24）の一覧・追加・変更の画面。
 * 管理者だけが開ける・送れる（/admin/** は SecurityConfig で管理者だけに限っている。基本設計書 8-1）。
 * ここでは権限を確かめず、入力の誤りを画面に返すこと、保存の呼び出し、画面の表示だけを行う。
 * 入力の誤りがあるときは保存せず、同じ画面にエラーを出す。
 */
@Controller
public class AdminPriceController {

    private static final String VIEW = "admin/prices";
    private static final String FORM_VIEW = "admin/price-form";
    private static final String USAGE_VIEW = "admin/price-usage";
    private static final String MSG_USAGE_NOT_FOUND =
            "その料金アイテムは見つからないか、削除されています。";
    private static final String URL_LIST = "/admin/prices";
    private static final String URL_NEW = "/admin/prices/new";
    private static final String TITLE_NEW = "料金アイテムの追加";
    private static final String TITLE_EDIT = "料金アイテムの変更";
    private static final String MSG_CREATED = "料金アイテムを追加しました。";
    private static final String MSG_UPDATED = "料金アイテムを変更しました。";
    private static final String MSG_DELETED = "料金アイテムを削除しました。";
    private static final String MSG_DELETE_NOT_FOUND =
            "その料金アイテムは見つからないか、すでに削除されています。何も変えていません。";
    private static final String MSG_BASE_PRICE_TYPE = "基本価格は0以上の整数で入力してください";
    private static final String MSG_NOT_FOUND =
            "その料金アイテムは見つからないか、削除されています。変更は保存していません。";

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

    /**
     * 料金アイテムを使っているプランの一覧を表示する（P-24 の「使っているプラン」）。
     * 無い・削除済みのときは 404 にせず、一覧に戻してその旨を出す。
     */
    @GetMapping("/admin/prices/{itemId}/plans")
    public String showUsage(@PathVariable Long itemId, Model model, RedirectAttributes redirectAttributes) {
        Optional<AdminPriceUsage> usage = adminPriceService.findUsage(itemId);
        if (usage.isEmpty()) {
            redirectAttributes.addFlashAttribute("flashMessage", MSG_USAGE_NOT_FOUND);
            return "redirect:" + URL_LIST;
        }
        model.addAttribute("usage", usage.get());
        return USAGE_VIEW;
    }

    /** 料金アイテムを追加する画面を表示する。 */
    @GetMapping(URL_NEW)
    public String showNewForm(Model model) {
        model.addAttribute("priceForm", new AdminPriceForm());
        putFormInfo(model, TITLE_NEW, URL_LIST);
        return FORM_VIEW;
    }

    /** 入力を確かめて料金アイテムを追加する。誤りがあるときは保存せず、同じ画面にエラーを出す。 */
    @PostMapping(URL_LIST)
    public String create(@Valid @ModelAttribute("priceForm") AdminPriceForm priceForm,
            BindingResult bindingResult, Model model, RedirectAttributes redirectAttributes) {
        if (bindingResult.hasErrors()) {
            putFormInfo(model, TITLE_NEW, URL_LIST);
            putBasePriceTypeError(model, bindingResult);
            return FORM_VIEW;
        }
        adminPriceService.create(priceForm);
        redirectAttributes.addFlashAttribute("flashMessage", MSG_CREATED);
        return "redirect:" + URL_LIST;
    }

    /** 料金アイテムの変更画面を表示する。無い・削除済みのときは一覧に戻して、その旨を出す。 */
    @GetMapping("/admin/prices/{itemId}/edit")
    public String showEditForm(@PathVariable Long itemId, Model model, RedirectAttributes redirectAttributes) {
        Optional<AdminPriceForm> form = adminPriceService.findActiveForEdit(itemId);
        if (form.isEmpty()) {
            redirectAttributes.addFlashAttribute("flashMessage", MSG_NOT_FOUND);
            return "redirect:" + URL_LIST;
        }
        model.addAttribute("priceForm", form.get());
        putFormInfo(model, TITLE_EDIT, updateUrl(itemId));
        return FORM_VIEW;
    }

    /**
     * 料金アイテムを変更する。誤りがあるときは保存せず、同じ画面にエラーを出す。
     * 削除済み・存在しないIDのときは保存せず、一覧に戻してその旨を出す。
     */
    @PostMapping("/admin/prices/{itemId}")
    public String update(@PathVariable Long itemId,
            @Valid @ModelAttribute("priceForm") AdminPriceForm priceForm,
            BindingResult bindingResult, Model model, RedirectAttributes redirectAttributes) {
        if (bindingResult.hasErrors()) {
            putFormInfo(model, TITLE_EDIT, updateUrl(itemId));
            putBasePriceTypeError(model, bindingResult);
            return FORM_VIEW;
        }
        Optional<AdminPriceForm> before = adminPriceService.findActiveForEdit(itemId);
        if (!adminPriceService.update(itemId, priceForm)) {
            redirectAttributes.addFlashAttribute("flashMessage", MSG_NOT_FOUND);
            return "redirect:" + URL_LIST;
        }
        redirectAttributes.addFlashAttribute("flashMessage", MSG_UPDATED);
        // 基本価格が実際に変わったときだけ、影響を受ける未合意プランの件数を出す（追加・価格以外の変更では出さない）
        if (before.isPresent() && basePriceChanged(before.get().getBasePrice(), priceForm.getBasePrice())) {
            long affected = adminPriceService.countAffectedPlans(itemId, priceForm.getBasePrice());
            redirectAttributes.addFlashAttribute("affectedPlanCount", affected);
        }
        return "redirect:" + URL_LIST;
    }

    /**
     * 料金アイテムを削除する（論理削除）。POST だけで受け付ける（GET では削除しない）。
     * 削除済み・存在しないIDのときは何も変えず、一覧に戻してその旨を出す。
     */
    @PostMapping("/admin/prices/{itemId}/delete")
    public String delete(@PathVariable Long itemId, RedirectAttributes redirectAttributes) {
        if (!adminPriceService.delete(itemId)) {
            redirectAttributes.addFlashAttribute("flashMessage", MSG_DELETE_NOT_FOUND);
            return "redirect:" + URL_LIST;
        }
        redirectAttributes.addFlashAttribute("flashMessage", MSG_DELETED);
        return "redirect:" + URL_LIST;
    }

    /** 追加・変更の画面で共通に使う、見出しと送り先を入れる。 */
    private void putFormInfo(Model model, String title, String action) {
        model.addAttribute("formTitle", title);
        model.addAttribute("formAction", action);
    }

    /**
     * 基本価格が数字でない・INTEGER を超えるときは型の変換エラーになり、既定の英語の文になる。
     * 画面で日本語の文を優先して出せるよう、その場合だけ日本語の文を入れる。
     */
    private void putBasePriceTypeError(Model model, BindingResult bindingResult) {
        FieldError error = bindingResult.getFieldError("basePrice");
        if (error != null && error.isBindingFailure()) {
            model.addAttribute("basePriceTypeError", MSG_BASE_PRICE_TYPE);
        }
    }

    private String updateUrl(Long itemId) {
        return URL_LIST + "/" + itemId;
    }

    /** 変更前と変更後の基本価格が違うかを返す（どちらかが空なら変わったとは見ない）。 */
    private boolean basePriceChanged(Integer before, Integer after) {
        return before != null && after != null && !before.equals(after);
    }
}
