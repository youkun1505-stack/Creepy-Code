package com.creepycode.plan.dto;

import java.util.List;

import com.creepycode.common.ai.ChatTurn;

/**
 * プランナー向け AI チャット（P-17）で、プランナーが送る発言。JSON で受け取る。
 * 会話は保存しないので、画面がそれまでの会話（古い順）を毎回一緒に送る。
 *
 * @param content 今回の発言（空・1000字超の確認は Service で行う）
 * @param history それまでの会話（古い順。画面から送られる。null は空として扱う）
 */
public record PlannerAiChatRequest(String content, List<ChatTurn> history) {
}
