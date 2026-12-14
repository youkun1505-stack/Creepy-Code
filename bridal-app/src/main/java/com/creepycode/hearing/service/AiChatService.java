package com.creepycode.hearing.service;

import java.text.NumberFormat;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.TransactionException;

import com.creepycode.common.ai.AiAttachment;
import com.creepycode.common.ai.AiClient;
import com.creepycode.common.ai.ChatTurn;
import com.creepycode.common.exception.AiException;
import com.creepycode.hearing.dto.HearingAnswerItemView;
import com.creepycode.hearing.dto.VisualSummaryView;
import com.creepycode.hearing.dto.VisualSummaryView.TasteResult;
import com.creepycode.hearing.entity.AiChatMessage;
import com.creepycode.hearing.entity.ArchetypeMaster;
import com.creepycode.hearing.entity.OnboardingAnswer;
import com.creepycode.hearing.repository.AiChatMessageRepository;
import com.creepycode.hearing.repository.ArchetypeMasterRepository;
import com.creepycode.hearing.repository.OnboardingAnswerRepository;

/**
 * AI相談チャット（P-10）の業務ロジック。
 * 利用者の質問に AI が答える自由な相談を行い、発言ごとに AI_CHAT_MESSAGES へ保存する。
 */
@Service
public class AiChatService {

    private static final Logger log = LoggerFactory.getLogger(AiChatService.class);

    /** 発言の長さの上限（字）。画面の入力欄も同じ上限にする。 */
    public static final int MAX_LENGTH = 1000;

    /** AI に渡す過去の発言の件数の上限（新しいほうから数える。10往復ぶん）。 */
    static final int MAX_HISTORY_MESSAGES = 20;

    /** AI に渡す過去の発言の本文の合計字数の上限（字数は文字（コードポイント）で数える）。 */
    static final int MAX_HISTORY_CHARS = 8000;

    /** 添付ファイル1件の上限（バイト）。10MB。 */
    public static final int MAX_ATTACHMENT_BYTES = 10 * 1024 * 1024;

    /** 添付ファイル名を履歴に残すときの、字数の上限（拡張子を含む）。 */
    static final int MAX_FILE_NAME_LENGTH = 30;

    private static final String MIME_PNG = "image/png";
    private static final String MIME_JPEG = "image/jpeg";
    private static final String MIME_PDF = "application/pdf";
    // 先頭のバイト（ファイルの中身の印）。PNG・JPEG・PDF だけを受け付ける
    private static final int[] PNG_HEAD = { 0x89, 0x50, 0x4E, 0x47 };
    private static final int[] JPEG_HEAD = { 0xFF, 0xD8, 0xFF };
    private static final int[] PDF_HEAD = { 0x25, 0x50, 0x44, 0x46 };

    private static final String INSTRUCTIONS = """
            あなたは結婚式場のプランナーの助手です。
            お客様（利用者）の質問に、結婚式の準備に関する知識をもとに、わかりやすく答えてください。
            ・最後のお客様の発言に答える。それまでのやり取りも踏まえる
            ・お客様へ質問し返さない
            ・専門用語は使わず、かみ砕いて説明する
            ・返事は本文の文章だけを書く（見出しや JSON は付けない）
            """;

    /** 画像の頼み方の文章を作るときの、利用者の発言（会話に表示する文。AI にもこの文を渡す）。 */
    static final String IMAGE_PROMPT_REQUEST = "（画像の頼み方を作ってください）";

    /** 画像の頼み方の文章を作るときの AI への指示。ふつうの相談（INSTRUCTIONS）とは別にする。 */
    private static final String IMAGE_PROMPT_INSTRUCTIONS = """
            あなたは結婚式場のプランナーの助手です。
            お客様（利用者）のこれまでの相談と、事前ヒアリングの回答をもとに、結婚式の会場の雰囲気・装飾のイメージ画像を
            画像を作れる AI（ChatGPT など）に頼むための文章を作ってください。
            ・会場の雰囲気・装飾・色・光・構図を、画像を作る AI に伝わるように、具体的に書く
            ・お客様へ質問し返さない
            ・返事は、画像を作る AI に貼る文章の本文だけを書く（見出しや箇条書き、JSON は付けない）
            """;

    private final AiClient aiClient;
    private final AiChatMessageRepository chatRepository;
    private final OnboardingAnswerRepository answerRepository;
    private final ArchetypeMasterRepository archetypeRepository;
    private final HearingVisualService visualService;

    public AiChatService(AiClient aiClient, AiChatMessageRepository chatRepository,
            OnboardingAnswerRepository answerRepository, ArchetypeMasterRepository archetypeRepository,
            HearingVisualService visualService) {
        this.aiClient = aiClient;
        this.chatRepository = chatRepository;
        this.answerRepository = answerRepository;
        this.archetypeRepository = archetypeRepository;
        this.visualService = visualService;
    }

