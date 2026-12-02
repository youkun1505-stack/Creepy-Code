package com.creepycode.admin.service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.creepycode.admin.dto.AdminPriceForm;
import com.creepycode.admin.dto.AdminPriceRow;
import com.creepycode.admin.repository.PriceRevisionRepository;
import com.creepycode.plan.entity.PriceMaster;
import com.creepycode.plan.repository.PriceMasterRepository;

/**
 * 料金ダッシュボード（P-24）の料金マスタの一覧・追加・変更を作る。
 * 削除されていないアイテムだけを、アイテムID順で取り出す（論理削除の行は出さない）。
 * 入力の誤りは Controller で止めてから呼ぶ前提。ここでは保存だけを行う。
 */
@Service
public class AdminPriceService {

    private static final String FEE_VARIABLE = "変動";
    private static final String FEE_FIXED = "固定";

    private final PriceMasterRepository priceMasterRepository;
    private final PriceRevisionRepository priceRevisionRepository;

    public AdminPriceService(PriceMasterRepository priceMasterRepository,
            PriceRevisionRepository priceRevisionRepository) {
        this.priceMasterRepository = priceMasterRepository;
        this.priceRevisionRepository = priceRevisionRepository;
    }

    /**
     * 基本価格を newBasePrice に変えたとき、影響を受ける未合意プランの件数を返す（基本設計書 5-3・6-12）。
     * 保存はしない。件数を出すかどうかは Controller が、基本価格が実際に変わったかで決める。
     */
    @Transactional(readOnly = true)
    public long countAffectedPlans(Long itemId, int newBasePrice) {
        return priceRevisionRepository.countAffectedUnagreedPlans(itemId, newBasePrice);
    }

    /** 削除されていない料金アイテムを、アイテムID順の一覧にして返す。 */
    @Transactional(readOnly = true)
    public List<AdminPriceRow> listActivePrices() {
        return priceMasterRepository.findAllByDeletedAtIsNullOrderByItemIdAsc().stream()
                .map(this::toRow)
                .toList();
    }

    /** 変更画面に入れる値を、削除されていないアイテムから取り出す。無い・削除済みのときは空を返す。 */
    @Transactional(readOnly = true)
    public Optional<AdminPriceForm> findActiveForEdit(Long itemId) {
        return priceMasterRepository.findByItemIdAndDeletedAtIsNull(itemId).map(this::toForm);
    }

    /** 料金アイテムを新しく追加する。作成日時と更新日時を、今の時刻で入れる（DB に既定値が無いため）。 */
    @Transactional
    public void create(AdminPriceForm form) {
        LocalDateTime now = LocalDateTime.now();
        PriceMaster price = new PriceMaster();
        price.setCreatedAt(now);
        applyForm(price, form, now);
        priceMasterRepository.save(price);
    }

    /**
     * 既存の料金アイテムを変更する。更新日時を今の時刻にする。
     * 削除済み・存在しないIDのときは何も保存せず false を返す。
     */
    @Transactional
    public boolean update(Long itemId, AdminPriceForm form) {
        Optional<PriceMaster> found = priceMasterRepository.findByItemIdAndDeletedAtIsNull(itemId);
        if (found.isEmpty()) {
            return false;
        }
        PriceMaster price = found.get();
        applyForm(price, form, LocalDateTime.now());
        priceMasterRepository.save(price);
        return true;
    }

    /**
     * 料金アイテムを論理削除する（DELETED_AT に今の時刻を入れ、行は消さない）。更新日時も今の時刻にする。
     * 削除済み・存在しないIDのときは何も変えず false を返す。
     */
    @Transactional
    public boolean delete(Long itemId) {
        Optional<PriceMaster> found = priceMasterRepository.findByItemIdAndDeletedAtIsNull(itemId);
        if (found.isEmpty()) {
            return false;
        }
        PriceMaster price = found.get();
        LocalDateTime now = LocalDateTime.now();
        price.setDeletedAt(now);
        price.setUpdatedAt(now);
        priceMasterRepository.save(price);
        return true;
    }

    /** 入力の内容を料金マスタの1件に入れる。説明が空のときは NULL にする。 */
    private void applyForm(PriceMaster price, AdminPriceForm form, LocalDateTime now) {
        price.setItemName(form.getItemName());
        price.setCategory(form.getCategory());
        price.setBasePrice(form.getBasePrice());
        price.setVariable(form.isVariable());
        price.setDescription(form.getDescription() == null || form.getDescription().isEmpty()
                ? null
                : form.getDescription());
        price.setUpdatedAt(now);
    }

    /** 料金マスタの1件を、変更画面の入力の形に変える。 */
    private AdminPriceForm toForm(PriceMaster price) {
        AdminPriceForm form = new AdminPriceForm();
        form.setItemName(price.getItemName());
        form.setCategory(price.getCategory());
        form.setBasePrice(price.getBasePrice());
        form.setVariable(price.isVariable());
        form.setDescription(price.getDescription());
        return form;
    }

    /** 料金マスタの1件を、画面に出す1行に変える。固定／変動は Entity の判定を使い、文字にする。 */
    private AdminPriceRow toRow(PriceMaster price) {
        return new AdminPriceRow(
                price.getItemId(),
                price.getItemName(),
                price.getCategory(),
                price.getBasePrice(),
                price.isVariable() ? FEE_VARIABLE : FEE_FIXED,
                price.getDescription());
    }
}
