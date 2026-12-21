package com.creepycode.hearing.controller;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.TransactionException;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.multipart.MultipartFile;

import com.creepycode.auth.service.LoginUser;
import com.creepycode.common.ai.AiAttachment;
import com.creepycode.common.exception.AiException;
import com.creepycode.hearing.dto.AiChatMessageRequest;
import com.creepycode.hearing.dto.AiChatMessageView;
import com.creepycode.hearing.entity.AiChatMessage;
import com.creepycode.hearing.service.AiChatService;
import com.creepycode.hearing.service.AiChatService.DeepDiveState;
import com.creepycode.hearing.service.ChatReply;
import com.creepycode.hearing.service.ChoiceReply;
import com.creepycode.plan.dto.MyPlanView;
import com.creepycode.plan.entity.Plan;
import com.creepycode.plan.entity.PlanStatus;
import com.creepycode.plan.service.MyPlanService;

import jakarta.servlet.http.HttpSession;

/**
 * AIに相談する画面（P-10）。2つのモードがある。
 * ・深掘りモード（プランがある人の既定）：AI が1問ずつ質問し、利用者が答える（/answers・/skip・/start）。
 * ・質問モード：利用者の質問に AI が答える（/messages）。
 * AI が作ったプランがあれば、その要点を横に出し、［相談した内容をプランに反映する］で作り直せるようにする
 * （2026-12-08 に流れを変更：STEP4 → 生成 → この画面 → 反映して作り直す → マイプラン）。
 */
@Controller
@RequestMapping("/hearing/deepdive")
public class DeepDiveController {

    private static final Logger log = LoggerFactory.getLogger(DeepDiveController.class);

    private static final String VIEW = "hearing/deepdive";
    // AI の返事の失敗が続いた回数を、セッションに覚えておくときの名前
    private static final String FAILURE_COUNT = "deepDiveFailureCount";
    // 基本設計書 6-5：3回連続で失敗したら、プランナーへの手動作成の依頼を案内する
    private static final int MAX_FAILURES = 3;
    // AI の返事の失敗・履歴の読み出しの失敗のときに利用者へ出す文（例外の中身は出さない）
    private static final String AI_FAILURE_MESSAGE = "AI の返事を作れませんでした。もう一度お試しください。";
    private static final String READ_FAILURE_MESSAGE = "相談の履歴を読み込めませんでした。もう一度お試しください。";
    // 深掘りの回の状態が合わない（別の画面で先に進んだ など）ときの案内
    private static final String STATE_MESSAGE = "画面を読み込み直してください。";
    // 質問モードの名前（画面の URL の mode に使う）。それ以外・無いときは、プランがあれば深掘りモード
    private static final String MODE_QUESTION = "question";
    // プランが無いときに、深掘りモードのボタンの横に出す理由
    private static final String PLAN_REASON = "プランができると使えます";
    // 返事は出せたが保存できなかったときに、返事に添える案内
    private static final String SAVE_NOTICE = "この返事は保存できませんでした。画面を読み込み直すと消えます。";

    private final AiChatService aiChatService;
    private final MyPlanService myPlanService;

    public DeepDiveController(AiChatService aiChatService, MyPlanService myPlanService) {
        this.aiChatService = aiChatService;
        this.myPlanService = myPlanService;
    }

    /**
     * 画面を表示する。mode が question なら質問モード。それ以外は、プランがあれば深掘りモード、無ければ質問モード。
     * 深掘りモードでは回の状態を渡す（deepFinished：回が終わっている。needsFirstQuestion：回が無く、1問目を頼む）。
     * ログイン中の顧客の、それまでの相談の履歴を古い順に渡す（chatMessages）。
     * かんたん質問の答えの欄の項目も渡す（answerItems。答えが無ければ空）。欄は読むだけ。
     * AI が作ったプランを読めるときは、その中身も渡す（planView。無いときは null）。
     * ［相談した内容をプランに反映する］は、プランが AI提案確認中で、作り直しの最中でないときだけ出す（canReflect）。
     */
    @GetMapping
    public String show(@AuthenticationPrincipal LoginUser loginUser,
            @RequestParam(name = "mode", required = false) String mode, Model model) {
        Long userId = loginUser.getUserId();
        boolean canDeepDive = addPlan(userId, model);
        // 深掘りモードは、プランがある人だけ。プランが無い人は、押せない理由を出して質問モードで開く
        boolean deepMode = canDeepDive && !MODE_QUESTION.equals(mode);
        model.addAttribute("canDeepDive", canDeepDive);
        model.addAttribute("deepMode", deepMode);
        model.addAttribute("planReason", PLAN_REASON);
        model.addAttribute("skipText", AiChatService.SKIP_TEXT);
        // 回の状態は深掘りモードのときだけ見る（質問モードでは使わない）
        DeepDiveState state = deepMode ? aiChatService.deepDiveState(userId) : null;
        model.addAttribute("needsFirstQuestion", state == DeepDiveState.NONE);
        model.addAttribute("deepFinished", state == DeepDiveState.FINISHED);

        List<AiChatMessage> history = aiChatService.findHistory(userId);
        List<AiChatMessageView> chatMessages = history.stream()
                .map(message -> new AiChatMessageView(message.getRole(), shownText(message), message.getCreatedAt()))
                .toList();
        model.addAttribute("chatMessages", chatMessages);
        // 回の途中で最後が候補つきの AI の質問なら、候補を画面に出す（深掘りモードだけ。回が終わったあとは出さない）
        if (deepMode && state == DeepDiveState.IN_PROGRESS) {
            ChoiceReply choices = lastQuestionChoices(history);
            if (choices != null) {
                model.addAttribute("chatChoices", choices);
            }
        }
        model.addAttribute("answerItems", aiChatService.findAnswerItems(userId));
        model.addAttribute("maxChatLength", AiChatService.MAX_LENGTH);
        return VIEW;
    }

