package com.creepycode.evaluation.dto;

/**
 * プランのいちばん新しいプランナー評価の中身（前回の評価を画面に出すため）。
 * score は点数、comment はその評価に付いたコメント（コメントが無いときは null）。
 */
public record LatestPlannerEvaluation(Integer score, String comment) {
}
