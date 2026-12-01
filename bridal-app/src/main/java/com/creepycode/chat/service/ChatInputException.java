package com.creepycode.chat.service;

/**
 * チャットへの入力が誤っているとき（空・長すぎるなど）の例外。
 * メッセージは画面に理由として出せる文にする。
 */
public class ChatInputException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public ChatInputException(String message) {
        super(message);
    }
}