    /**
     * 履歴に出す発言の文。深掘りモードの AI の発言は、候補の印と候補を除いた本文だけにする（候補が読めないときは元の文のまま）。
     * 質問モードの発言と利用者の発言は加工しない。モードは発言ごとの mode で決める（画面のモードでは切らない）。
     */
    private static String shownText(AiChatMessage message) {
        if (!isDeepDiveAi(message)) {
            return message.getContent();
        }
        ChoiceReply parsed = ChoiceReply.parse(message.getContent());
        return parsed.hasChoices() ? parsed.text() : message.getContent();
    }

    /**
     * 発言が、深掘りモードの AI の返事かどうか。
     */
    private static boolean isDeepDiveAi(AiChatMessage message) {
        return AiChatMessage.ROLE_AI.equals(message.getRole())
                && AiChatMessage.MODE_DEEPDIVE.equals(message.getMode());
    }

    /**
     * 履歴の最後が候補つきの深掘りの AI の質問なら、その候補を返す。
     * 最後が利用者の発言・質問モードの発言・候補が無いときは null。
     */
    private static ChoiceReply lastQuestionChoices(List<AiChatMessage> history) {
        if (history.isEmpty()) {
            return null;
        }
        AiChatMessage last = history.get(history.size() - 1);
        if (!isDeepDiveAi(last)) {
            return null;
        }
        ChoiceReply parsed = ChoiceReply.parse(last.getContent());
        return parsed.hasChoices() ? parsed : null;
    }

    /**
     * 横に出すプランと、反映のボタンを出すかを Model に入れる。
     * プランを読めたときは true を返す（深掘りモードが使える）。
     */
    private boolean addPlan(Long userId, Model model) {
        MyPlanView planView = null;
        boolean canReflect = false;
        Optional<Plan> plan = myPlanService.findPlan(userId);
        if (plan.isPresent() && plan.get().getAiDraft() != null) {
            MyPlanView view = myPlanService.buildView(plan.get());
            if (view.readable()) {
                planView = view;
                canReflect = plan.get().getStatus() == PlanStatus.CUSTOMER_DRAFT_REVIEW
                        && !myPlanService.isRegenerating(userId);
            }
        }
        model.addAttribute("planView", planView);
        model.addAttribute("canReflect", canReflect);
        return planView != null;
    }

    /**
     * 利用者の発言を受けて、AI の返事を JSON で返す（質問モード）。
     * 成功：200 と {ok: true, reply: 返事}。
     * 返事は作れたが保存できなかった：200 と {ok: true, reply: 返事, saved: false, notice: 案内}。
     * この場合は失敗の回数を増やさず、数え直しもしない。
     * 入力の誤り（空・1000字超）：400 と {ok: false, message: 理由}（失敗の回数には数えない）。
     * AI の失敗・履歴の読み出しの失敗（DB）：502 と {ok: false, message, giveUp}。
     * giveUp は連続で3回失敗したら true（プランナーへの依頼を案内する）。
     * 利用者への文には、例外の中身（DB の詳しい情報など）を出さず、原因はログに残す。
     */
    @PostMapping("/messages")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> sendMessage(@AuthenticationPrincipal LoginUser loginUser,
            @RequestBody AiChatMessageRequest request, HttpSession session) {
        Long userId = loginUser.getUserId();
        String content = request == null ? null : request.content();
        return reply(userId, session, () -> aiChatService.sendMessage(userId, content), false);
    }

