package com.creepycode.admin.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;

/**
 * 料金ダッシュボード（P-24）の追加・変更の入力の決まり（AdminPriceForm）のテスト。
 * 文字数の上限は DB の PRICE_MASTER に合わせる。基本価格は 0 以上の数だけを通す。
 */
class AdminPriceFormTest {

    private static Validator validator;

    @BeforeAll
    static void 検査の部品を用意する() {
        validator = Validation.buildDefaultValidatorFactory().getValidator();
    }

    @Test
    void 正しい入力は_誤りなし() {
        assertThat(check(form("テスト用の衣装", "衣装", 150000, "説明のテスト文"))).isEmpty();
    }

    @Test
    void 基本価格0円は_通す() {
        assertThat(check(form("テスト用の衣装", "衣装", 0, null))).isEmpty();
    }

    @Test
    void アイテム名とカテゴリが空や空白だけのときは_誤り() {
        assertThat(check(form("", "衣装", 150000, null))).isNotEmpty();
        assertThat(check(form("   ", "衣装", 150000, null))).isNotEmpty();
        assertThat(check(form("　", "衣装", 150000, null))).isNotEmpty();
        assertThat(check(form("テスト用の衣装", "", 150000, null))).isNotEmpty();
        assertThat(check(form("テスト用の衣装", "　", 150000, null))).isNotEmpty();
    }

    @Test
    void 基本価格が空や負の数のときは_誤り() {
        assertThat(check(form("テスト用の衣装", "衣装", null, null))).isNotEmpty();
        assertThat(check(form("テスト用の衣装", "衣装", -1, null))).isNotEmpty();
    }

    @Test
    void 文字数の上限を超えると_誤り() {
        assertThat(check(form("あ".repeat(200), "衣装", 1, null))).isEmpty();
        assertThat(check(form("あ".repeat(201), "衣装", 1, null))).isNotEmpty();
        assertThat(check(form("テスト用の衣装", "い".repeat(100), 1, null))).isEmpty();
        assertThat(check(form("テスト用の衣装", "い".repeat(101), 1, null))).isNotEmpty();
        assertThat(check(form("テスト用の衣装", "衣装", 1, "う".repeat(500)))).isEmpty();
        assertThat(check(form("テスト用の衣装", "衣装", 1, "う".repeat(501)))).isNotEmpty();
    }

    private AdminPriceForm form(String name, String category, Integer basePrice, String description) {
        AdminPriceForm form = new AdminPriceForm();
        form.setItemName(name);
        form.setCategory(category);
        form.setBasePrice(basePrice);
        form.setVariable(false);
        form.setDescription(description);
        return form;
    }

    private Set<ConstraintViolation<AdminPriceForm>> check(AdminPriceForm form) {
        return validator.validate(form);
    }
}
