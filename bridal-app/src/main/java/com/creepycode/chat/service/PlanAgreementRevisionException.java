package com.creepycode.chat.service;

/**
 * 未反映の価格改定を、お客様がまだ確かめていないときの例外（同意のチェックが無い・確認画面を開いたあとで価格が変わった）。
 * 合意はせず、確認画面に戻して、メッセージを出す。Issue #124。
 */
public class PlanAgreementRevisionException extends RuntimeException {

    public PlanAgreementRevisionException(String message) {
        super(message);
    }
}
