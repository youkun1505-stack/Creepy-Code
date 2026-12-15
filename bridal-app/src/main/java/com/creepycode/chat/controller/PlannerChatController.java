package com.creepycode.chat.controller;

import org.springframework.core.io.Resource;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.creepycode.auth.service.LoginUser;
import com.creepycode.chat.service.ChatInputException;
import com.creepycode.chat.service.ChatService;

/**
 * プランナーのチャット画面（P-17）。/planner/** は PLANNER だけが使える（SecurityConfig で守っている）。
 * 担当外・存在しないプランは ChatService が ChatPlanNotFoundException を投げ、404 で返る。
 * 送信は POST で行い、終わったら同じプランのチャットに戻して読み直す（自動の読み直しは今回はしない）。
 * 添付のダウンロードは GET（担当プランの添付だけ。それ以外は 404）。
 */
@Controller
@RequestMapping("/planner/plans/{planId}/chat")
public class PlannerChatController {

    private static final String VIEW = "chat/planner-chat";

    private final ChatService chatService;

    public PlannerChatController(ChatService chatService) {
        this.chatService = chatService;
    }

    /**
     * 担当プランのお客様の名前・メッセージ一覧・入力欄を表示する。
     * error は、上限超えのファイルを送って戻ってきたときの印（ChatUploadLimitResolver が付ける）。
     */
    @GetMapping
    public String show(@AuthenticationPrincipal LoginUser loginUser, @PathVariable("planId") Long planId,
            @RequestParam(name = "error", required = false) String error, Model model) {
        model.addAttribute("planId", planId);
        model.addAttribute("screen", chatService.findScreenForPlanner(loginUser.getUserId(), planId));
        if (ChatUploadLimitResolver.TOO_LARGE_ERROR.equals(error)) {
            model.addAttribute("errorMessage", ChatUploadLimitResolver.TOO_LARGE_MESSAGE);
        }
        model.addAttribute("maxLength", ChatService.MAX_CONTENT_LENGTH);
        return VIEW;
    }

    /**
     * メッセージ（本文と添付1件）を送る。成功・入力の誤りのどちらも、同じプランのチャットに戻す。
     * 入力の誤り（空・長すぎ・添付の誤り）のときは、理由を errorMessage に入れ、入力した文を draft に残す。
     * 担当外・存在しないプランは ChatPlanNotFoundException（404）になる。
     */
    @PostMapping("/messages")
    public String send(@AuthenticationPrincipal LoginUser loginUser, @PathVariable("planId") Long planId,
            @RequestParam(name = "content", required = false) String content,
            @RequestParam(name = "file", required = false) MultipartFile file,
            RedirectAttributes redirectAttributes) {
        try {
            chatService.sendByPlanner(loginUser.getUserId(), planId, content, ChatAttachments.toAttachment(file));
        } catch (ChatInputException e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
            redirectAttributes.addFlashAttribute("draft", content);
        }
        return "redirect:/planner/plans/" + planId + "/chat";
    }

    /**
     * 担当プランの要点を「現在のプランを送る」として送る（種類 PLAN のメッセージ）。同じプランのチャットに戻す。
     * 担当外・存在しないプランは ChatPlanNotFoundException（404）になる。
     */
    @PostMapping("/plan")
    public String sendPlan(@AuthenticationPrincipal LoginUser loginUser, @PathVariable("planId") Long planId) {
        chatService.sendPlanByPlanner(loginUser.getUserId(), planId);
        return "redirect:/planner/plans/" + planId + "/chat";
    }

    /**
     * 担当プランの添付ファイルを返す（画像は画面に表示、PDF は保存）。
     * 担当外・存在しないプラン・別のプランの添付は 404。
     */
    @GetMapping("/files/{fileId}")
    public ResponseEntity<Resource> download(@AuthenticationPrincipal LoginUser loginUser,
            @PathVariable("planId") Long planId, @PathVariable("fileId") Long fileId) {
        return ChatAttachments.toResponse(chatService.findFileForPlanner(loginUser.getUserId(), planId, fileId));
    }
}
