package com.creepycode.chat.service;

import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.creepycode.chat.dto.AgreementScreen;
import com.creepycode.chat.entity.Message;
import com.creepycode.chat.repository.MessageRepository;
import com.creepycode.plan.dto.PriceRevisionItemDto;
import com.creepycode.plan.dto.PriceRevisionSummaryDto;
import com.creepycode.plan.entity.Plan;
import com.creepycode.plan.entity.PlanStatus;
import com.creepycode.plan.repository.PlanRepository;
import com.creepycode.plan.service.PlanAccessService;
import com.creepycode.plan.service.PlanNotFoundException;
import com.creepycode.plan.service.PriceRevisionService;

/**
 * 顧客がチャット画面（P-14）から「このプランで合意する」を行う処理。Issue #124（基本設計書 v1.7 の 5-3 P-14・4-2・6-4）。
 *
 * 決まり：
 * - 合意できるのは、顧客本人の一番新しいプランが「お客様確認中」で、担当プランナーが決まっているときだけ。
 *   プランを指定する引数は持たない（チャットと同じく、他人のプランを指定できないため）。
 * - 未反映の価格改定（PLAN_OPTIONS.UNIT_PRICE と PRICE_MASTER.BASE_PRICE の差）があるときは、確認画面で旧価格・新価格・差額を見せ、
 *   同意のチェックをもらってから合意する。合意のときに、オプションの単価を最新の価格に置き換える（2026-12-16 本人の決定）。
 * - 確認画面を開いたあとで価格が変わっていたら、合意せずに確認画面へ戻す（見せていない金額で合意させない）。
 * - 合意したら、状態を「合意済み」にして合意の日時（AGREED_AT）を記録し、チャットに「このプランで合意しました。」を顧客の発言として残す
 *   （担当プランナーが P-17 で気づけるように。2026-12-16 本人の決定）。
 * - 書き換えは1つのトランザクションで行う。途中で失敗したら、単価の置き換えも取り消す。
 */
@Service
public class PlanAgreementService {

    /** 合意したときにチャットへ残す文。 */
    static final String AGREED_MESSAGE = "このプランで合意しました。";

    static final String NOT_AGREEABLE_MESSAGE = "今のプランは、合意できる状態ではありません。担当プランナーからの提案が届いてから合意できます。";
    static final String REVISION_NOT_CONFIRMED_MESSAGE = "価格改定の内容を確かめて、「内容を確認し、新しい価格で合意します」にチェックを入れてください。";
    static final String REVISION_CHANGED_MESSAGE = "この画面を開いたあとで価格が変わりました。新しい内容を確かめてから、もう一度合意してください。";

    private final PlanAccessService planAccessService;
    private final PlanRepository planRepository;
    private final PriceRevisionService priceRevisionService;
    private final MessageRepository messageRepository;

    public PlanAgreementService(PlanAccessService planAccessService, PlanRepository planRepository,
            PriceRevisionService priceRevisionService, MessageRepository messageRepository) {
        this.planAccessService = planAccessService;
        this.planRepository = planRepository;
        this.priceRevisionService = priceRevisionService;
        this.messageRepository = messageRepository;
    }

    /**
     * 合意できるプランかを返す（お客様確認中で、担当プランナーが決まっている）。チャット画面のボタンの表示にも使う。
     */
    public static boolean isAgreeable(Plan plan) {
        return plan != null && !plan.isAgreed() && plan.getStatus() == PlanStatus.CUSTOMER_REVIEWING
                && plan.getPlannerId() != null;
    }

    /**
     * 合意の確認画面の中身を作る（合意できるか・価格改定の判定・画面に出した改定を表す文字）。
     * プランが無いときは ChatPlanNotFoundException。合意済みなら PlanAlreadyAgreedException。
     */
    @Transactional(readOnly = true)
    public AgreementScreen findAgreementScreen(Long userId) {
        Plan plan = findCustomerPlan(userId);
        if (plan.isAgreed()) {
            throw new PlanAlreadyAgreedException();
        }
        if (!isAgreeable(plan)) {
            return new AgreementScreen(false, null, "");
        }
        PriceRevisionSummaryDto revision = priceRevisionService.checkRevisions(plan.getPlanId(), userId);
        return new AgreementScreen(true, revision, revisionKey(revision));
    }

