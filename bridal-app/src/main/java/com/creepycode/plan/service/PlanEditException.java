package com.creepycode.plan.service;

/**
 * プランの編集が決まりに合わないとき（準備中以外・入力が長すぎ・JSON の形が違う）の例外。
 * メッセージは画面に理由として出せる文にする。担当外・存在しないプランは PlanNotFoundException（404）。
 */
public class PlanEditException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public PlanEditException(String message) {
        super(message);
    }
}
