package com.creepycode.admin.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;

/**
 * 料金改定の影響件数（PriceRevisionRepository）のテスト。DB には接続せず、EntityManager と Query は偽物にする。
 * ここで確かめるのは「どの SQL を・どの値で渡したか」と「返り値をそのまま返すこと」。
 * DB が実際に返す件数そのものは、このテストでは確かめていない。
 */
class PriceRevisionRepositoryTest {

    private final EntityManager entityManager = mock(EntityManager.class);
    private final Query query = mock(Query.class);
    private final PriceRevisionRepository repository = new PriceRevisionRepository(entityManager);

    @Test
    void 未合意で単価が新しい基本価格と違うプランを数える_SQLを渡している() {
        when(entityManager.createNativeQuery(anyString())).thenReturn(query);
        when(query.setParameter(anyString(), any())).thenReturn(query);
        when(query.getSingleResult()).thenReturn(3L);

        repository.countAffectedUnagreedPlans(1L, 160000);

        ArgumentCaptor<String> sqlCaptor = ArgumentCaptor.forClass(String.class);
        verify(entityManager).createNativeQuery(sqlCaptor.capture());
        String sql = sqlCaptor.getValue().replaceAll("\\s+", " ");

        assertThat(sql).contains("COUNT(DISTINCT po.plan_id)");
        assertThat(sql).contains("po.item_id = :itemId");
        assertThat(sql).contains("po.unit_price <> :newBasePrice");
        assertThat(sql).contains("p.status <> :agreedStatus");
    }

    @Test
    void 検索の値は_アイテム番号と新しい基本価格と合意済みの状態名で渡している() {
        when(entityManager.createNativeQuery(anyString())).thenReturn(query);
        when(query.setParameter(anyString(), any())).thenReturn(query);
        when(query.getSingleResult()).thenReturn(3L);

        repository.countAffectedUnagreedPlans(1L, 160000);

        verify(query).setParameter("itemId", 1L);
        verify(query).setParameter("newBasePrice", 160000);
        verify(query).setParameter("agreedStatus", "AGREED");
    }

    @Test
    void 数えた件数は_そのまま返す() {
        when(entityManager.createNativeQuery(anyString())).thenReturn(query);
        when(query.setParameter(anyString(), any())).thenReturn(query);
        when(query.getSingleResult()).thenReturn(3L);

        assertThat(repository.countAffectedUnagreedPlans(1L, 160000)).isEqualTo(3L);
    }
}