    /**
     * それまでの相談と事前ヒアリングの答え、今のプランをもとに、画像を作れる AI に頼むための文章を作り、返事として JSON で返す。
     * 形・失敗の回数の数え方・保存できなかったときの扱いは /messages（JSON の送信）と同じ。
     * 利用者の発言として「（画像の頼み方を作ってください）」が会話に残る。
     */
    @PostMapping("/image-prompts")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> createImagePrompt(@AuthenticationPrincipal LoginUser loginUser,
            HttpSession session) {
        Long userId = loginUser.getUserId();
        return reply(userId, session, () -> aiChatService.createImagePrompt(userId), false);
    }

    /**
     * 利用者の発言と、添付ファイル1件（任意）を、multipart/form-data で受けて、AI の返事を JSON で返す（質問モード）。
     * 形式は JSON の送信と同じ。添付は PNG・JPEG・PDF のみ、1件まで、10MB まで。
     * 添付の誤り（2件以上・空・種類違い・10MB 超え）は、AI を呼ばず 400 と理由を返す。
     */
    @PostMapping(value = "/messages", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseBody
    public ResponseEntity<Map<String, Object>> sendMessageWithFile(@AuthenticationPrincipal LoginUser loginUser,
            @RequestParam(name = "content", required = false) String content,
            @RequestParam(name = "file", required = false) List<MultipartFile> files, HttpSession session) {
        Long userId = loginUser.getUserId();
        AiAttachment attachment;
        try {
            attachment = toAttachment(files);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("ok", false, "message", e.getMessage()));
        }
        // 添付が無いときは、今までと同じ2引数の呼び出しにする
        return reply(userId, session, () -> attachment == null ? aiChatService.sendMessage(userId, content)
                : aiChatService.sendMessage(userId, content, attachment), false);
    }

    /**
     * 深掘りモードで、利用者の答えを JSON で受けて、次の質問（5件目ならまとめ）を返す。
     * 応答の形は /messages と同じで、回が終わったかを done（true なら まとめの後）で返す。
     * 回の途中でないとき（まとめのあと など）は 409 と {ok: false, message} を返し、AI は呼ばない。
     */
    @PostMapping("/answers")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> answerDeepDive(@AuthenticationPrincipal LoginUser loginUser,
            @RequestBody AiChatMessageRequest request, HttpSession session) {
        Long userId = loginUser.getUserId();
        String content = request == null ? null : request.content();
        return reply(userId, session, () -> aiChatService.answerDeepDive(userId, content, null), true);
    }

    /**
     * 深掘りモードで、答えを添付つき（multipart/form-data）で受ける。添付の扱いは /messages と同じ。
     */
    @PostMapping(value = "/answers", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseBody
    public ResponseEntity<Map<String, Object>> answerDeepDiveWithFile(@AuthenticationPrincipal LoginUser loginUser,
            @RequestParam(name = "content", required = false) String content,
            @RequestParam(name = "file", required = false) List<MultipartFile> files, HttpSession session) {
        Long userId = loginUser.getUserId();
        AiAttachment attachment;
        try {
            attachment = toAttachment(files);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("ok", false, "message", e.getMessage()));
        }
        return reply(userId, session, () -> aiChatService.answerDeepDive(userId, content, attachment), true);
    }

    /**
     * 深掘りモードで［次の質問へ］。今の質問を飛ばし、決まった文を答えとして数えて、別の話題の次の質問を返す。
     * 応答の形は /answers と同じ。回の途中でないときは 409。
     */
    @PostMapping("/skip")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> skipDeepDiveQuestion(@AuthenticationPrincipal LoginUser loginUser,
            HttpSession session) {
        Long userId = loginUser.getUserId();
        return reply(userId, session, () -> aiChatService.skipDeepDiveQuestion(userId), true);
    }

    /**
     * 深掘りモードで、回を1問目から始める（回が無いときの自動の1問目と、［もう一度深掘りする］）。
     * 応答の形は /answers と同じ。回の途中のときは 409（今の質問に答えてもらう）。
     */
    @PostMapping("/start")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> startDeepDive(@AuthenticationPrincipal LoginUser loginUser,
            HttpSession session) {
        Long userId = loginUser.getUserId();
        return reply(userId, session, () -> aiChatService.startDeepDive(userId), true);
    }