    /**
     * 画面の「かんたん質問の答え」欄に出す項目を、表示の順（STEP1・STEP2・STEP3・STEP4）で返す。
     * 回答の行が無いときは空のリストを返す（欄に「まだ答えていません」を出す）。
     * STEP1・STEP3・STEP4 の値は AI に渡す文と同じ作り方にする。STEP2 の好きな雰囲気は、画面にだけ出す（AI には渡さない）。
     */
    public List<HearingAnswerItemView> findAnswerItems(Long userId) {
        return answerRepository.findFirstByUserIdOrderByCreatedAtDesc(userId)
                .map(answer -> {
                    List<HearingAnswerItemView> hearing = hearingItems(answer);
                    return List.of(hearing.get(0), styleItem(userId), hearing.get(1), hearing.get(2),
                            hearing.get(3), hearing.get(4));
                })
                .orElse(List.of());
    }

    /** その利用者の相談の発言を、古い順に返す。まだ無いときは空のリストを返す。 */
    public List<AiChatMessage> findHistory(Long userId) {
        return chatRepository.findByUserIdOrderByCreatedAtAscMessageIdAsc(userId);
    }

    /**
     * 利用者の発言を受けて、AI の返事を作って保存し、返事と保存できたかを返す。
     * AI の呼び出しに失敗したときは、発言も返事も保存せず AiException を投げる。
     * 空の発言・1000字を超える発言は IllegalArgumentException を投げる（AI は呼ばない）。
     * 履歴や回答の読み出しが DB の失敗になったときは、AI を呼ばずに DataAccessException をそのまま投げる。
     * AI の返事のあとの保存が DB の失敗になったときは、例外を投げず、返事を返して saved を false にする
     * （画面は返事を出し、保存できなかった旨を添える）。
     * AI を待つあいだ DB 接続を握らないよう、このメソッド全体はトランザクションで包まない。
     * 保存は最後の saveAll の1回だけで、その中で2件がまとめて保存される（両方か、どちらも無しか）。
     */
    public ChatReply sendMessage(Long userId, String rawContent) {
        return sendMessage(userId, rawContent, null);
    }

    /**
     * 利用者の発言と、任意の添付ファイル1件（null で添付なし）を受けて、AI の返事を作って保存し、返事と保存できたかを返す。
     * 添付は、この回だけ AI に渡し、保存しない。履歴の発言の文章には「（添付：ファイル名）」を付ける。
     * 添付の種類（PNG・JPEG・PDF）・大きさ（10MB まで）・空でないことは、AI を呼ぶ前に確かめる。
     * 確かめに通らないときは AI は呼ばず IllegalArgumentException を投げる（発言の確かめも同じ）。
     * 保存の失敗の扱いは、2引数の sendMessage と同じ（返事を返して saved を false にする）。
     */
    public ChatReply sendMessage(Long userId, String rawContent, AiAttachment attachment) {
        String content = validate(rawContent);
        AiAttachment checked = attachment == null ? null : checkAttachment(attachment);

        // 今までのやり取りのうち、件数と字数の上限に収まる新しいほうの分だけを渡し、今回の発言を最後に足す
        List<ChatTurn> turns = new ArrayList<>(limitedHistory(userId));
        turns.add(new ChatTurn(AiChatMessage.ROLE_USER, content));

        // 履歴には、添付があれば添付のファイル名を付けた発言を残す（中身は残さない）
        String savedContent = checked == null ? content
                : content + "\n（添付：" + checked.fileName() + "）";
        return replyAndSave(userId, savedContent, turns, buildInstructions(userId, INSTRUCTIONS), checked);
    }

    /**
     * 画像の頼み方の文章を作って保存し、返事と保存できたかを返す。
     * 利用者の発言は「（画像の頼み方を作ってください）」として残し、AI の返事（画像を作る AI に貼る文章）をあとに保存する。
     * 指示はふつうの相談とは別のもの（IMAGE_PROMPT_INSTRUCTIONS）を使う。
     * 失敗の扱い（AI の失敗・空の返事は AiException、履歴の読み出しの失敗は DataAccessException、
     * 保存の失敗は返事を返して saved を false）は sendMessage と同じ。
     */
    public ChatReply createImagePrompt(Long userId) {
        List<ChatTurn> turns = new ArrayList<>(limitedHistory(userId));
        turns.add(new ChatTurn(AiChatMessage.ROLE_USER, IMAGE_PROMPT_REQUEST));
        return replyAndSave(userId, IMAGE_PROMPT_REQUEST, turns,
                buildInstructions(userId, IMAGE_PROMPT_INSTRUCTIONS), null);
    }

