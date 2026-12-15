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
import com.creepycode.chat.service.ChatPlanNotFoundException;
import com.creepycode.chat.service.ChatPlannerNotAssignedException;
import com.creepycode.chat.service.ChatService;

/**
 * 顧客のチャット画面（P-14）。/chat は顧客だけが使える（SecurityConfig で守っている）。
 * 送信は POST /chat/messages で行い、終わったら /chat に戻して読み直す（自動の読み直しは今回はしない）。
 * 添付のダウンロードは GET /chat/files/{fileId}（自分のプランの添付だけ）。
 */
@Controller
@RequestMapping("/chat")
public class ChatController {

    private static final String VIEW = "chat/customer-chat";
    // プランが無いときの説明（画面に出す。例外の中身は出さない）
    private static final String NO_PLAN_MESSAGE = "チャットは、プランができるとご利用いただけます。";

    private final ChatService chatService;

    public ChatController(ChatService chatService) {
        this.chatService = chatService;
    }

    /**
     * 自分のプランのメッセージ一覧と入力欄を表示する。
     * 担当未定のときは画面（plannerAssigned）で入力欄を隠す。プランが無いときは noPlanMessage に説明を入れる。
     * error は、上限超えのファイルを送って戻ってきたときの印（ChatUploadLimitResolver が付ける）。
     */
    @GetMapping
    public String show(@AuthenticationPrincipal LoginUser loginUser,
            @RequestParam(name = "error", required = false) String error, Model model) {
        try {
            model.addAttribute("screen", chatService.findScreenForCustomer(loginUser.getUserId()));
        } catch (ChatPlanNotFoundException e) {
            model.addAttribute("noPlanMessage", NO_PLAN_MESSAGE);
        }
        if (ChatUploadLimitResolver.TOO_LARGE_ERROR.equals(error)) {
            model.addAttribute("errorMessage", ChatUploadLimitResolver.TOO_LARGE_MESSAGE);
        }
        model.addAttribute("maxLength", ChatService.MAX_CONTENT_LENGTH);
        return VIEW;
    }

    /**
     * メッセージ（本文と添付1件）を送る。成功・失敗のどちらも /chat に戻す。
     * 失敗（空・長すぎ・添付の誤り・担当未定・プランが無い）のときは、理由を errorMessage に入れ、入力した文を draft に残す。
     */
    @PostMapping("/messages")
    public String send(@AuthenticationPrincipal LoginUser loginUser,
            @RequestParam(name = "content", required = false) String content,
            @RequestParam(name = "file", required = false) MultipartFile file,
            RedirectAttributes redirectAttributes) {
        try {
            chatService.sendByCustomer(loginUser.getUserId(), content, ChatAttachments.toAttachment(file));
        } catch (ChatInputException | ChatPlannerNotAssignedException e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
            redirectAttributes.addFlashAttribute("draft", content);
        } catch (ChatPlanNotFoundException e) {
            redirectAttributes.addFlashAttribute("errorMessage", NO_PLAN_MESSAGE);
        }
        return "redirect:/chat";
    }

    /**
     * 自分のプランの要点を「現在のプランを送る」として送る（種類 PLAN のメッセージ）。成功・失敗のどちらも /chat に戻す。
     * 担当未定のときは、本文の送信と同じ説明を errorMessage に入れる。プランが無いときは NO_PLAN_MESSAGE を入れる。
     */
    @PostMapping("/plan")
    public String sendPlan(@AuthenticationPrincipal LoginUser loginUser, RedirectAttributes redirectAttributes) {
        try {
            chatService.sendPlanByCustomer(loginUser.getUserId());
        } catch (ChatPlannerNotAssignedException e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        } catch (ChatPlanNotFoundException e) {
            redirectAttributes.addFlashAttribute("errorMessage", NO_PLAN_MESSAGE);
        }
        return "redirect:/chat";
    }

    /**
     * 自分のプランの添付ファイルを返す（画像は画面に表示、PDF は保存）。
     * 別のプラン・存在しない添付は 404。
     */
    @GetMapping("/files/{fileId}")
    public ResponseEntity<Resource> download(@AuthenticationPrincipal LoginUser loginUser,
            @PathVariable("fileId") Long fileId) {
        return ChatAttachments.toResponse(chatService.findFileForCustomer(loginUser.getUserId(), fileId));
    }
}
