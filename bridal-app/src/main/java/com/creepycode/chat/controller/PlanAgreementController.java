package com.creepycode.chat.controller;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.creepycode.auth.service.LoginUser;
import com.creepycode.chat.service.ChatPlanNotFoundException;
import com.creepycode.chat.service.PlanAgreementException;
import com.creepycode.chat.service.PlanAgreementRevisionException;
import com.creepycode.chat.service.PlanAgreementService;
import com.creepycode.chat.service.PlanAlreadyAgreedException;

/**
 * 「このプランで合意する」（P-14 から開く確認画面と、合意の送信）。Issue #124。
 * /chat/** は顧客だけが使える（SecurityConfig で守っている）。プランの番号は受け取らず、本人の一番新しいプランを使う。
 *
 * 流れ：P-14 の［このプランで合意する］→ GET /chat/agree（確認画面。改定があれば差額を出す）
 *       → POST /chat/agree → 合意できたら満足度評価（P-21：/evaluation/planner）へ。
 */
@Controller
@RequestMapping("/chat/agree")
public class PlanAgreementController {

    private static final String VIEW = "chat/agreement";
    private static final String REDIRECT_CHAT = "redirect:/chat";
    private static final String REDIRECT_AGREE = "redirect:/chat/agree";
    private static final String REDIRECT_EVALUATION = "redirect:/evaluation/planner";
    // プランが無いときの説明（チャット画面と同じ文。例外の中身は出さない）
    private static final String NO_PLAN_MESSAGE = "チャットは、プランができるとご利用いただけます。";

    private final PlanAgreementService planAgreementService;

    public PlanAgreementController(PlanAgreementService planAgreementService) {
        this.planAgreementService = planAgreementService;
    }

    /**
     * 合意の確認画面を出す。合意済みなら満足度評価へ、プランが無いときはチャット画面へ戻す。
     * 合意できない状態のときは、画面に説明だけ出して［合意する］は出さない。
     */
    @GetMapping
    public String show(@AuthenticationPrincipal LoginUser loginUser, Model model,
            RedirectAttributes redirectAttributes) {
        try {
            model.addAttribute("screen", planAgreementService.findAgreementScreen(loginUser.getUserId()));
        } catch (PlanAlreadyAgreedException e) {
            return REDIRECT_EVALUATION;
        } catch (ChatPlanNotFoundException e) {
            redirectAttributes.addFlashAttribute("errorMessage", NO_PLAN_MESSAGE);
            return REDIRECT_CHAT;
        }
        return VIEW;
    }

    /**
     * 合意する。成功したら満足度評価（P-21）へ進む。
     * 改定に同意していない・確認画面を開いたあとで価格が変わったときは、理由を付けて確認画面に戻す。
     * 合意できない状態・プランが無いときは、理由を付けてチャット画面に戻す。合意済みなら満足度評価へ進める。
     */
    @PostMapping
    public String agree(@AuthenticationPrincipal LoginUser loginUser,
            @RequestParam(name = "revisionConfirmed", defaultValue = "false") boolean revisionConfirmed,
            @RequestParam(name = "revisionKey", required = false) String revisionKey,
            RedirectAttributes redirectAttributes) {
        try {
            planAgreementService.agree(loginUser.getUserId(), revisionConfirmed, revisionKey);
        } catch (PlanAlreadyAgreedException e) {
            return REDIRECT_EVALUATION;
        } catch (PlanAgreementRevisionException e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
            return REDIRECT_AGREE;
        } catch (PlanAgreementException e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
            return REDIRECT_CHAT;
        } catch (ChatPlanNotFoundException e) {
            redirectAttributes.addFlashAttribute("errorMessage", NO_PLAN_MESSAGE);
            return REDIRECT_CHAT;
        }
        return REDIRECT_EVALUATION;
    }
}
