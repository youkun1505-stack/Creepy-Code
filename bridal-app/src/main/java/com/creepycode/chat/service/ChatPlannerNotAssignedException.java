package com.creepycode.chat.service;

/**
 * 担当プランナーがまだ決まっていないプランに送ろうとしたときの例外。
 * 入力の誤り（ChatInputException）とは分けて、画面に「担当が決まると使えます」と出せるようにする。
 */
public class ChatPlannerNotAssignedException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public ChatPlannerNotAssignedException() {
        super("担当プランナーが決まるとチャットを使えます");
    }
}
