package com.creepycode.admin.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.creepycode.admin.dto.PlanItemUsage;
import com.creepycode.plan.entity.PlanStatus;

import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;

/**
 * 料金アイテムを使っているプランの読み取り（AdminPlanOptionRepository）のテスト。
 * DB には接続せず、EntityManager と Query は偽物にする。ここで確かめるのは、SQL の形・渡す値・結果の詰め替え。
 * DB が実際に返す値そのものは、このテストでは確かめていない。
 */
class AdminPlanOptionRepositoryTest {

    private final EntityManager entityManager = mock(EntityManager.class);
    private final Query query = mock(Query.class);
    private final AdminPlanOptionRepository repository = new AdminPlanOptionRepository(entityManager);

    @Test
    void 件数は_アイテムごとに_同じプランを1件として_1回の問い合わせで数える() {
        when(entityManager.createNativeQuery(anyString())).thenReturn(query);
        when(query.getResultList()).thenReturn(List.of(new Object[] { 1L, 3L }, new Object[] { 2L, 1L }));

        var counts = repository.countPlansByItemId();

        ArgumentCaptor<String> sqlCaptor = ArgumentCaptor.forClass(String.class);
        verify(entityManager).createNativeQuery(sqlCaptor.capture());
        String sql = sqlCaptor.getValue().replaceAll("\\s+", " ");
        assertThat(sql).contains("COUNT(DISTINCT po.plan_id)");
        assertThat(sql).contains("GROUP BY po.item_id");
        assertThat(counts).containsEntry(1L, 3L).containsEntry(2L, 1L).hasSize(2);
    }

    @Test
    void 使っているプランは_アイテム番号で絞り_プランごとにまとめる問い合わせを渡す() {
        when(entityManager.createNativeQuery(anyString())).thenReturn(query);
        when(query.setParameter(anyString(), any())).thenReturn(query);
        when(query.getResultList()).thenReturn(List.of());

        repository.findPlanUsagesByItemId(1L);

        ArgumentCaptor<String> sqlCaptor = ArgumentCaptor.forClass(String.class);
        verify(entityManager).createNativeQuery(sqlCaptor.capture());
        String sql = sqlCaptor.getValue().replaceAll("\\s+", " ");
        assertThat(sql).contains("po.item_id = :itemId");
        assertThat(sql).contains("GROUP BY po.plan_id, p.user_id, p.status");
        assertThat(sql).contains("SUM(po.quantity)");
        assertThat(sql).contains("ARRAY_AGG(po.unit_price ORDER BY po.option_id DESC)");
        verify(query).setParameter("itemId", 1L);
    }

    @Test
    void 使っているプランの結果は_プランごとの行に詰め替える() {
        when(entityManager.createNativeQuery(anyString())).thenReturn(query);
        when(query.setParameter(anyString(), any())).thenReturn(query);
        Object[] first = { 10L, 1L, "AGREED", 2L, 150000 };
        Object[] second = { 11L, null, "CREATING", 1L, 140000 };
        when(query.getResultList()).thenReturn(List.of(first, second));

        List<PlanItemUsage> usages = repository.findPlanUsagesByItemId(1L);

        assertThat(usages).containsExactly(
                new PlanItemUsage(10L, 1L, PlanStatus.AGREED, 2L, 150000),
                new PlanItemUsage(11L, null, PlanStatus.CREATING, 1L, 140000));
    }
}
