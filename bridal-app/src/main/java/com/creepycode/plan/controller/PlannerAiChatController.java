package com.creepycode.plan.controller;

import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseBody;

import com.creepycode.auth.service.LoginUser;
import com.creepycode.common.exception.AiException;
import com.creepycode.hearing.service.AiChatService;
import com.creepycode.plan.dto.PlannerAiChatRequest;
import com.creepycode.plan.service.PlannerAiChatService;
import com.creepycode.plan.service.PlannerPlanDetailService;

/**
 * プランナー向けの AI チャットの画面（P-17）。担当プランについて、プランナーが AI と話す。
 * /planner/** はプランナーだけが見られる（SecurityConfig で守っている）。担当外・存在しないプランは
 * PlannerPlanDetailService が PlanNotFoundException を投げ、404 で返る（ここでは確かめない）。
 * 会話は保存しない。画面がそれまでの会話を毎回送り、ここは AI の返事だけを JSON で返す。
 */
@Controller
public class PlannerAiChatController {

    private static final Logger log = LoggerFactory.getLogger(PlannerAiChatController.class);

    private static final String VIEW = "plan/planner-ai-chat";
    // AI の失敗のときに利用者へ出す文（例外の中身は出さず、原因はログに残す）
    private static final String AI_FAILURE_MESSAGE = "AI の返事を作れませんでした。もう一度お試しください。";

    private final PlannerPlanDetailService plannerPlanDetailService;
    private final PlannerAiChatService plannerAiChatService;

    public PlannerAiChatController(PlannerPlanDetailService plannerPlanDetailService,
            PlannerAiChatService plannerAiChatService) {
        this.plannerPlanDetailService = plannerPlanDetailService;
        this.plannerAiChatService = plannerAiChatService;
    }

    /**
     * AI チャットの画面を表示する。どの顧客のプランか（氏名は表示だけ）と、今の状態を出す。
     * 会話は画面を開いたときは空（保存していないので、前の会話は出ない）。
     */
    @GetMapping("/planner/plans/{planId}/ai")
    public String show(@AuthenticationPrincipal LoginUser loginUser, @PathVariable("planId") Long planId,
            Model model) {
        model.addAttribute("detail", plannerPlanDetailService.findSummary(loginUser.getUserId(), planId));
        model.addAttribute("maxChatLength", AiChatService.MAX_LENGTH);
        return VIEW;
    }

    /**
     * 発言を受けて、AI の返事を JSON で返す。
     * 成功：200 と {ok: true, reply: 返事}。
     * 入力の誤り（空・1000字超・会話の形が違う）：400 と {ok: false, message: 理由}。AI は呼ばない。
     * AI の失敗：502 と {ok: false, message: 案内}。
     * 担当外・存在しないプランは PlanNotFoundException（404）。
     */
    @PostMapping("/planner/plans/{planId}/ai/messages")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> sendMessage(@AuthenticationPrincipal LoginUser loginUser,
            @PathVariable("planId") Long planId, @RequestBody PlannerAiChatRequest request) {
        try {
            String reply = plannerAiChatService.sendMessage(loginUser.getUserId(), planId,
                    request.content(), request.history());
            return ResponseEntity.ok(Map.of("ok", true, "reply", reply));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("ok", false, "message", e.getMessage()));
        } catch (AiException e) {
            log.warn("プランナー向け AI チャットの返事の作成に失敗しました：{}", e.getMessage());
            return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                    .body(Map.of("ok", false, "message", AI_FAILURE_MESSAGE));
        }
    }
}
