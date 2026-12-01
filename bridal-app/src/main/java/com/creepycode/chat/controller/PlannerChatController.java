package com.creepycode.chat.controller;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.creepycode.auth.service.LoginUser;
import com.creepycode.chat.service.ChatInputException;
import com.creepycode.chat.service.ChatService;

/**
 * プランナーのチャット画面（P-17）。/planner/** は PLANNER だけが使える（SecurityConfig で守っている）。
 * 担当外・存在しないプランは ChatService が ChatPlanNotFoundException を投げ、404 で返る。
 * 送信は POST で行い、終わったら同じプランのチャットに戻して読み直す（自動の読み直しは今回はしない）。
 */
@Controller
@RequestMapping("/planner/plans/{planId}/chat")
public class PlannerChatController {

    private static final String VIEW = "chat/planner-chat";

    private final ChatService chatService;

    public PlannerChatController(ChatService chatService) {
        this.chatService = chatService;
    }

    /** 担当プランのお客様の名前・メッセージ一覧・入力欄を表示する。 */
    @GetMapping
    public String show(@AuthenticationPrincipal LoginUser loginUser, @PathVariable("planId") Long planId,
            Model model) {
        model.addAttribute("planId", planId);
        model.addAttribute("screen", chatService.findScreenForPlanner(loginUser.getUserId(), planId));
        model.addAttribute("maxLength", ChatService.MAX_CONTENT_LENGTH);
        return VIEW;
    }

    /**
     * メッセージを送る。成功・入力の誤りのどちらも、同じプランのチャットに戻す。
     * 入力の誤り（空・長すぎ）のときは、理由を errorMessage に入れ、入力した文を draft に残す。
     * 担当外・存在しないプランは ChatPlanNotFoundException（404）になる。
     */
    @PostMapping("/messages")
    public String send(@AuthenticationPrincipal LoginUser loginUser, @PathVariable("planId") Long planId,
            @RequestParam(name = "content", required = false) String content,
            RedirectAttributes redirectAttributes) {
        try {
            chatService.sendByPlanner(loginUser.getUserId(), planId, content);
        } catch (ChatInputException e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
            redirectAttributes.addFlashAttribute("draft", content);
        }
        return "redirect:/planner/plans/" + planId + "/chat";
    }
}
