package com.creepycode.plan.repository;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import com.creepycode.plan.dto.SimilarCaseCandidate;
import com.creepycode.plan.entity.Plan;
import com.creepycode.plan.entity.PlanStatus;

/**
 * プラン（T-04 PLANS）の DB アクセス。
 */
public interface PlanRepository extends JpaRepository<Plan, Long> {

    /** その顧客の、いちばん新しいプランを探す（作り直しは同じ行で行うので、ふつうは1件だけ）。 */
    Optional<Plan> findFirstByUserIdOrderByCreatedAtDesc(Long userId);

    /** その担当プランナーのプランを、更新日時の新しい順に取り出す（担当が無いときは空）。 */
    List<Plan> findByPlannerIdOrderByUpdatedAtDesc(Long plannerId);

    /** 指定のステータスのプランの件数を返す（管理者ダッシュボードの担当未定のプラン数と、プランナー管理のアサイン中の件数に使う）。 */
    long countByStatus(PlanStatus status);

    /** 担当プランナーが指定された人たちのプランを、まとめて取り出す（管理者のプランナー管理で件数を数えるため）。 */
    List<Plan> findByPlannerIdIn(Collection<Long> plannerIds);

    /** その状態のプランを、更新日時の古い順に取り出す（管理者の担当割り当ての一覧で、古いものから並べるため）。 */
    List<Plan> findByStatusOrderByUpdatedAtAsc(PlanStatus status);

    /** 個人情報や自由記述を読み込まず、類似事例に必要な構造化情報だけを取得する。 */
    @Query("""
            select new com.creepycode.plan.dto.SimilarCaseCandidate(
                p.updatedAt, a.archetypeId, archetype.name,
                a.budget, a.desiredDate, a.undecidedTags, a.decidedTags)
            from Plan p
            join OnboardingAnswer a on a.answerId = p.answerId
            join User u on u.userId = p.userId
            left join ArchetypeMaster archetype on archetype.archetypeId = a.archetypeId
            where p.status = :status
                and p.planId <> :targetPlanId
                and p.userId <> :targetUserId
                and a.userId = p.userId
                and u.deletedAt is null
            order by p.updatedAt desc, p.planId desc
            """)
    List<SimilarCaseCandidate> findSimilarCases(@Param("targetPlanId") Long targetPlanId,
            @Param("targetUserId") Long targetUserId, @Param("status") PlanStatus status);

    /** プランIDと顧客IDに一致するプランを取得する。 */
    Optional<Plan> findByPlanIdAndUserId(Long planId, Long userId);

    /**
     * 「プランナーアサイン中」のプランだけを、担当の割り当てにする（条件付きの更新）。
     * 状態が今の値のときだけ書き換えるので、先に割り当てた人の結果を、あとの人が上書きしない。
     * 戻り値は更新した件数（0 なら、ほかの操作で状態が変わっていた）。
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update Plan p set p.plannerId = :plannerId, p.status = :preparing, p.assignedAt = :now, p.updatedAt = :now "
            + "where p.planId = :planId and p.status = :assigning")
    int assignPlannerIfAssigning(@Param("planId") Long planId, @Param("plannerId") Long plannerId,
            @Param("assigning") PlanStatus assigning, @Param("preparing") PlanStatus preparing,
            @Param("now") LocalDateTime now);

    /**
     * その顧客の「AI提案確認中」のプランだけを、「プランナーアサイン中」にする（条件付きの更新。P-12 の［プランナーに相談する］）。
     * 状態が今の値のときだけ書き換えるので、二重に押したときや、作り直しと重なったときに、状態を戻したり2回送ったりしない。
     * 更新日時は送った日時にする（管理者の割り当ての一覧は、更新日時の古い順に並ぶため）。
     * 戻り値は更新した件数（0 なら、ほかの操作で状態が変わっていた）。
     * 呼び出し側（MyPlanService.sendToPlanner）はトランザクションで包まないので、ここで確定させる。
     */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update Plan p set p.status = :assigning, p.updatedAt = :now "
            + "where p.planId = :planId and p.userId = :userId and p.status = :draftReview")
    int sendToPlannerIfDraftReview(@Param("planId") Long planId, @Param("userId") Long userId,
            @Param("draftReview") PlanStatus draftReview, @Param("assigning") PlanStatus assigning,
            @Param("now") LocalDateTime now);

    /**
     * 担当プランナーの「準備中」のプランだけを、お客様に提出する（条件付きの更新。P-16 の［お客様に提出する］。Issue #203）。
     * 作業中の版（EDITING_AI_DRAFT・EDITING_VALUE_SUMMARY）があればお客様に見せる列（AI_DRAFT・VALUE_SUMMARY）へ写し、
     * 作業中の版を空に戻して、状態を「お客様確認中」にする。作業中の版が無い列は、今の値のまま。
     * 担当で、状態が今の値のときだけ書き換えるので、二重に押したときや担当が替わったあとは何もしない。
     * 戻り値は更新した件数（0 なら、担当でないか、準備中ではなかった）。
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update Plan p set p.aiDraft = coalesce(p.editingAiDraft, p.aiDraft), "
            + "p.valueSummary = coalesce(p.editingValueSummary, p.valueSummary), "
            + "p.editingAiDraft = null, p.editingValueSummary = null, "
            + "p.status = :reviewing, p.updatedAt = :now "
            + "where p.planId = :planId and p.plannerId = :plannerId and p.status = :preparing")
    int submitIfPreparing(@Param("planId") Long planId, @Param("plannerId") Long plannerId,
            @Param("preparing") PlanStatus preparing, @Param("reviewing") PlanStatus reviewing,
            @Param("now") LocalDateTime now);

    /**
     * その顧客の「お客様確認中」で担当が決まっているプランだけを、「合意済み」にする（条件付きの更新。P-14 の［このプランで合意する］。Issue #124）。
     * 合意の日時（AGREED_AT）も記録する。予定金額の凍結とチャットの保持期間の起点になる。
     * 状態が今の値のときだけ書き換えるので、二重に押したときや、ほかの操作と重なったときに2回合意しない。
     * 戻り値は更新した件数（0 なら、ほかの操作で状態が変わっていた）。
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update Plan p set p.status = :agreed, p.agreedAt = :now, p.updatedAt = :now "
            + "where p.planId = :planId and p.userId = :userId and p.status = :reviewing and p.plannerId is not null")
    int agreeIfReviewing(@Param("planId") Long planId, @Param("userId") Long userId,
            @Param("reviewing") PlanStatus reviewing, @Param("agreed") PlanStatus agreed,
            @Param("now") LocalDateTime now);
}
