package com.creepycode.admin.repository;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Repository;

import com.creepycode.admin.dto.PlanItemUsage;
import com.creepycode.plan.entity.PlanStatus;

import jakarta.persistence.EntityManager;

/**
 * 料金アイテムがどのプランで使われているかを読む（P-24 の「使っているプラン」）。
 * PLAN_OPTIONS の Entity はまだ無いので、ネイティブ SQL で読む（PriceRevisionRepository と同じ書き方）。テーブルは変えない。
 * 読むだけで、保存・変更・削除はしない。
 */
@Repository
public class AdminPlanOptionRepository {

    /**
     * 料金アイテムごとに、使っているプランの数（同じプランは1件）を1回の問い合わせで数える。
     * 同じアイテムが同じプランに複数行あっても DISTINCT で1件と数える。
     */
    private static final String COUNT_PLANS_BY_ITEM_SQL = """
            SELECT po.item_id, COUNT(DISTINCT po.plan_id)
              FROM plan_options po
              JOIN plans p ON p.plan_id = po.plan_id
             GROUP BY po.item_id
            """;

    /**
     * 1つの料金アイテムを使っているプランを、プランごとに1行にまとめる。
     * 数量は、同じプランの同じアイテムの行の合計（SUM）。
     * 単価は、同じプランに同じアイテムの行が複数あって値が違うときは、一番新しく保存した行（OPTION_ID が最大）の単価を代表値にする。
     */
    private static final String FIND_PLAN_USAGES_BY_ITEM_SQL = """
            SELECT po.plan_id,
                   p.user_id,
                   p.status,
                   SUM(po.quantity),
                   (ARRAY_AGG(po.unit_price ORDER BY po.option_id DESC))[1]
              FROM plan_options po
              JOIN plans p ON p.plan_id = po.plan_id
             WHERE po.item_id = :itemId
             GROUP BY po.plan_id, p.user_id, p.status
             ORDER BY po.plan_id ASC
            """;

    private final EntityManager entityManager;

    public AdminPlanOptionRepository(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    /** 料金アイテムID → 使っているプランの数。使われていないアイテムは入らない（呼び出し側で 0 とみなす）。 */
    public Map<Long, Long> countPlansByItemId() {
        List<?> rows = entityManager.createNativeQuery(COUNT_PLANS_BY_ITEM_SQL).getResultList();
        Map<Long, Long> counts = new HashMap<>();
        for (Object row : rows) {
            Object[] cols = (Object[]) row;
            counts.put(toLong(cols[0]), toLong(cols[1]));
        }
        return counts;
    }

    /** 指定した料金アイテムを使っているプランを、プラン番号順に1プラン1行で返す。 */
    public List<PlanItemUsage> findPlanUsagesByItemId(Long itemId) {
        List<?> rows = entityManager.createNativeQuery(FIND_PLAN_USAGES_BY_ITEM_SQL)
                .setParameter("itemId", itemId)
                .getResultList();
        List<PlanItemUsage> usages = new ArrayList<>();
        for (Object row : rows) {
            Object[] cols = (Object[]) row;
            usages.add(new PlanItemUsage(
                    toLong(cols[0]),
                    cols[1] == null ? null : toLong(cols[1]),
                    PlanStatus.valueOf(String.valueOf(cols[2])),
                    toLong(cols[3]),
                    (int) toLong(cols[4])));
        }
        return usages;
    }

    /** DB の数値（BIGINT・INTEGER など）を long にする。 */
    private static long toLong(Object value) {
        return ((Number) value).longValue();
    }
}
