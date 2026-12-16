package com.creepycode.chat.service;

/**
 * プランがすでに合意済みのときの例外（二重に押した・別の画面で合意した）。
 * 合意はもう済んでいるので、画面では満足度評価（P-21）へ進める。Issue #124。
 */
public class PlanAlreadyAgreedException extends RuntimeException {

    public PlanAlreadyAgreedException() {
        super("このプランは、すでに合意済みです");
    }
}