    /**
     * AI に返事を作らせ、利用者の発言（savedContent）と返事を1回の saveAll で保存する。
     * sendMessage と createImagePrompt の共通の部分。checked は AI に渡す添付（無いときは null）。
     */
    private ChatReply replyAndSave(Long userId, String savedContent, List<ChatTurn> turns, String instructions,
            AiAttachment checked) {
        // 添付が無いときは、今までと同じ2引数の呼び出しにする
        String reply = checked == null ? aiClient.generateReply(instructions, turns)
                : aiClient.generateReply(instructions, turns, checked);
        if (reply == null || reply.isBlank()) {
            throw new AiException("AI の返事が空でした。");
        }
        String replyText = reply.strip();

        // 利用者の発言を先に、AI の返事をあとに並べて、1回の saveAll でまとめて保存する（古い順に並ぶように）
        LocalDateTime now = LocalDateTime.now();
        try {
            chatRepository.saveAll(List.of(
                    newMessage(userId, AiChatMessage.ROLE_USER, savedContent, now),
                    newMessage(userId, AiChatMessage.ROLE_AI, replyText, now)));
        } catch (DataAccessException | TransactionException e) {
            // DB に接続できない・commit に失敗すると TransactionException（Spring のトランザクションの例外）になる。
            // 返事は作れているので捨てず、保存できなかったことだけを呼び出し元に伝える。原因は最後の引数でスタックトレースに残す
            log.warn("AI相談の発言と返事を保存できませんでした（返事は画面に出します）：{}：{}",
                    e.getClass().getName(), e.getMessage(), e);
            return new ChatReply(replyText, false);
        }
        return new ChatReply(replyText, true);
    }

    /**
     * 添付ファイルを確かめて、AI に渡す形（ファイル名は表示用に整えたもの、種類は小文字の MIME）にして返す。
     * 種類は届いた Content-Type と先頭のバイトの両方で確かめる。
     * 種類違い・空・10MB 超えは IllegalArgumentException を投げる。
     */
    static AiAttachment checkAttachment(AiAttachment attachment) {
        byte[] data = attachment.data();
        if (data == null || data.length == 0) {
            throw new IllegalArgumentException("空のファイルは添付できません。");
        }
        if (data.length > MAX_ATTACHMENT_BYTES) {
            throw new IllegalArgumentException("ファイルは10MB以下にしてください。");
        }
        String mime = attachment.mimeType() == null ? ""
                : attachment.mimeType().split(";")[0].strip().toLowerCase(Locale.ROOT);
        boolean matches = switch (mime) {
            case MIME_PNG -> startsWith(data, PNG_HEAD);
            case MIME_JPEG -> startsWith(data, JPEG_HEAD);
            case MIME_PDF -> startsWith(data, PDF_HEAD);
            default -> false;
        };
        if (!matches) {
            throw new IllegalArgumentException("添付できるのは PNG・JPEG・PDF のファイルだけです。");
        }
        return new AiAttachment(displayFileName(attachment.fileName()), mime, data);
    }

    /** ファイル名から、フォルダの部分を取り除き、長すぎるときは短くする（拡張子は残す）。 */
    static String displayFileName(String rawName) {
        String name = rawName == null ? "" : rawName.replace('\\', '/');
        name = name.substring(name.lastIndexOf('/') + 1).strip();
        if (name.isEmpty()) {
            return "添付ファイル";
        }
        if (name.codePointCount(0, name.length()) <= MAX_FILE_NAME_LENGTH) {
            return name;
        }
        // 拡張子（短いもの）は残し、前の部分を「…」で縮める
        int dot = name.lastIndexOf('.');
        String extension = dot > 0 && name.length() - dot <= 10 ? name.substring(dot) : "";
        int keep = MAX_FILE_NAME_LENGTH - extension.length() - 1;
        String head = name.substring(0, name.offsetByCodePoints(0, keep));
        return head + "…" + extension;
    }

    private static boolean startsWith(byte[] data, int[] head) {
        if (data.length < head.length) {
            return false;
        }
        for (int i = 0; i < head.length; i++) {
            if ((data[i] & 0xFF) != head[i]) {
                return false;
            }
        }
        return true;
    }

    /** 発言を整える（前後の空白を消す）。空・1000字超のときは IllegalArgumentException を投げる。 */
    static String validate(String rawContent) {
        if (rawContent == null || rawContent.isBlank()) {
            throw new IllegalArgumentException("発言を入力してください。");
        }
        String content = rawContent.strip();
        // 字数は文字（コードポイント）で数える
        if (content.codePointCount(0, content.length()) > MAX_LENGTH) {
            throw new IllegalArgumentException("発言は" + MAX_LENGTH + "字以内で入力してください。");
        }
        return content;
    }

