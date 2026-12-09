package com.creepycode.admin.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.creepycode.admin.dto.AdminPriceForm;
import com.creepycode.admin.repository.AdminPlanOptionRepository;
import com.creepycode.admin.repository.PriceRevisionRepository;
import com.creepycode.auth.repository.UserRepository;
import com.creepycode.plan.entity.PriceMaster;
import com.creepycode.plan.repository.PriceMasterRepository;

/**
 * 料金ダッシュボード（P-24）の追加・変更（AdminPriceService）のテスト。DB は使わず、Repository は偽物にする。
 * 追加で作成日時・更新日時が入ること、変更で更新日時だけが新しくなること、
 * 削除済み・存在しないIDは保存しないことを確かめる。
 */
class AdminPriceFormServiceTest {

    private final PriceMasterRepository priceMasterRepository = mock(PriceMasterRepository.class);
    private final PriceRevisionRepository priceRevisionRepository = mock(PriceRevisionRepository.class);
    private final AdminPriceService service = new AdminPriceService(priceMasterRepository, priceRevisionRepository,
            mock(AdminPlanOptionRepository.class), mock(UserRepository.class));

    @Test
    void 追加すると_作成日時と更新日時が入って保存される() {
        LocalDateTime before = LocalDateTime.now();

        service.create(form("テスト用の衣装", "衣装", 150000, false, "説明のテスト文"));

        ArgumentCaptor<PriceMaster> captor = ArgumentCaptor.forClass(PriceMaster.class);
        verify(priceMasterRepository).save(captor.capture());
        PriceMaster saved = captor.getValue();
        assertThat(saved.getItemName()).isEqualTo("テスト用の衣装");
        assertThat(saved.getCategory()).isEqualTo("衣装");
        assertThat(saved.getBasePrice()).isEqualTo(150000);
        assertThat(saved.getIsVariable()).isEqualTo("N");
        assertThat(saved.getDescription()).isEqualTo("説明のテスト文");
        assertThat(saved.getCreatedAt()).isNotNull().isAfterOrEqualTo(before);
        assertThat(saved.getUpdatedAt()).isEqualTo(saved.getCreatedAt());
        assertThat(saved.getDeletedAt()).isNull();
    }

    @Test
    void 追加で_説明が空のときは_NULL_で保存する() {
        service.create(form("テスト用の会場", "会場", 80000, true, ""));

        ArgumentCaptor<PriceMaster> captor = ArgumentCaptor.forClass(PriceMaster.class);
        verify(priceMasterRepository).save(captor.capture());
        assertThat(captor.getValue().getDescription()).isNull();
        assertThat(captor.getValue().getIsVariable()).isEqualTo("Y");
    }

    @Test
    void 変更すると_更新日時だけが新しくなり_作成日時は変わらない() {
        LocalDateTime created = LocalDateTime.of(2026, 12, 1, 10, 0);
        PriceMaster existing = price(1L, created, created);
        when(priceMasterRepository.findByItemIdAndDeletedAtIsNull(1L)).thenReturn(Optional.of(existing));
        LocalDateTime before = LocalDateTime.now();

        boolean updated = service.update(1L, form("変更後の衣装", "衣装", 160000, true, null));

        assertThat(updated).isTrue();
        verify(priceMasterRepository).save(existing);
        assertThat(existing.getItemName()).isEqualTo("変更後の衣装");
        assertThat(existing.getBasePrice()).isEqualTo(160000);
        assertThat(existing.getIsVariable()).isEqualTo("Y");
        assertThat(existing.getDescription()).isNull();
        assertThat(existing.getCreatedAt()).isEqualTo(created);
        assertThat(existing.getUpdatedAt()).isAfterOrEqualTo(before).isAfter(created);
    }

    @Test
    void 削除済み_存在しないIDの変更は_保存せず_false_を返す() {
        when(priceMasterRepository.findByItemIdAndDeletedAtIsNull(99L)).thenReturn(Optional.empty());

        boolean updated = service.update(99L, form("テスト用の衣装", "衣装", 150000, false, null));

        assertThat(updated).isFalse();
        verify(priceMasterRepository, never()).save(any());
    }

    @Test
    void 削除すると_DELETED_AT_と更新日時が入り_行は消さずに保存する() {
        LocalDateTime created = LocalDateTime.of(2026, 12, 1, 10, 0);
        PriceMaster existing = price(1L, created, created);
        when(priceMasterRepository.findByItemIdAndDeletedAtIsNull(1L)).thenReturn(Optional.of(existing));
        LocalDateTime before = LocalDateTime.now();

        boolean deleted = service.delete(1L);

        assertThat(deleted).isTrue();
        verify(priceMasterRepository).save(existing);
        verify(priceMasterRepository, never()).delete(any());
        assertThat(existing.getDeletedAt()).isNotNull().isAfterOrEqualTo(before);
        assertThat(existing.getUpdatedAt()).isEqualTo(existing.getDeletedAt());
        assertThat(existing.getCreatedAt()).isEqualTo(created);
    }

    @Test
    void 削除済み_存在しないIDの削除は_何も保存せず_false_を返す() {
        when(priceMasterRepository.findByItemIdAndDeletedAtIsNull(99L)).thenReturn(Optional.empty());

        assertThat(service.delete(99L)).isFalse();
        verify(priceMasterRepository, never()).save(any());
        verify(priceMasterRepository, never()).delete(any());
    }

    @Test
    void 変更画面用の値は_削除されていないアイテムから取り出す() {
        LocalDateTime created = LocalDateTime.of(2026, 12, 1, 10, 0);
        when(priceMasterRepository.findByItemIdAndDeletedAtIsNull(1L))
                .thenReturn(Optional.of(price(1L, created, created)));

        Optional<AdminPriceForm> form = service.findActiveForEdit(1L);

        assertThat(form).isPresent();
        assertThat(form.get().getItemName()).isEqualTo("テスト用の衣装");
        assertThat(form.get().getBasePrice()).isEqualTo(150000);
        assertThat(form.get().isVariable()).isFalse();
    }

    @Test
    void 変更画面用の値は_削除済みなら空を返す() {
        when(priceMasterRepository.findByItemIdAndDeletedAtIsNull(99L)).thenReturn(Optional.empty());

        assertThat(service.findActiveForEdit(99L)).isEmpty();
    }

    private AdminPriceForm form(String name, String category, int basePrice, boolean variable,
            String description) {
        AdminPriceForm form = new AdminPriceForm();
        form.setItemName(name);
        form.setCategory(category);
        form.setBasePrice(basePrice);
        form.setVariable(variable);
        form.setDescription(description);
        return form;
    }

    private PriceMaster price(Long id, LocalDateTime createdAt, LocalDateTime updatedAt) {
        PriceMaster price = new PriceMaster();
        price.setItemId(id);
        price.setItemName("テスト用の衣装");
        price.setCategory("衣装");
        price.setBasePrice(150000);
        price.setVariable(false);
        price.setDescription("説明のテスト文");
        price.setCreatedAt(createdAt);
        price.setUpdatedAt(updatedAt);
        return price;
    }
}
