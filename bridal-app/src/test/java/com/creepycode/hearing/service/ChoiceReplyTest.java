package com.creepycode.hearing.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import java.util.List;

import org.junit.jupiter.api.Test;

class ChoiceReplyTest {

    private static final String ONE = "【選べる答え：1つ】";
    private static final String MANY = "【選べる答え：いくつでも】";

    @Test
    void 一つ選ぶ印を読むと本文と候補3つが取れる() {
        ChoiceReply reply = ChoiceReply.parse("結婚式の雰囲気はどれが近いですか？\n" + ONE + "\n・明るい\n・落ち着いた\n・おまかせ");

        assertThat(reply.text()).isEqualTo("結婚式の雰囲気はどれが近いですか？");
        assertThat(reply.multiple()).isFalse();
        assertThat(reply.options()).containsExactly("明るい", "落ち着いた", "おまかせ");
        assertThat(reply.hasChoices()).isTrue();
    }

    @Test
    void いくつでも選ぶ印ではmultipleがtrueになる() {
        ChoiceReply reply = ChoiceReply.parse("大切にしたいことは？\n" + MANY + "\n・料理\n・音楽\n・装花");

        assertThat(reply.text()).isEqualTo("大切にしたいことは？");
        assertThat(reply.multiple()).isTrue();
        assertThat(reply.options()).containsExactly("料理", "音楽", "装花");
    }

    @Test
    void 箇条は中黒ハイフンアスタリスクのどれも受け付け空白と空行は無視する() {
        String raw = "質問です。\n\n" + ONE + "\n\n  ・  はい  \n- いいえ\n*   どちらでもない  \n\n";

        ChoiceReply reply = ChoiceReply.parse(raw);

        assertThat(reply.options()).containsExactly("はい", "いいえ", "どちらでもない");
        assertThat(reply.text()).isEqualTo("質問です。");
    }

    @Test
    void 改行がCRLFでも候補を読める() {
        ChoiceReply reply = ChoiceReply.parse("質問です。\r\n" + ONE + "\r\n・A\r\n・B");

        assertThat(reply.options()).containsExactly("A", "B");
        assertThat(reply.text()).isEqualTo("質問です。");
    }

    @Test
    void 印が無いときは本文がstripした元の文で候補は空になる() {
        ChoiceReply reply = ChoiceReply.parse("  ふつうの質問です。\n\n");

        assertThat(reply.text()).isEqualTo("ふつうの質問です。");
        assertThat(reply.multiple()).isFalse();
        assertThat(reply.options()).isEmpty();
        assertThat(reply.hasChoices()).isFalse();
    }

    @Test
    void nullと空と空白だけの返事は本文が空で候補は無い() {
        assertThat(ChoiceReply.parse(null).text()).isEmpty();
        assertThat(ChoiceReply.parse(null).hasChoices()).isFalse();

        assertThat(ChoiceReply.parse("").text()).isEmpty();
        assertThat(ChoiceReply.parse("").hasChoices()).isFalse();

        assertThat(ChoiceReply.parse("   \n  ").text()).isEmpty();
        assertThat(ChoiceReply.parse("   \n  ").hasChoices()).isFalse();
    }

    @Test
    void 候補が1個だけなら選択肢なしで元の文のまま() {
        String raw = "質問です。\n" + ONE + "\n・A";

        ChoiceReply reply = ChoiceReply.parse(raw);

        assertThat(reply.hasChoices()).isFalse();
        assertThat(reply.options()).isEmpty();
        assertThat(reply.text()).isEqualTo(raw);
    }

    @Test
    void 候補が6個以上なら選択肢なしで元の文のまま() {
        String raw = "質問です。\n" + MANY + "\n・A\n・B\n・C\n・D\n・E\n・F";

        ChoiceReply reply = ChoiceReply.parse(raw);

        assertThat(reply.hasChoices()).isFalse();
        assertThat(reply.text()).isEqualTo(raw);
    }

    @Test
    void 候補が5個までは選択肢になる() {
        ChoiceReply reply = ChoiceReply.parse("質問です。\n" + ONE + "\n・A\n・B\n・C\n・D\n・E");

        assertThat(reply.options()).containsExactly("A", "B", "C", "D", "E");
    }

    @Test
    void 候補が30字までは選択肢になり31字以上は選択肢なしになる() {
        String thirty = "あ".repeat(30);
        String thirtyOne = "あ".repeat(31);

        ChoiceReply ok = ChoiceReply.parse("質問です。\n" + ONE + "\n・" + thirty + "\n・B");
        assertThat(ok.options()).containsExactly(thirty, "B");

        String raw = "質問です。\n" + ONE + "\n・" + thirtyOne + "\n・B";
        ChoiceReply ng = ChoiceReply.parse(raw);
        assertThat(ng.hasChoices()).isFalse();
        assertThat(ng.text()).isEqualTo(raw);
    }

