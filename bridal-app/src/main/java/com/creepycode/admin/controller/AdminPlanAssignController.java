package com.creepycode.admin.controller;

import java.util.Optional;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.creepycode.admin.dto.PlanAssignDetail;
import com.creepycode.admin.service.AdminPlanAssignService;
import com.creepycode.admin.service.AdminPlanAssignService.AssignStatus;

/**
 * 管理者の担当割り当て（P-23・F-3）。「プランナーアサイン中」のプランに担当プランナーを割り当てる。
 * /admin/** は管理者だけが見られる（SecurityConfig で守っている）ので、ここでは役割を確かめない。
 */
@Controller
public class AdminPlanAssignController {

    private static final String VIEW_LIST = "admin/plans-assigning";
    private static final String VIEW_ASSIGN = "admin/plan-assign";
    private static final String URL_LIST = "redirect:/admin/plans/assigning";

    static final String MESSAGE_ASSIGNED = "プランナーを割り当てました。プランは「プランナー準備中」になりました。";
    static final String MESSAGE_PLAN_NOT_FOUND = "そのプランは見つかりませんでした。";
    static final String MESSAGE_NOT_ASSIGNING = "このプランは「プランナーアサイン中」ではないので、割り当てませんでした。";
    static final String MESSAGE_PLANNER_NOT_FOUND = "選んだ人は担当プランナーではないので、割り当てませんでした。プランナーを選び直してください。";

    private final AdminPlanAssignService adminPlanAssignService;

    public AdminPlanAssignController(AdminPlanAssignService adminPlanAssignService) {
        this.adminPlanAssignService = adminPlanAssignService;
    }

    /** 「プランナーアサイン中」のプランを、古い順に一覧で出す。 */
    @GetMapping("/admin/plans/assigning")
    public String list(Model model) {
        model.addAttribute("plans", adminPlanAssignService.findAssigningPlans());
        return VIEW_LIST;
    }

    /** 1件のプランの内容と、プランナーのプルダウンを出す。プランが無いときは一覧に戻して知らせる。 */
    @GetMapping("/admin/plans/{planId}/assign")
    public String show(@PathVariable("planId") Long planId, Model model, RedirectAttributes redirectAttributes) {
        Optional<PlanAssignDetail> detail = adminPlanAssignService.findDetail(planId);
        if (detail.isEmpty()) {
            redirectAttributes.addFlashAttribute("flashError", MESSAGE_PLAN_NOT_FOUND);
            return URL_LIST;
        }
        model.addAttribute("detail", detail.get());
        return VIEW_ASSIGN;
    }

    /**
     * 選んだプランナーを割り当てる。成功したら一覧に戻して完了の知らせを出す。
     * 割り当てられなかったとき（状態が違う・プランナーでない）は、割り当てずに同じ画面で理由を出す。
     */
    @PostMapping("/admin/plans/{planId}/assign")
    public String assign(@PathVariable("planId") Long planId,
            @RequestParam(name = "plannerId", required = false) Long plannerId,
            Model model, RedirectAttributes redirectAttributes) {
        AssignStatus status = adminPlanAssignService.assign(planId, plannerId);
        if (status == AssignStatus.ASSIGNED) {
            redirectAttributes.addFlashAttribute("flashMessage", MESSAGE_ASSIGNED);
            return URL_LIST;
        }
        if (status == AssignStatus.PLAN_NOT_FOUND) {
            redirectAttributes.addFlashAttribute("flashError", MESSAGE_PLAN_NOT_FOUND);
            return URL_LIST;
        }
        Optional<PlanAssignDetail> detail = adminPlanAssignService.findDetail(planId);
        if (detail.isEmpty()) {
            redirectAttributes.addFlashAttribute("flashError", MESSAGE_PLAN_NOT_FOUND);
            return URL_LIST;
        }
        model.addAttribute("detail", detail.get());
        model.addAttribute("assignError",
                status == AssignStatus.NOT_ASSIGNING ? MESSAGE_NOT_ASSIGNING : MESSAGE_PLANNER_NOT_FOUND);
        return VIEW_ASSIGN;
    }
}
