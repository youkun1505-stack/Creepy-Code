package com.creepycode.plan.controller;

import java.util.Optional;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.creepycode.auth.entity.UserRole;
import com.creepycode.auth.service.LoginUser;
import com.creepycode.plan.dto.MyPlanView;
import com.creepycode.plan.entity.Plan;
import com.creepycode.plan.entity.PlanStatus;
import com.creepycode.plan.service.MyPlanService;
import com.creepycode.plan.service.MyPlanService.SendResult;

/**
 * マイプランの画面（P-12）。AI が作ったプランの大枠と価値観の要点を表示し、［プランナーに相談する］でお店に送る。
 * /plan/** はプランナーも使う画面があるので、顧客かどうかはここで確かめる。
 */
@Controller
@RequestMapping("/plan/myplan")
public class MyPlanController {

    private static final String VIEW = "plan/myplan";
    private static final String URL_TOP = "/";
    private static final String URL_MY_PLAN = "/plan/myplan";
    private static final String URL_GENERATING = "/plan/generating";

    // ［プランナーに相談する］の結果として、マイプランの上に1回だけ出す文
    static final String MESSAGE_SENT = "プランナーに送りました。担当が決まるまでお待ちください。";
    static final String MESSAGE_ALREADY_SENT = "このプランは、もうプランナーに送っています。";
    static final String MESSAGE_NOT_READY = "いまはプランを送れません。画面を読み込み直してください。";
    static final String MESSAGE_REGENERATING = "プランを作り直しています。終わってから送ってください。";
    static final String MESSAGE_UNREADABLE = "プランを読めなかったため、送れませんでした。お店にお問い合わせください。";

    private final MyPlanService myPlanService;

    public MyPlanController(MyPlanService myPlanService) {
        this.myPlanService = myPlanService;
    }

    /**
     * マイプランを表示する。
     * 顧客でない人、プランがまだ無い顧客はトップ（ハブ）へ戻す。
     * プランが作成中（CREATING）で AI の大枠がまだできていないときは、生成中の画面（P-11）へ進める。
     * それ以外で大枠が欠けているとき（手で直したデータなど）は、生成中へは送らない（生成は「もうできている」か
     * 「送付後」を返してここへ戻るので、行ったり来たりになるため）。画面で「表示できません」と出す。
     * ［プランナーに相談する］は、AI提案確認中でプランを読めて、作り直しの最中でないときだけ出す（canSend）。
     * 作り直しの最中は、その旨を出す（regenerating）。
     * 送ったあと担当が決まるまでは、その旨を出す（assigning）。
     * プランが合意済み（Plan.isAgreed()）のときだけ、満足度の評価（P-21）への入り口を出す（canEvaluate）。
     */
    @GetMapping
    public String show(@AuthenticationPrincipal LoginUser loginUser, Model model) {
        if (loginUser.getRole() != UserRole.CUSTOMER) {
            return "redirect:" + URL_TOP;
        }
        Optional<Plan> plan = myPlanService.findPlan(loginUser.getUserId());
        if (plan.isEmpty()) {
            return "redirect:" + URL_TOP;
        }
        if (plan.get().getStatus() == PlanStatus.CREATING && plan.get().getAiDraft() == null) {
            return "redirect:" + URL_GENERATING;
        }
        MyPlanView view = myPlanService.buildView(plan.get());
        boolean draftReview = plan.get().getStatus() == PlanStatus.CUSTOMER_DRAFT_REVIEW;
        boolean regenerating = draftReview && myPlanService.isRegenerating(loginUser.getUserId());
        model.addAttribute("plan", view);
        model.addAttribute("canSend", draftReview && view.readable() && !regenerating);
        model.addAttribute("regenerating", regenerating);
        model.addAttribute("assigning", plan.get().getStatus() == PlanStatus.PLANNER_ASSIGNING);
        model.addAttribute("canEvaluate", plan.get().isAgreed());
        return VIEW;
    }

    /**
     * ［プランナーに相談する］：プランをお店に送り、担当プランナーの割り当て待ち（プランナーアサイン中）にする。
     * 顧客でない人はトップへ、プランが無い顧客もトップへ戻す。
     * それ以外は、結果の文を1回だけ出す形でマイプランへ戻す（読み込み直しで二重に送らないように、画面は直接返さない）。
     */
    @PostMapping("/send")
    public String send(@AuthenticationPrincipal LoginUser loginUser, RedirectAttributes redirectAttributes) {
        if (loginUser.getRole() != UserRole.CUSTOMER) {
            return "redirect:" + URL_TOP;
        }
        SendResult result = myPlanService.sendToPlanner(loginUser.getUserId());
        switch (result) {
            case NO_PLAN -> {
                return "redirect:" + URL_TOP;
            }
            case SENT -> redirectAttributes.addFlashAttribute("flashMessage", MESSAGE_SENT);
            case ALREADY_SENT -> redirectAttributes.addFlashAttribute("flashMessage", MESSAGE_ALREADY_SENT);
            case NOT_READY -> redirectAttributes.addFlashAttribute("flashError", MESSAGE_NOT_READY);
            case REGENERATING -> redirectAttributes.addFlashAttribute("flashError", MESSAGE_REGENERATING);
            case UNREADABLE -> redirectAttributes.addFlashAttribute("flashError", MESSAGE_UNREADABLE);
        }
        return "redirect:" + URL_MY_PLAN;
    }
}
