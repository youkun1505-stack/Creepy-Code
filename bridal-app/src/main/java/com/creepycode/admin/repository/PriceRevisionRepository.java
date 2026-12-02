package com.creepycode.admin.repository;

import org.springframework.stereotype.Repository;

import com.creepycode.plan.entity.PlanStatus;

import jakarta.persistence.EntityManager;

/**
 * 料金の改定（基本価格の変更）が、どの未合意プランに影響するかを数える（基本設計書 5-3・6-12）。
 * PLAN_OPTIONS の Entity はまだ無いので、ネイティブ SQL で数える。テーブルは変えない。
 */
@Repository
public class PriceRevisionRepository {

    /**
     * 影響を受ける未合意プランの数。
     * 同じアイテムが同じプランに複数行あっても1件と数える（DISTINCT）。
     * 合意済み（AGREED）のプランは数えない（基本設計書 6-4）。
     * 単価（UNIT_PRICE）が新しい基本価格と同じ行は、改定の影響を受けないので数えない。
     */
    private static final String COUNT_AFFECTED_UNAGREED_PLANS_SQL = """
            SELECT COUNT(DISTINCT po.plan_id)
              FROM plan_options po
              JOIN plans p ON p.plan_id = po.plan_id
             WHERE po.item_id = :itemId
               AND po.unit_price <> :newBasePrice
               AND p.status <> :agreedStatus
            """;

    private final EntityManager entityManager;

    public PriceRevisionRepository(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    /**
     * 料金アイテムの基本価格を newBasePrice に変えたとき、影響を受ける未合意プランの件数を返す。
     * DB は書き換えない（UNIT_PRICE の書き換えは P-13 の範囲）。
     */
    public long countAffectedUnagreedPlans(Long itemId, int newBasePrice) {
        Number count = (Number) entityManager.createNativeQuery(COUNT_AFFECTED_UNAGREED_PLANS_SQL)
                .setParameter("itemId", itemId)
                .setParameter("newBasePrice", newBasePrice)
                .setParameter("agreedStatus", PlanStatus.AGREED.name())
                .getSingleResult();
        return count.longValue();
    }
}
