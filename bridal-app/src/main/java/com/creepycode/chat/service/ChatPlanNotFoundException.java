package com.creepycode.chat.service;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * チャットのプランが見つからない（存在しない・担当外・顧客にプランが無い）ときの例外。
 * 担当外と存在しないプランを区別しない（あるかどうかを知らせないため）。404 で返す。
 */
@ResponseStatus(HttpStatus.NOT_FOUND)
public class ChatPlanNotFoundException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public ChatPlanNotFoundException() {
        super("チャットの対象が見つかりません");
    }
}
