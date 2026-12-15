package com.creepycode.evaluation.service;

/**
 * 今は評価できないプラン（プランが無い・合意前・担当プランナーが無い）に評価を保存しようとしたときの例外。
 * メッセージは画面に理由として出せる文にする。
 */
public class EvaluationNotAvailableException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public EvaluationNotAvailableException(String message) {
        super(message);
    }
}
