package com.creepycode.evaluation.service;

/**
 * 同じプランの評価が同時に保存され、UNIQUE(PLAN_ID, EVAL_SEQ) に違反して今回の評価が保存されなかったときの例外。
 * 落ちずに「保存されなかった」と画面に出せるようにする。
 */
public class EvaluationConflictException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public EvaluationConflictException() {
        super("同時に評価が送られたため、今回の評価は保存されませんでした。画面を開き直して、もう一度お試しください");
    }
}
