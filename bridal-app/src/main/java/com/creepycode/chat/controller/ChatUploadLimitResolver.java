package com.creepycode.chat.controller;

import java.io.IOException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.servlet.HandlerExceptionResolver;
import org.springframework.web.servlet.ModelAndView;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * チャットの送信（顧客・プランナー）で、上限（10MB）を超えたファイルを受けたときの応答。
 * 上限の超過は Controller に届く前に起きるので、Controller の中では受け止められない。
 * そのため、この解決役で受け止め、同じチャット画面に戻して理由を出す（画面は ?error= の値で案内を出す）。
 * 対象は、チャットの送信の URL で上限を超えたときだけ。それ以外は null を返し、今までどおりの処理に任せる。
 * （DeepDiveUploadResolver は AI相談の JSON の応答のための別の仕組み。）
 */
@Component
public class ChatUploadLimitResolver implements HandlerExceptionResolver, Ordered {

    private static final Logger log = LoggerFactory.getLogger(ChatUploadLimitResolver.class);

    /** 戻し先の URL の ?error= に入れる値（画面で案内を出すしるし）。 */
    static final String TOO_LARGE_ERROR = "file-too-large";

    /** 画面に出す案内の文言。 */
    static final String TOO_LARGE_MESSAGE = "添付ファイルは10MB以下にしてください。";

    // 顧客の送信の URL（コンテキストパスを除いたもの）
    static final String CUSTOMER_SEND_PATH = "/chat/messages";
    // プランナーの送信の URL。プラン番号を1つ取り出す
    private static final Pattern PLANNER_SEND_PATH = Pattern.compile("^/planner/plans/(\\d+)/chat/messages$");

    @Override
    public ModelAndView resolveException(HttpServletRequest request, HttpServletResponse response,
            Object handler, Exception ex) {
        if (!(ex instanceof MaxUploadSizeExceededException)) {
            return null;
        }
        String backPath = backPathOf(pathOf(request));
        if (backPath == null) {
            return null;
        }
        try {
            // 同じチャット画面に戻す（送った文は戻らない。理由だけ出す）
            response.sendRedirect(request.getContextPath() + backPath + "?error=" + TOO_LARGE_ERROR);
        } catch (IOException e) {
            log.warn("上限を超えたファイルの案内のため、チャットへ戻せませんでした。");
        }
        // 空の ModelAndView を返すと、ここで応答が済んだ扱いになり、画面の表示へは進まない
        return new ModelAndView();
    }

    /** 送信の URL から、戻し先のチャット画面の場所を決める。チャットの送信の URL でないときは null。 */
    static String backPathOf(String path) {
        if (CUSTOMER_SEND_PATH.equals(path)) {
            return "/chat";
        }
        Matcher matcher = PLANNER_SEND_PATH.matcher(path);
        return matcher.matches() ? "/planner/plans/" + matcher.group(1) + "/chat" : null;
    }

    /** 要求の URL からコンテキストパスを除いたもの。 */
    private static String pathOf(HttpServletRequest request) {
        String uri = request.getRequestURI();
        String context = request.getContextPath();
        return uri.startsWith(context) ? uri.substring(context.length()) : uri;
    }

    @Override
    public int getOrder() {
        // 既定の解決役より先に動かす
        return Ordered.HIGHEST_PRECEDENCE;
    }
}