    @Test
    void 本文が空なら選択肢なしで元の文のまま() {
        String raw = ONE + "\n・A\n・B";

        ChoiceReply reply = ChoiceReply.parse(raw);

        assertThat(reply.hasChoices()).isFalse();
        assertThat(reply.text()).isEqualTo(raw);
    }

    @Test
    void 印のあとに箇条以外の行があれば選択肢なしで元の文のまま() {
        String raw = "質問です。\n" + ONE + "\n・A\n・B\nほかの文";

        ChoiceReply reply = ChoiceReply.parse(raw);

        assertThat(reply.hasChoices()).isFalse();
        assertThat(reply.text()).isEqualTo(raw);
    }

    @Test
    void 印の行に文字が続くときは選択肢なしで元の文のまま() {
        String raw = "質問です。\n" + ONE + "ここに文\n・A\n・B";

        ChoiceReply reply = ChoiceReply.parse(raw);

        assertThat(reply.hasChoices()).isFalse();
        assertThat(reply.text()).isEqualTo(raw);
    }

    @Test
    void 知らない種類の印なら選択肢なしで元の文のまま() {
        String raw = "質問です。\n【選べる答え：3つ】\n・A\n・B\n・C";

        ChoiceReply reply = ChoiceReply.parse(raw);

        assertThat(reply.hasChoices()).isFalse();
        assertThat(reply.multiple()).isFalse();
        assertThat(reply.text()).isEqualTo(raw);
    }

    @Test
    void 印の後ろに閉じ括弧がなければ選択肢なしで元の文のまま() {
        String raw = "質問です。\n【選べる答え：1つ\n・A\n・B";

        ChoiceReply reply = ChoiceReply.parse(raw);

        assertThat(reply.hasChoices()).isFalse();
        assertThat(reply.text()).isEqualTo(raw);
    }

    @Test
    void 同じ候補は1つにまとめ2個未満になれば選択肢なしになる() {
        ChoiceReply merged = ChoiceReply.parse("質問です。\n" + MANY + "\n・A\n・B\n・A\n・B");
        assertThat(merged.options()).containsExactly("A", "B");

        String raw = "質問です。\n" + MANY + "\n・A\n・A\n・A";
        ChoiceReply single = ChoiceReply.parse(raw);
        assertThat(single.hasChoices()).isFalse();
        assertThat(single.text()).isEqualTo(raw);
    }

    @Test
    void 自分で書くは候補から取り除く() {
        ChoiceReply reply = ChoiceReply.parse("質問です。\n" + ONE + "\n・A\n・自分で書く\n・B");

        assertThat(reply.options()).containsExactly("A", "B");
    }

    @Test
    void 自分で書くを除くと1個になるなら選択肢なしになる() {
        String raw = "質問です。\n" + ONE + "\n・A\n・自分で書く";

        ChoiceReply reply = ChoiceReply.parse(raw);

        assertThat(reply.hasChoices()).isFalse();
        assertThat(reply.text()).isEqualTo(raw);
    }

    @Test
    void 本文の途中に印と同じ文があっても最後の印だけを使う() {
        String raw = "前の質問では " + ONE + " と書かれていました。\n次の質問です。\n" + MANY + "\n・A\n・B";

        ChoiceReply reply = ChoiceReply.parse(raw);

        assertThat(reply.multiple()).isTrue();
        assertThat(reply.options()).containsExactly("A", "B");
        assertThat(reply.text()).isEqualTo("前の質問では " + ONE + " と書かれていました。\n次の質問です。");
    }

    @Test
    void 変な入力でも例外を投げない() {
        List<String> inputs = List.of(
                "【選べる答え：", "】", ONE, MANY + "\n", "・", "- ", "【選べる答え：】\n・A\n・B",
                "a\u0000b", "\r\n\r\n", ONE + "\n・\n・A\n・B");

        assertThatCode(() -> {
            for (String input : inputs) {
                ChoiceReply.parse(input);
            }
        }).doesNotThrowAnyException();
    }

    @Test
    void 定数の値が決めたとおりになっている() {
        assertThat(ChoiceReply.MARKER_ONE).isEqualTo("【選べる答え：1つ】");
        assertThat(ChoiceReply.MARKER_MANY).isEqualTo("【選べる答え：いくつでも】");
        assertThat(ChoiceReply.MIN_OPTIONS).isEqualTo(2);
        assertThat(ChoiceReply.MAX_OPTIONS).isEqualTo(5);
        assertThat(ChoiceReply.MAX_OPTION_LENGTH).isEqualTo(30);
    }
}
