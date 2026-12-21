package com.creepycode.hearing.service;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * AI の返事から、本文と選択肢（答えの候補）を取り出した結果。
 * text は印より前の本文（選択肢が無いときは返事の元の文を strip したもの）。
 * multiple は、いくつでも選べるかどうか。options は候補の一覧（無いときは空）。
 */
public record ChoiceReply(String text, boolean multiple, List<String> options) {

    /** 1つ選ぶ質問の印。 */
    public static final String MARKER_ONE = "【選べる答え：1つ】";
    /** いくつでも選べる質問の印。 */
    public static final String MARKER_MANY = "【選べる答え：いくつでも】";
    /** 印の共通の始まり。種類が違う印も、この始まりで見つける。 */
    public static final String MARKER_PREFIX = "【選べる答え：";
    /** 候補の最小数。 */
    public static final int MIN_OPTIONS = 2;
    /** 候補の最大数。 */
    public static final int MAX_OPTIONS = 5;
    /** 候補1つの最大の字数。 */
    public static final int MAX_OPTION_LENGTH = 30;
    /** 候補の「自分で書く」。入力欄で書くので、候補からは取り除く。 */
    public static final String WRITE_OWN_OPTION = "自分で書く";

    /**
     * 選択肢の無い返事として扱う。text は元の文を strip したもの。
     */
    public ChoiceReply {
        text = text == null ? "" : text;
        options = options == null ? List.of() : List.copyOf(options);
    }

    /**
     * AI の返事の文字から、本文と選択肢を取り出す。例外は投げず、読めないときは選択肢なしにする。
     */
    public static ChoiceReply parse(String raw) {
        if (raw == null) {
            return plain("");
        }
        String source = raw.strip();
        // 最後の印だけを使う（本文の途中に同じ文があっても、後ろの印を正とする）
        int markerStart = source.lastIndexOf(MARKER_PREFIX);
        if (markerStart < 0) {
            return plain(source);
        }
        int markerEnd = source.indexOf('】', markerStart);
        if (markerEnd < 0) {
            return plain(source);
        }
        String marker = source.substring(markerStart, markerEnd + 1);
        boolean multiple;
        if (MARKER_ONE.equals(marker)) {
            multiple = false;
        } else if (MARKER_MANY.equals(marker)) {
            multiple = true;
        } else {
            // 知らない種類の印は、選択肢なしとして元の文のまま出す
            return plain(source);
        }
        String body = source.substring(0, markerStart).strip();
        if (body.isEmpty()) {
            return plain(source);
        }
        List<String> options = readOptions(source.substring(markerEnd + 1));
        if (options == null) {
            return plain(source);
        }
        return new ChoiceReply(body, multiple, options);
    }

    /**
     * 選択肢があるかどうかを返す。
     */
    public boolean hasChoices() {
        return !options.isEmpty();
    }

    private static ChoiceReply plain(String source) {
        return new ChoiceReply(source, false, List.of());
    }

    /**
     * 印のあとの文から候補を読む。読めないときは null を返す。
     */
    private static List<String> readOptions(String afterMarker) {
        String[] lines = afterMarker.split("\\R", -1);
        // 印と同じ行に文字があれば、印の行ではないので選択肢にしない
        if (!lines[0].isBlank()) {
            return null;
        }
        List<String> items = new ArrayList<>();
        for (int i = 1; i < lines.length; i++) {
            String line = lines[i].strip();
            if (line.isEmpty()) {
                continue;
            }
            String item = bulletContent(line);
            if (item == null || item.isEmpty() || item.codePointCount(0, item.length()) > MAX_OPTION_LENGTH) {
                return null;
            }
            items.add(item);
        }
        // 同じ候補は1つにまとめ、「自分で書く」は取り除く
        Set<String> unique = new LinkedHashSet<>(items);
        unique.remove(WRITE_OWN_OPTION);
        if (unique.size() < MIN_OPTIONS || unique.size() > MAX_OPTIONS) {
            return null;
        }
        return List.copyOf(unique);
    }

    /**
     * 箇条の行（・、- 、* のどれか）から中身を取り出す。箇条でなければ null を返す。
     */
    private static String bulletContent(String line) {
        if (line.startsWith("・")) {
            return line.substring("・".length()).strip();
        }
        if (line.startsWith("- ") || line.startsWith("* ")) {
            return line.substring(2).strip();
        }
        return null;
    }
}