    /**
     * AI に発言を渡して、返事を JSON で返す（質問モード・深掘りモードで共通）。
     * 失敗の数え方と応答の形は、どの送信でも同じ。withDone が true のときは、回が終わったかを done で返す。
     */
    private ResponseEntity<Map<String, Object>> reply(Long userId, HttpSession session,
            Supplier<ChatReply> send, boolean withDone) {
        try {
            ChatReply result = send.get();
            Map<String, Object> body = new HashMap<>();
            body.put("ok", true);
            body.put("reply", result.reply());
            if (result.saved()) {
                session.removeAttribute(FAILURE_COUNT);
            } else {
                // 返事は出すが、保存できなかったので、失敗の回数は変えない
                body.put("saved", false);
                body.put("notice", SAVE_NOTICE);
            }
            if (withDone) {
                boolean done = isRoundFinished(userId);
                body.put("done", done);
                putChoices(body, result.reply(), done);
            }
            return ResponseEntity.ok(body);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("ok", false, "message", e.getMessage()));
        } catch (IllegalStateException e) {
            // 深掘りの回の状態が合わない。AI は呼んでおらず、失敗ではないので回数には数えない
            log.info("深掘りの回の状態が合わないため、送信を受け付けませんでした：{}", e.getMessage());
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("ok", false, "message", STATE_MESSAGE));
        } catch (AiException e) {
            int failures = countFailure(session);
            log.warn("AI相談の返事の作成に失敗しました（{}回目）：{}", failures, e.getMessage());
            return failureResponse(AI_FAILURE_MESSAGE, failures);
        } catch (DataAccessException | TransactionException e) {
            // 発言の前の履歴などの読み出しが失敗した（DB に接続できない場合は TransactionException になる）。
            // AI は呼んでいないが、AI の失敗と同じく回数に数える。原因は最後の引数でスタックトレースに残す
            int failures = countFailure(session);
            log.warn("AI相談の履歴の読み出しに失敗しました（{}回目）：{}：{}",
                    failures, e.getClass().getName(), e.getMessage(), e);
            return failureResponse(READ_FAILURE_MESSAGE, failures);
        }
    }

    /**
     * 深掘りの返事から候補の印を読み、候補があれば reply を本文だけに入れ直す。
     * 候補は、回が終わっていないときだけ choices（multiple・options）に入れる。候補が無いときは何もしない。
     */
    private static void putChoices(Map<String, Object> body, String raw, boolean done) {
        ChoiceReply parsed = ChoiceReply.parse(raw);
        if (!parsed.hasChoices()) {
            return;
        }
        body.put("reply", parsed.text());
        if (!done) {
            body.put("choices", Map.of("multiple", parsed.multiple(), "options", parsed.options()));
        }
    }

    /**
     * 回が終わったか（まとめのあと）を求める。読めないときは false（回の途中として画面に出す）。
     * 返事はもう保存されているので、ここで読めなくても送信は失敗にしない。
     */
    private boolean isRoundFinished(Long userId) {
        try {
            return aiChatService.deepDiveState(userId) == DeepDiveState.FINISHED;
        } catch (DataAccessException | TransactionException e) {
            log.warn("深掘りの回の状態を読めませんでした（回の途中として出します）：{}：{}",
                    e.getClass().getName(), e.getMessage(), e);
            return false;
        }
    }

    /**
     * 届いたファイルを1件の添付にする。ファイル欄が空（名前が無い）のときは添付なし（null）。
     * 2件以上・中身を読めないときは IllegalArgumentException を投げる。
     */
    private static AiAttachment toAttachment(List<MultipartFile> files) {
        if (files == null) {
            return null;
        }
        // ファイルを選んでいない欄は、名前も中身も空で届くので数えない
        List<MultipartFile> chosen = files.stream()
                .filter(file -> (file.getOriginalFilename() != null && !file.getOriginalFilename().isBlank())
                        || file.getSize() > 0)
                .toList();
        if (chosen.isEmpty()) {
            return null;
        }
        if (chosen.size() > 1) {
            throw new IllegalArgumentException("添付は1回に1ファイルまでです。");
        }
        MultipartFile file = chosen.get(0);
        try {
            return new AiAttachment(file.getOriginalFilename(), file.getContentType(), file.getBytes());
        } catch (IOException e) {
            throw new IllegalArgumentException("ファイルを読み込めませんでした。もう一度選んでください。");
        }
    }

    /** 失敗の回数を1つ増やして、セッションに覚えておき、増えた後の回数を返す。 */
    private int countFailure(HttpSession session) {
        Integer previous = (Integer) session.getAttribute(FAILURE_COUNT);
        int failures = previous == null ? 1 : previous + 1;
        session.setAttribute(FAILURE_COUNT, failures);
        return failures;
    }

    /** 502 の失敗の応答を作る。3回以上続いたときは giveUp を true にする。 */
    private ResponseEntity<Map<String, Object>> failureResponse(String message, int failures) {
        return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                .body(Map.of("ok", false, "message", message, "giveUp", failures >= MAX_FAILURES));
    }
}