    /** その利用者の過去の発言を、AI に渡す形にして、件数と字数の上限に収まる分だけ古い順に返す。 */
    private List<ChatTurn> limitedHistory(Long userId) {
        List<ChatTurn> past = new ArrayList<>();
        for (AiChatMessage message : findHistory(userId)) {
            past.add(new ChatTurn(message.getRole(), message.getContent()));
        }
        return limitHistory(past);
    }

    /**
     * 過去の発言のうち、新しいほうから数えて件数と字数の両方の上限に収まる分だけを、古い順のまま返す。
     * 新しいほうから順に足していき、上限を超える発言に当たったら、それより古い発言はすべて除く
     * （途中で本文を切ることはしない）。
     */
    static List<ChatTurn> limitHistory(List<ChatTurn> past) {
        List<ChatTurn> kept = new ArrayList<>();
        int totalChars = 0;
        for (int i = past.size() - 1; i >= 0 && kept.size() < MAX_HISTORY_MESSAGES; i--) {
            ChatTurn turn = past.get(i);
            String text = turn.content() == null ? "" : turn.content();
            int chars = text.codePointCount(0, text.length());
            if (totalChars + chars > MAX_HISTORY_CHARS) {
                break;
            }
            totalChars += chars;
            // 新しいほうから足しているので、先頭に入れて古い順に並べ直す
            kept.add(0, turn);
        }
        return kept;
    }

    /**
     * AI への指示を作る。base（ふつうの相談か画像の頼み方かの指示文）に、事前ヒアリング（Step1〜4）の回答を
     * 付ける。回答があれば指示に含め、無ければ含めない。仮の回答は作らない。
     */
    private String buildInstructions(Long userId, String base) {
        return answerRepository.findFirstByUserIdOrderByCreatedAtDesc(userId)
                .map(answer -> base + "\n" + describeAnswer(answer))
                .orElse(base);
    }

    /**
     * 事前ヒアリングの回答を、AI に渡す文章にする。
     * 項目の並びと書き方は、画面の欄と同じ hearingItems で決める。
     */
    private String describeAnswer(OnboardingAnswer answer) {
        StringBuilder text = new StringBuilder("【事前ヒアリングの回答】\n");
        for (HearingAnswerItemView item : hearingItems(answer)) {
            text.append("・").append(item.label()).append("：").append(item.value()).append("\n");
        }
        return text.toString();
    }

    /**
     * 事前ヒアリングのうち、STEP1・STEP3・STEP4 の項目を、この順で作る。
     * AI に渡す文と画面の欄の両方が、この作り方を使う（値が食い違わないようにするため）。
     */
    private List<HearingAnswerItemView> hearingItems(OnboardingAnswer answer) {
        String archetype = answer.getArchetypeId() == null ? "まだイメージできない"
                : archetypeRepository.findById(answer.getArchetypeId())
                        .map(master -> master.getName() + "（" + master.getDescription() + "）")
                        .orElse("まだイメージできない");
        String desiredDate = answer.getDesiredDate() == null ? "まだ決まっていない" : answer.getDesiredDate().toString();
        String budget = answer.getBudget() == null ? "まだ決まっていない"
                : NumberFormat.getNumberInstance(Locale.JAPAN).format(answer.getBudget()) + "円";
        return List.of(
                new HearingAnswerItemView("理想のカップル像", archetype),
                new HearingAnswerItemView("希望日程", desiredDate),
                new HearingAnswerItemView("予算", budget),
                new HearingAnswerItemView("決められないこと", orNone(answer.getUndecidedTags())),
                new HearingAnswerItemView("こだわりたいこと", orNone(answer.getDecidedTags())));
    }

    /**
     * STEP2 の好きな雰囲気の項目を作る。見出しの文を value に、テイストごとの細かい好みを details に分けて入れ、
     * 画面では細かい好みを1件ずつ別の行に出す。Step2 をまだ答えていないときは「まだ答えていません」、
     * 好きなテイストが無いときは「特になし」。
     */
    private HearingAnswerItemView styleItem(Long userId) {
        Optional<VisualSummaryView> found = visualService.findVisualSummary(userId);
        if (found.isEmpty()) {
            return new HearingAnswerItemView("好きな雰囲気", "まだ答えていません");
        }
        VisualSummaryView summary = found.get();
        if (summary.isEmpty()) {
            return new HearingAnswerItemView("好きな雰囲気", "特になし");
        }
        List<String> details = summary.tasteResults().stream()
                .map(TasteResult::detailText)
                .toList();
        return new HearingAnswerItemView("好きな雰囲気", summary.headline(), details);
    }

    private String orNone(String value) {
        return value == null || value.isBlank() ? "特になし" : value;
    }

    private AiChatMessage newMessage(Long userId, String role, String content, LocalDateTime createdAt) {
        AiChatMessage message = new AiChatMessage();
        message.setUserId(userId);
        message.setRole(role);
        message.setContent(content);
        message.setCreatedAt(createdAt);
        return message;
    }
}
