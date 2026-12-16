package com.creepycode.plan.controller;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.WebDataBinder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.InitBinder;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.creepycode.auth.service.LoginUser;
import com.creepycode.plan.dto.PlanEditForm;
import com.creepycode.plan.dto.PlanEditInput;
import com.creepycode.plan.dto.PlanEditView;
import com.creepycode.plan.service.PlanEditException;
import com.creepycode.plan.service.PlanEditFormConverter;
import com.creepycode.plan.service.PlannerPlanDetailService;

/**
 * プランナー用のプラン詳細（P-16）。担当プランの大枠と価値観の要点を見る画面（詳細）と、
 * 準備中のプランを編集する画面（編集）を分けて扱う。
 * /planner/** はプランナーだけが見られる（SecurityConfig で守っている）ので、ここでは役割を確かめない。
 * 担当外・存在しないプランは PlannerPlanDetailService が PlanNotFoundException を投げ、404 で返る。
 * 編集画面で準備中以外のプランを開く・保存するときは、何もせず見る画面に理由を出して戻す。
 * 保存に失敗したとき（入力の誤り）は、理由と入力した欄を付けて編集画面に戻す。
 * 保存した内容は「提出」（/submit）するまでお客様には出ない（Issue #203）。
 */
@Controller
public class PlannerPlanDetailController {

    private static final String VIEW = "plan/planner-plan-detail";
    private static final String EDIT_VIEW = "plan/planner-plan-edit";
    /** Service の準備中以外の文言と同じ。編集画面の入口でも、見る画面に出すために持つ。 */
    private static final String NOT_EDITABLE_MESSAGE = "担当プランナーが準備中のプランだけ編集できます";
    /** 編集フォームの行の受け取りの上限（既定は256）。保存されている要点の件数に合わせて余裕を持たせる。 */
    private static final int MAX_FORM_ROWS = 1000;

    private final PlannerPlanDetailService plannerPlanDetailService;
    private final PlanEditFormConverter planEditFormConverter;

    public PlannerPlanDetailController(PlannerPlanDetailService plannerPlanDetailService,
            PlanEditFormConverter planEditFormConverter) {
        this.plannerPlanDetailService = plannerPlanDetailService;
        this.planEditFormConverter = planEditFormConverter;
    }

    /**
     * 担当プランの詳細（見る画面）を表示する。編集ボタンは、準備中のプランだけ出す（editable）。
     */
    @GetMapping("/planner/plans/{planId}")
    public String show(@AuthenticationPrincipal LoginUser loginUser, @PathVariable("planId") Long planId,
            Model model) {
        model.addAttribute("detail", plannerPlanDetailService.findDetail(loginUser.getUserId(), planId));
        model.addAttribute("editable",
                plannerPlanDetailService.findEdit(loginUser.getUserId(), planId).editable());
        return VIEW;
    }

    /**
     * 編集画面を表示する。準備中以外のプランは、見る画面に理由を出して戻す。
     * 保存に失敗して戻ったとき（flash の form）はその入力を、そうでなければ保存されている中身を項目ごとの欄に入れて出す。
     */
    @GetMapping("/planner/plans/{planId}/edit")
    public String edit(@AuthenticationPrincipal LoginUser loginUser, @PathVariable("planId") Long planId,
            Model model, RedirectAttributes redirectAttributes) {
        PlanEditView current = plannerPlanDetailService.findEdit(loginUser.getUserId(), planId);
        if (!current.editable()) {
            redirectAttributes.addFlashAttribute("errorMessage", NOT_EDITABLE_MESSAGE);
            return redirectToDetail(planId);
        }
        model.addAttribute("detail", plannerPlanDetailService.findDetail(loginUser.getUserId(), planId));
        if (!model.containsAttribute("form")) {
            model.addAttribute("form", planEditFormConverter.toForm(current));
        }
        return EDIT_VIEW;
    }

    /**
     * 項目ごとの入力欄の値を、今までと同じ形の JSON にして保存する。成功なら見る画面に戻して「保存しました」、
     * 入力の誤りなら理由と入力した欄を付けて編集画面に戻す（何も保存しない）。
     * 準備中以外のプランは、何も保存せず見る画面に理由を出して戻す。
     * 担当外・存在しないプランは PlanNotFoundException（404）になり、何も保存しない。
     */
    @PostMapping("/planner/plans/{planId}/edit")
    public String save(@AuthenticationPrincipal LoginUser loginUser, @PathVariable("planId") Long planId,
            @ModelAttribute("form") PlanEditForm form, RedirectAttributes redirectAttributes) {
        if (!plannerPlanDetailService.findEdit(loginUser.getUserId(), planId).editable()) {
            redirectAttributes.addFlashAttribute("errorMessage", NOT_EDITABLE_MESSAGE);
            return redirectToDetail(planId);
        }
        try {
            PlanEditInput input = planEditFormConverter.toInput(form);
            plannerPlanDetailService.save(loginUser.getUserId(), planId, input);
            redirectAttributes.addFlashAttribute("saved", true);
            return redirectToDetail(planId);
        } catch (PlanEditException e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
            redirectAttributes.addFlashAttribute("form", planEditFormConverter.withItemNames(form));
            return "redirect:/planner/plans/" + planId + "/edit";
        }
    }

    /**
     * お客様に提出する。成功なら見る画面に戻して「提出しました」、準備中以外（二重に押したときを含む）なら理由を出して戻す。
     * 担当外・存在しないプランは PlanNotFoundException（404）になり、何も書き換えない。
     */
    @PostMapping("/planner/plans/{planId}/submit")
    public String submit(@AuthenticationPrincipal LoginUser loginUser, @PathVariable("planId") Long planId,
            RedirectAttributes redirectAttributes) {
        try {
            plannerPlanDetailService.submit(loginUser.getUserId(), planId);
            redirectAttributes.addFlashAttribute("submitted", true);
        } catch (PlanEditException e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        }
        return redirectToDetail(planId);
    }

    @InitBinder("form")
    void limitFormRows(WebDataBinder binder) {
        binder.setAutoGrowCollectionLimit(MAX_FORM_ROWS);
    }

    private static String redirectToDetail(Long planId) {
        return "redirect:/planner/plans/" + planId;
    }
}
