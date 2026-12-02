package com.creepycode.admin.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.creepycode.admin.dto.AdminPriceRow;
import com.creepycode.admin.repository.PriceRevisionRepository;
import com.creepycode.plan.entity.PriceMaster;
import com.creepycode.plan.repository.PriceMasterRepository;

/**
 * 料金ダッシュボード（P-24）の一覧（AdminPriceService）のテスト。DB は使わず、Repository は偽物にする。
 */
class AdminPriceServiceTest {

    private final PriceMasterRepository priceMasterRepository = mock(PriceMasterRepository.class);
    private final PriceRevisionRepository priceRevisionRepository = mock(PriceRevisionRepository.class);
    private final AdminPriceService service = new AdminPriceService(priceMasterRepository, priceRevisionRepository);

    @Test
    void 削除されていないアイテムを_ID順の検索で取り出し_一覧の行に変える() {
        when(priceMasterRepository.findAllByDeletedAtIsNullOrderByItemIdAsc()).thenReturn(List.of(
                price(1L, "テスト用の衣装", "衣装", 150000, false, "説明のテスト文"),
                price(2L, "テスト用の会場", "会場", 80000, true, null)));

        List<AdminPriceRow> rows = service.listActivePrices();

        verify(priceMasterRepository).findAllByDeletedAtIsNullOrderByItemIdAsc();
        assertThat(rows).containsExactly(
                new AdminPriceRow(1L, "テスト用の衣装", "衣装", 150000, "固定", "説明のテスト文"),
                new AdminPriceRow(2L, "テスト用の会場", "会場", 80000, "変動", null));
    }

    @Test
    void 料金アイテムが無いときは_空の一覧を返す() {
        when(priceMasterRepository.findAllByDeletedAtIsNullOrderByItemIdAsc()).thenReturn(List.of());

        assertThat(service.listActivePrices()).isEmpty();
    }

    @Test
    void 影響を受ける未合意プランの件数は_Repositoryの数えた値をそのまま返す() {
        when(priceRevisionRepository.countAffectedUnagreedPlans(1L, 160000)).thenReturn(3L);

        assertThat(service.countAffectedPlans(1L, 160000)).isEqualTo(3L);
        verify(priceRevisionRepository).countAffectedUnagreedPlans(1L, 160000);
    }

    private PriceMaster price(Long id, String name, String category, int basePrice, boolean variable,
            String description) {
        PriceMaster price = new PriceMaster();
        price.setItemId(id);
        price.setItemName(name);
        price.setCategory(category);
        price.setBasePrice(basePrice);
        price.setVariable(variable);
        price.setDescription(description);
        price.setCreatedAt(LocalDateTime.of(2026, 12, 1, 10, 0));
        price.setUpdatedAt(LocalDateTime.of(2026, 12, 1, 10, 0));
        return price;
    }
}
