package com.creepycode.plan.controller;

import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;

import com.creepycode.auth.entity.UserRole;
import com.creepycode.auth.service.LoginUser;
import com.creepycode.plan.service.PlanGenerationResult;
import com.creepycode.plan.service.PlanGenerationService;

import jakarta.servlet.http.HttpSession;

/**
 * AIプラン生成中の画面（P-11）。画面を開くと、JavaScript（plan.js）が生成を頼み、終わったら次の画面へ進む。
 * 流れ（2026-12-08 に変更）：STEP4 → 生成 → AI に相談（P-10）→［相談した内容をプランに反映する］→ 作り直し → マイプラン（P-12）。
 * そのため、はじめて作ったときは AI 相談へ、作り直したとき（回答の変更・相談の反映）はマイプランへ進める。
 * /plan/** はプランナーも使う画面（料金シミュレーションなど）があるので、顧客かどうかはここで確かめる。
 */
@Controller
@RequestMapping("/plan/generating")
public class PlanGenerationController {

    private static final String VIEW = "plan/generating";
    private static final String URL_TOP = "/";
    private static final String URL_MY_PLAN = "/plan/myplan";
    private static final String URL_GENERATING = "/plan/generating";
    private static final String URL_DEEPDIVE = "/hearing/deepdive";
    // 相談の反映（作り直し）を頼むときに、生成の呼び出しに付ける印（mode=reflect）
    static final String MODE_REFLECT = "reflect";
    // 生成中の画面を開いたときに「はじめて作る」だったことを、セッションに覚えておくときの名前（できたら AI 相談へ進める）
    static final String FIRST_GENERATION = "planFirstGeneration";
    // ［相談した内容をプランに反映する］を押したことを、生成中の画面を開くまで覚えておくときの名前
    static final String REFLECT_REQUESTED = "planReflectRequested";
    // 生成の失敗が続いた回数を、セッションに覚えておくときの名前
    static final String FAILURE_COUNT = "planGenerationFailureCount";
    // 基本設計書 6-5：3回連続で失敗したら、プランナーへの手動作成の依頼を案内する
    static final int MAX_FAILURES = 3;

    private final PlanGenerationService generationService;

    public PlanGenerationController(PlanGenerationService generationService) {
        this.generationService = generationService;
    }

    /**
     * 生成中の画面を表示する。顧客でない人、STEP4 まで答えていない顧客はトップ（ハブ）へ戻す。
     * AI が作ったプランがまだ無いときは「はじめて作る」をセッションに覚える（できたら AI 相談へ進めるため）。
     * ［相談した内容をプランに反映する］から来たときは、生成の呼び出し先に mode=reflect を付ける（reflect）。
     * 反映の印は、ここで1回だけ使って消す（あとで別の道から開いたときに、勝手に作り直さないため）。
     */
    @GetMapping
    public String show(@AuthenticationPrincipal LoginUser loginUser, HttpSession session, Model model) {
        // 反映の印は、画面を出さずにトップへ戻すときも消す（残しておくと、あとで勝手に作り直すため）
        boolean reflect = session.getAttribute(REFLECT_REQUESTED) != null;
        session.removeAttribute(REFLECT_REQUESTED);
        if (loginUser.getRole() != UserRole.CUSTOMER || !generationService.isReady(loginUser.getUserId())) {
            return "redirect:" + URL_TOP;
        }
        if (generationService.hasDraftedPlan(loginUser.getUserId())) {
            session.removeAttribute(FIRST_GENERATION);
        } else {
            session.setAttribute(FIRST_GENERATION, Boolean.TRUE);
        }
        model.addAttribute("reflect", reflect);
        return VIEW;
    }

    /**
     * AI 相談（P-10）の［相談した内容をプランに反映する］。反映を頼んだことを覚えて、生成中の画面へ進める。
     * 顧客でない人はトップへ戻す。作り直すかどうか（送付後は作らない など）は、生成の呼び出しで決める。
     */
    @PostMapping("/reflect")
    public String requestReflect(@AuthenticationPrincipal LoginUser loginUser, HttpSession session) {
        if (loginUser.getRole() != UserRole.CUSTOMER) {
            return "redirect:" + URL_TOP;
        }
        session.setAttribute(REFLECT_REQUESTED, Boolean.TRUE);
        return "redirect:" + URL_GENERATING;
    }

    /**
     * プランを作って、結果を JSON で返す（画面の JavaScript が呼ぶ）。
     * mode=reflect のときは、今の回答のプランがもうできていても、AI 相談の会話を材料に作り直す。
     * - できた・もうできていた：{status: "done", next: 次の URL}（失敗の回数を消す）。
     *   次の URL は、画面を開いたときに「はじめて作る」だったら AI 相談、それ以外はマイプラン
     * - 別の呼び出しが作っている最中：{status: "running"}（少し待ってから、もう一度呼んでもらう。失敗には数えない）
     * - 失敗した：{status: "failed", giveUp: 3回続けて失敗したら true}
     * - 作れない（STEP4 まで答えていない）：{status: "redirect", next: トップの URL}
     * - プランナーに送った後：{status: "redirect", next: マイプランの URL}
     * 顧客でない人は 403。
     */
    @PostMapping
    @ResponseBody
    public ResponseEntity<Map<String, Object>> generate(@AuthenticationPrincipal LoginUser loginUser,
            @RequestParam(name = "mode", required = false) String mode, HttpSession session) {
        if (loginUser.getRole() != UserRole.CUSTOMER) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        PlanGenerationResult result = MODE_REFLECT.equals(mode)
                ? generationService.generateReflectingChat(loginUser.getUserId())
                : generationService.generate(loginUser.getUserId());
        return ResponseEntity.ok(switch (result) {
            case GENERATED, ALREADY_GENERATED -> {
                session.removeAttribute(FAILURE_COUNT);
                boolean first = session.getAttribute(FIRST_GENERATION) != null;
                session.removeAttribute(FIRST_GENERATION);
                yield Map.of("status", "done", "next", first ? URL_DEEPDIVE : URL_MY_PLAN);
            }
            case IN_PROGRESS -> Map.of("status", "running");
            case FAILED -> {
                Integer previous = (Integer) session.getAttribute(FAILURE_COUNT);
                int failures = previous == null ? 1 : previous + 1;
                session.setAttribute(FAILURE_COUNT, failures);
                yield Map.of("status", "failed", "giveUp", failures >= MAX_FAILURES);
            }
            case NOT_READY -> Map.of("status", "redirect", "next", URL_TOP);
            case SENT_TO_PLANNER -> Map.of("status", "redirect", "next", URL_MY_PLAN);
        });
    }
}