    /**
     * 顧客本人の一番新しいプランで合意する。
     *
     * @param userId            ログイン中の顧客
     * @param revisionConfirmed 確認画面の「内容を確認し、新しい価格で合意します」にチェックがあったか
     * @param shownRevisionKey  確認画面に出した改定を表す文字（AgreementScreen.revisionKey）。改定が無かったときは空
     * @throws ChatPlanNotFoundException     プランが無い
     * @throws PlanAlreadyAgreedException    すでに合意済み
     * @throws PlanAgreementException        合意できる状態ではない（ほかの操作で状態が変わったときも）
     * @throws PlanAgreementRevisionException 未反映の改定に同意していない、または確認画面を開いたあとで価格が変わった
     */
    @Transactional
    public void agree(Long userId, boolean revisionConfirmed, String shownRevisionKey) {
        Plan plan = findCustomerPlan(userId);
        if (plan.isAgreed()) {
            throw new PlanAlreadyAgreedException();
        }
        if (!isAgreeable(plan)) {
            throw new PlanAgreementException(NOT_AGREEABLE_MESSAGE);
        }
        Long planId = plan.getPlanId();

        PriceRevisionSummaryDto revision = priceRevisionService.checkRevisions(planId, userId);
        if (revision.isHasRevisions()) {
            if (!revisionKey(revision).equals(Objects.requireNonNullElse(shownRevisionKey, ""))) {
                throw new PlanAgreementRevisionException(REVISION_CHANGED_MESSAGE);
            }
            if (!revisionConfirmed) {
                throw new PlanAgreementRevisionException(REVISION_NOT_CONFIRMED_MESSAGE);
            }
            // 同意をもらった改定を、オプションの単価に反映してから合意する（合意のあとは価格改定の影響を受けない）
            PriceRevisionSummaryDto applied = priceRevisionService.updateToLatestPrices(planId, userId);
            if (!matchesShownPrices(revision, applied)) {
                // 確かめてから置き換えるまでの間に、料金マスタの価格が変わった。置き換えも取り消して、見直してもらう
                throw new PlanAgreementRevisionException(REVISION_CHANGED_MESSAGE);
            }
        }

        LocalDateTime now = LocalDateTime.now();
        int updated = planRepository.agreeIfReviewing(planId, userId, PlanStatus.CUSTOMER_REVIEWING,
                PlanStatus.AGREED, now);
        if (updated == 0) {
            // 確かめたあとに、ほかの操作（同時に押した・担当の交代など）で状態が変わっていた。単価の置き換えも取り消す
            boolean agreedByOther = planRepository.findById(planId).map(Plan::isAgreed).orElse(false);
            if (agreedByOther) {
                // 同時に押して、もう一方が先に合意していた。合意は済んでいるので、満足度評価へ進めてよい
                throw new PlanAlreadyAgreedException();
            }
            throw new PlanAgreementException(NOT_AGREEABLE_MESSAGE);
        }
        messageRepository.save(new Message(planId, userId, AGREED_MESSAGE, now));
    }

    /**
     * 改定の中身を表す文字を作る。改定のあるオプションごとに「オプション番号:旧単価>新単価:数量」を、番号の順に「,」でつなぐ。
     * 改定が無いときは空の文字。確認画面に出した内容と、合意のときの内容が同じかを比べるのに使う。
     */
    static String revisionKey(PriceRevisionSummaryDto revision) {
        if (revision == null || !revision.isHasRevisions()) {
            return "";
        }
        return revision.getRevisedItems().stream()
                .sorted(Comparator.comparing(PriceRevisionItemDto::getOptionId,
                        Comparator.nullsFirst(Comparator.naturalOrder())))
                .map(item -> item.getOptionId() + ":" + item.getOldUnitPrice() + ">" + item.getNewUnitPrice()
                        + ":" + item.getQuantity())
                .collect(Collectors.joining(","));
    }

    /**
     * 単価を置き換えたあとの値が、確認画面で見せた新しい価格と同じかを返す。
     * 改定のあったオプションごとに、置き換えたあとの単価（applied の旧単価＝今の単価）と、見せた新単価を比べる。
     */
    private static boolean matchesShownPrices(PriceRevisionSummaryDto shown, PriceRevisionSummaryDto applied) {
        if (applied == null) {
            return false;
        }
        Map<Long, Integer> current = applied.getItems().stream()
                .collect(Collectors.toMap(PriceRevisionItemDto::getOptionId, PriceRevisionItemDto::getOldUnitPrice,
                        (a, b) -> a));
        return shown.getRevisedItems().stream()
                .allMatch(item -> Objects.equals(current.get(item.getOptionId()), item.getNewUnitPrice()));
    }

    private Plan findCustomerPlan(Long userId) {
        try {
            return planAccessService.requireCustomerLatestPlan(userId);
        } catch (PlanNotFoundException e) {
            throw new ChatPlanNotFoundException();
        }
    }
}
