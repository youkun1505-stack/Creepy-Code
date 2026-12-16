package com.creepycode.chat.service;

/**
 * プランに合意できないとき（お客様確認中ではない・担当が未定・ほかの操作で状態が変わった）の例外。
 * メッセージは画面にそのまま出す（チャットの画面に戻して出す）。Issue #124。
 */
public class PlanAgreementException extends RuntimeException {

    public PlanAgreementException(String message) {
        super(message);
    }
}
