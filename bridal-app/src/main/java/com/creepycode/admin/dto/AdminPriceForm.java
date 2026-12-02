package com.creepycode.admin.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 料金ダッシュボード（P-24）の追加・変更の入力内容。
 * 文字数の上限は DB の PRICE_MASTER（ITEM_NAME 200文字、CATEGORY 100文字、DESCRIPTION 500文字）に合わせている。
 */
public class AdminPriceForm {

    @NotBlank(message = "アイテム名を入力してください")
    @Size(max = 200, message = "アイテム名は200文字以内で入力してください")
    // @NotBlank は全角の空白を空白とみなさないので、全角の空白だけの名前をここで弾く
    // （半角の空白だけ・未入力は @NotBlank に任せ、同じメッセージが2つ並ばないようにしている）
    @Pattern(regexp = "^\\s*$|.*[^\\s\\u3000].*", message = "アイテム名を入力してください")
    private String itemName;

    @NotBlank(message = "カテゴリを入力してください")
    @Size(max = 100, message = "カテゴリは100文字以内で入力してください")
    @Pattern(regexp = "^\\s*$|.*[^\\s\\u3000].*", message = "カテゴリを入力してください")
    private String category;

    // 0 円は許す。負の数と未入力は保存しない。上限は 99,999,999 円（極端に大きい値を保存しないため）
    @NotNull(message = "基本価格を入力してください")
    @Min(value = 0, message = "基本価格は0以上の数で入力してください")
    @Max(value = 99999999, message = "基本価格は99,999,999円以下で入力してください")
    private Integer basePrice;

    // true = 変動（人数などで金額が変わる）、false = 固定
    private boolean variable;

    @Size(max = 500, message = "説明は500文字以内で入力してください")
    private String description;

    public String getItemName() {
        return itemName;
    }

    public void setItemName(String itemName) {
        this.itemName = itemName;
    }

    public String getCategory() {
        return category;
    }

    public void setCategory(String category) {
        this.category = category;
    }

    public Integer getBasePrice() {
        return basePrice;
    }

    public void setBasePrice(Integer basePrice) {
        this.basePrice = basePrice;
    }

    public boolean isVariable() {
        return variable;
    }

    public void setVariable(boolean variable) {
        this.variable = variable;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }
}
