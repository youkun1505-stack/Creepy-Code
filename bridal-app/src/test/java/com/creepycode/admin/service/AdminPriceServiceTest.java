package com.creepycode.admin.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import com.creepycode.admin.dto.AdminPriceRow;
import com.creepycode.admin.dto.AdminPriceUsage;
import com.creepycode.admin.dto.PlanItemUsage;
import com.creepycode.admin.repository.AdminPlanOptionRepository;
import com.creepycode.admin.repository.PriceRevisionRepository;
import com.creepycode.auth.entity.User;
import com.creepycode.auth.entity.UserRole;
import com.creepycode.auth.repository.UserRepository;
import com.creepycode.plan.entity.PlanStatus;
import com.creepycode.plan.entity.PriceMaster;
import com.creepycode.plan.repository.PriceMasterRepository;

/**
 * 料金ダッシュボード（P-24）の一覧（AdminPriceService）と「使っているプラン」のテスト。DB は使わず、Repository は偽物にする。
 */
class AdminPriceServiceTest {

    private static final Long ITEM_ID = 1L;
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 1, 10, 0);

    private final PriceMasterRepository priceMasterRepository = mock(PriceMasterRepository.class);
    private final PriceRevisionRepository priceRevisionRepository = mock(PriceRevisionRepository.class);
    private final AdminPlanOptionRepository adminPlanOptionRepository = mock(AdminPlanOptionRepository.class);
    private final UserRepository userRepository = mock(UserRepository.class);
    private final AdminPriceService service = new AdminPriceService(priceMasterRepository, priceRevisionRepository,
            adminPlanOptionRepository, userRepository);

    @Test
    void 削除されていないアイテムを_ID順の検索で取り出し_一覧の行に変える() {
        when(priceMasterRepository.findAllByDeletedAtIsNullOrderByItemIdAsc()).thenReturn(List.of(
                price(1L, "テスト用の衣装", "衣装", 150000, false, "説明のテスト文"),
                price(2L, "テスト用の会場", "会場", 80000, true, null)));

        List<AdminPriceRow> rows = service.listActivePrices();

        verify(priceMasterRepository).findAllByDeletedAtIsNullOrderByItemIdAsc();
        assertThat(rows).containsExactly(
                new AdminPriceRow(1L, "テスト用の衣装", "衣装", 150000, "固定", "説明のテスト文", 0L),
                new AdminPriceRow(2L, "テスト用の会場", "会場", 80000, "変動", null, 0L));
    }

    @Test
    void 料金アイテムが無いときは_空の一覧を返す() {
        when(priceMasterRepository.findAllByDeletedAtIsNullOrderByItemIdAsc()).thenReturn(List.of());

        assertThat(service.listActivePrices()).isEmpty();
    }

    @Test
    void 使っているプランの件数は_プランの問い合わせを1回だけ行い_アイテムごとに入れる() {
        when(priceMasterRepository.findAllByDeletedAtIsNullOrderByItemIdAsc()).thenReturn(List.of(
                price(1L, "テスト用の衣装", "衣装", 150000, false, null),
                price(2L, "テスト用の会場", "会場", 80000, true, null)));
        when(adminPlanOptionRepository.countPlansByItemId()).thenReturn(Map.of(1L, 3L));

        List<AdminPriceRow> rows = service.listActivePrices();

        verify(adminPlanOptionRepository, org.mockito.Mockito.times(1)).countPlansByItemId();
        assertThat(rows.get(0).usedPlanCount()).isEqualTo(3L);
        assertThat(rows.get(1).usedPlanCount()).isZero();
    }

    @Test
    void 影響を受ける未合意プランの件数は_Repositoryの数えた値をそのまま返す() {
        when(priceRevisionRepository.countAffectedUnagreedPlans(1L, 160000)).thenReturn(3L);

        assertThat(service.countAffectedPlans(1L, 160000)).isEqualTo(3L);
        verify(priceRevisionRepository).countAffectedUnagreedPlans(1L, 160000);
    }

    @Test
    void 使っているプランは_プランごとに1行で_お客様名_状態_数量_保存単価_基本価格との差が入る() {
        when(priceMasterRepository.findByItemIdAndDeletedAtIsNull(ITEM_ID))
                .thenReturn(Optional.of(price(ITEM_ID, "テスト用の衣装", "衣装", 150000, false, null)));
        when(adminPlanOptionRepository.findPlanUsagesByItemId(ITEM_ID)).thenReturn(List.of(
                new PlanItemUsage(10L, 1L, PlanStatus.CUSTOMER_DRAFT_REVIEW, 2L, 150000),
                new PlanItemUsage(11L, 2L, PlanStatus.AGREED, 1L, 140000)));
        when(userRepository.findAllById(org.mockito.ArgumentMatchers.anyIterable())).thenReturn(List.of(
                user(1L, "テスト 顧客", null),
                user(2L, "テスト 顧客2", NOW)));

        AdminPriceUsage usage = service.findUsage(ITEM_ID).orElseThrow();

        assertThat(usage.itemName()).isEqualTo("テスト用の衣装");
        assertThat(usage.basePrice()).isEqualTo(150000);
        assertThat(usage.plans()).containsExactly(
                new AdminPriceUsage.PlanRow(10L, "テスト 顧客", "AI提案確認中", 2L, 150000, 0L, false),
                new AdminPriceUsage.PlanRow(11L, "テスト 顧客2（削除済み）", "合意済み", 1L, 140000, -10000L, true));
    }

    @Test
    void 見つからない人は_不明と出し_お客様が無いプランも_不明にする() {
        when(priceMasterRepository.findByItemIdAndDeletedAtIsNull(ITEM_ID))
                .thenReturn(Optional.of(price(ITEM_ID, "テスト用の衣装", "衣装", 150000, false, null)));
        when(adminPlanOptionRepository.findPlanUsagesByItemId(ITEM_ID)).thenReturn(List.of(
                new PlanItemUsage(10L, 99L, PlanStatus.CREATING, 1L, 150000),
                new PlanItemUsage(11L, null, PlanStatus.CREATING, 1L, 150000)));
        when(userRepository.findAllById(org.mockito.ArgumentMatchers.anyIterable())).thenReturn(List.of());

        AdminPriceUsage usage = service.findUsage(ITEM_ID).orElseThrow();

        assertThat(usage.plans()).extracting(AdminPriceUsage.PlanRow::customerName)
                .containsExactly("（不明）", "（不明）");
    }

    @Test
    void 使っているプランが無いときは_一覧が空になる() {
        when(priceMasterRepository.findByItemIdAndDeletedAtIsNull(ITEM_ID))
                .thenReturn(Optional.of(price(ITEM_ID, "テスト用の衣装", "衣装", 150000, false, null)));
        when(adminPlanOptionRepository.findPlanUsagesByItemId(ITEM_ID)).thenReturn(List.of());

        AdminPriceUsage usage = service.findUsage(ITEM_ID).orElseThrow();

        assertThat(usage.plans()).isEmpty();
        verify(userRepository, org.mockito.Mockito.never()).findAllById(org.mockito.ArgumentMatchers.anyIterable());
    }

    @Test
    void 無い_削除済みのアイテムは_空を返し_プランは読まない() {
        when(priceMasterRepository.findByItemIdAndDeletedAtIsNull(anyLong())).thenReturn(Optional.empty());

        assertThat(service.findUsage(ITEM_ID)).isEmpty();
        assertThat(service.findUsage(null)).isEmpty();
        verify(adminPlanOptionRepository, org.mockito.Mockito.never()).findPlanUsagesByItemId(anyLong());
    }

    private User user(Long userId, String name, java.time.LocalDateTime deletedAt) {
        User user = new User();
        ReflectionTestUtils.setField(user, "userId", userId);
        user.setName(name);
        user.setRole(UserRole.CUSTOMER);
        user.setDeletedAt(deletedAt);
        return user;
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
