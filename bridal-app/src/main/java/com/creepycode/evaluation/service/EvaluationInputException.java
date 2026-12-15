package com.creepycode.evaluation.service;

/**
 * 評価の入力が誤っているとき（点数が無い・範囲外・コメントが長すぎるなど）の例外。
 * メッセージは画面に理由として出せる文にする。
 */
public class EvaluationInputException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public EvaluationInputException(String message) {
        super(message);
    }
}
