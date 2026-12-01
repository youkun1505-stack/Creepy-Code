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
import com.creepycode.chat.service.ChatInputException;
import com.creepycode.chat.service.ChatPlanNotFoundException;
import com.creepycode.chat.service.ChatPlannerNotAssignedException;
import com.creepycode.chat.service.ChatService;

/**
 * 顧客のチャット画面（P-14）。/chat は顧客だけが使える（SecurityConfig で守っている）。
 * 送信は POST /chat/messages で行い、終わったら /chat に戻して読み直す（自動の読み直しは今回はしない）。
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
     */
    @GetMapping
    public String show(@AuthenticationPrincipal LoginUser loginUser, Model model) {
        try {
            model.addAttribute("screen", chatService.findScreenForCustomer(loginUser.getUserId()));
        } catch (ChatPlanNotFoundException e) {
            model.addAttribute("noPlanMessage", NO_PLAN_MESSAGE);
        }
        model.addAttribute("maxLength", ChatService.MAX_CONTENT_LENGTH);
        return VIEW;
    }

    /**
     * メッセージを送る。成功・失敗のどちらも /chat に戻す。
     * 失敗（空・長すぎ・担当未定・プランが無い）のときは、理由を errorMessage に入れ、入力した文を draft に残す。
     */
    @PostMapping("/messages")
    public String send(@AuthenticationPrincipal LoginUser loginUser,
            @RequestParam(name = "content", required = false) String content,
            RedirectAttributes redirectAttributes) {
        try {
            chatService.sendByCustomer(loginUser.getUserId(), content);
        } catch (ChatInputException | ChatPlannerNotAssignedException e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
            redirectAttributes.addFlashAttribute("draft", content);
        } catch (ChatPlanNotFoundException e) {
            redirectAttributes.addFlashAttribute("errorMessage", NO_PLAN_MESSAGE);
        }
        return "redirect:/chat";
    }
}
