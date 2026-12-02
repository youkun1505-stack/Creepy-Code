package com.creepycode.admin.service;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.creepycode.admin.dto.AdminPriceRow;
import com.creepycode.plan.entity.PriceMaster;
import com.creepycode.plan.repository.PriceMasterRepository;

/**
 * 料金ダッシュボード（P-24）の料金マスタの一覧を作る。
 * 削除されていないアイテムだけを、アイテムID順で取り出す（論理削除の行は出さない）。
 */
@Service
public class AdminPriceService {

    private static final String FEE_VARIABLE = "変動";
    private static final String FEE_FIXED = "固定";

    private final PriceMasterRepository priceMasterRepository;

    public AdminPriceService(PriceMasterRepository priceMasterRepository) {
        this.priceMasterRepository = priceMasterRepository;
    }

    /** 削除されていない料金アイテムを、アイテムID順の一覧にして返す。 */
    @Transactional(readOnly = true)
    public List<AdminPriceRow> listActivePrices() {
        return priceMasterRepository.findAllByDeletedAtIsNullOrderByItemIdAsc().stream()
                .map(this::toRow)
                .toList();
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
