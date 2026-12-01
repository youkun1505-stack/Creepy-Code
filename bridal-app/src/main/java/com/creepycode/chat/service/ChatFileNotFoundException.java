package com.creepycode.chat.service;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * 添付ファイルが見つからない（存在しない・別のプランの添付・担当外・保存先に無い）ときの例外。
 * 理由を区別しない（あるかどうかを知らせないため）。404 で返す。
 */
@ResponseStatus(HttpStatus.NOT_FOUND)
public class ChatFileNotFoundException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public ChatFileNotFoundException() {
        super("チャットの添付ファイルが見つかりません");
    }
}
