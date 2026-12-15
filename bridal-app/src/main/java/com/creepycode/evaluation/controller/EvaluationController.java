package com.creepycode.evaluation.controller;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.creepycode.auth.service.LoginUser;
import com.creepycode.evaluation.service.EvaluationConflictException;
import com.creepycode.evaluation.service.EvaluationInputException;
import com.creepycode.evaluation.service.EvaluationNotAvailableException;
import com.creepycode.evaluation.service.EvaluationService;

/**
 * 顧客の満足度評価の画面（P-21 プランナー評価・P-22 アプリ評価）。/evaluation は顧客だけが使える（SecurityConfig で守っている）。
 * 保存は POST で行い、成功・失敗のどちらも GET の画面に戻す（画面を読み直しても二重に保存されないようにするため）。
 * 評価の対象のプランは、サーバー側で決める（画面から別のプランの番号は受け取らない）。
 */
@Controller
@RequestMapping("/evaluation")
public class EvaluationController {

    private static final String VIEW_PLANNER = "evaluation/planner-evaluation";
    private static final String VIEW_APP = "evaluation/app-evaluation";
    private static final String URL_PLANNER = "/evaluation/planner";
    private static final String URL_APP = "/evaluation/app";

    private final EvaluationService evaluationService;

    public EvaluationController(EvaluationService evaluationService) {
        this.evaluationService = evaluationService;
    }

    /**
     * プランナー評価（P-21）の画面。評価できるときは点数とコメントの入力欄を出し、できないときは理由を出す。
     * 失敗して戻ってきたときは、errorMessage（理由）と draft（入力したコメント）が flash で入っている。
     */
    @GetMapping("/planner")
    public String showPlanner(@AuthenticationPrincipal LoginUser loginUser, Model model) {
        model.addAttribute("target", evaluationService.findEvaluationTarget(loginUser.getUserId()));
        model.addAttribute("maxLength", EvaluationService.MAX_COMMENT_LENGTH);
        return VIEW_PLANNER;
    }

    /**
     * プランナー評価（点数とコメント）を保存する。保存できたら P-22 へ進む。
     * 失敗（点数が無い・範囲外・コメントが長い・評価できない・同時の保存）のときは、理由と入力したコメントを残して P-21 に戻す。
     */
    @PostMapping("/planner")
    public String savePlanner(@AuthenticationPrincipal LoginUser loginUser,
            @RequestParam(name = "score", required = false) Integer score,
            @RequestParam(name = "comment", required = false) String comment,
            RedirectAttributes redirectAttributes) {
        try {
            evaluationService.savePlannerEvaluation(loginUser.getUserId(), score, comment);
        } catch (EvaluationInputException | EvaluationNotAvailableException | EvaluationConflictException e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
            redirectAttributes.addFlashAttribute("draft", comment);
            return "redirect:" + URL_PLANNER;
        }
        return "redirect:" + URL_APP;
    }

    /**
     * アプリ評価（P-22）の画面。評価できないときは理由を出す。
     * 保存できた直後は、flash の saved で「評価ありがとうございました」を出す（入力欄は出さない）。
     */
    @GetMapping("/app")
    public String showApp(@AuthenticationPrincipal LoginUser loginUser, Model model) {
        model.addAttribute("target", evaluationService.findEvaluationTarget(loginUser.getUserId()));
        return VIEW_APP;
    }

    /**
     * アプリ評価（点数）を保存する。成功したら感謝の文を出すため、saved を flash に入れて戻す。
     * 失敗（点数が無い・範囲外・評価できない・同時の保存）のときは、理由を errorMessage に入れて戻す。
     */
    @PostMapping("/app")
    public String saveApp(@AuthenticationPrincipal LoginUser loginUser,
            @RequestParam(name = "score", required = false) Integer score,
            RedirectAttributes redirectAttributes) {
        try {
            evaluationService.saveAppEvaluation(loginUser.getUserId(), score);
        } catch (EvaluationInputException | EvaluationNotAvailableException | EvaluationConflictException e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
            return "redirect:" + URL_APP;
        }
        redirectAttributes.addFlashAttribute("saved", true);
        return "redirect:" + URL_APP;
    }
}
