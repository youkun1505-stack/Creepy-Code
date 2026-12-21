package com.creepycode.hearing.service;

import java.util.List;

/**
 * 深掘りモードのダミー（app.ai.mode が dummy のとき）で出す、固定の質問とまとめ。
 * 本物の AI を呼ばずに、5問を順に出し、5問目の答えのあとに固定のまとめを出す（発表で流れを見せるため）。
 */
final class DeepDiveScript {

    private static final List<String> QUESTIONS = List.of(
            "【ダミー】結婚式で、これだけは譲れないポイントは何ですか？",
            "【ダミー】当日の雰囲気は、どんな感じが近いですか？\n" + ChoiceReply.MARKER_ONE + "\n"
                    + "・にぎやかで楽しい雰囲気\n・落ち着いた大人の雰囲気\n・自然でのびのびした雰囲気",
            "【ダミー】ゲストにどんな気持ちで帰ってもらいたいですか？",
            "【ダミー】予算の中で、かけたいところはどこですか？\n" + ChoiceReply.MARKER_MANY + "\n"
                    + "・料理\n・装花や装飾\n・写真や映像\n・衣装",
            "【ダミー】ふたりらしさが出るために、大切にしたい思い出や場面はありますか？");

    private static final String SUMMARY = "【ダミー】ここまでのお話から、大切にしたいことを短くまとめました。これはダミーモードのまとめの文章です。";

    /** 0 から始まる番号（0 は1問目）の固定の質問を返す。 */
    static String question(int index) {
        return QUESTIONS.get(index);
    }

    /** 固定のまとめを返す。 */
    static String summary() {
        return SUMMARY;
    }

    private DeepDiveScript() {
    }
}
