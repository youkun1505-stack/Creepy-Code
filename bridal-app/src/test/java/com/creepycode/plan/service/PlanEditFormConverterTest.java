package com.creepycode.plan.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.creepycode.plan.dto.PlanEditForm;
import com.creepycode.plan.dto.PlanEditForm.ItemRow;
import com.creepycode.plan.dto.PlanEditForm.PointRow;
import com.creepycode.plan.dto.PlanEditInput;
import com.creepycode.plan.dto.PlanEditView;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * 編集画面の入力欄と保存する JSON の変換（PlanEditFormConverter）のテスト。
 * 保存する JSON は今までと同じ形で、PlanDraftJson の readDraft・readValues で読めることを確かめる。
 */
class PlanEditFormConverterTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final PlanDraftJson draftJson = new PlanDraftJson(objectMapper);
    private final PlanEditFormConverter converter = new PlanEditFormConverter(draftJson);

    @Test
    void 保存されている中身を入力欄に入れて_そのまま保存し直すと_同じJSONになる() {
        PlanEditView view = new PlanEditView(10L, true, draftJson.toDraftJson(draft()),
                draftJson.toValuesJson(values()), "詳細プラン");

        PlanEditInput input = converter.toInput(converter.toForm(view));

        assertThat(input.aiDraft()).isEqualTo(view.aiDraft());
        assertThat(input.valueSummary()).isEqualTo(view.valueSummary());
        assertThat(input.plannerPlan()).isEqualTo("詳細プラン");
    }

    @Test
    void 入力欄の11項目は_保存されている提案と理由を項目ごとに入れ_項目名を付ける() {
        PlanEditForm form = converter.toForm(new PlanEditView(10L, true, draftJson.toDraftJson(draft()),
                draftJson.toValuesJson(values()), ""));

        assertThat(form.getItems()).hasSize(PlanItem.values().length);
        ItemRow venue = form.getItems().get(2);
        assertThat(venue.getKey()).isEqualTo("venue");
        assertThat(venue.getLabel()).isEqualTo("会場");
        assertThat(venue.getProposal()).isEqualTo("venue の提案");
        assertThat(venue.getReason()).isEqualTo("venue の理由");
        assertThat(form.isDraftUnreadable()).isFalse();
        assertThat(form.isValuesUnreadable()).isFalse();
    }

    @Test
    void 保存されているJSONは_今までの形のキーと順番で組み立てる() {
        String json = converter.toInput(filledForm()).aiDraft();

        assertThat(json).startsWith("{\"items\":[{\"key\":\"concept\",\"proposal\":\"提案\",\"reason\":\"理由\"},");
        assertThat(draftJson.readDraft(json).items()).extracting(PlanDraft.Item::item)
                .containsExactly(PlanItem.values());
    }

    @Test
    void 組み立てたJSONは_readDraftとreadValuesで読める() {
        PlanEditInput input = converter.toInput(filledForm());

        assertThat(draftJson.readDraft(input.aiDraft()).items()).hasSize(PlanItem.values().length);
        ValueSummary values = draftJson.readValues(input.valueSummary());
        assertThat(values.important()).containsExactly(new ValueSummary.Point("写真", "思い出を残したい"));
        assertThat(values.removable()).containsExactly(new ValueSummary.Point("引出物", ""));
        assertThat(values.removalOrder()).containsExactly("引出物", "演出");
    }

    @Test
    void 大枠の項目のkeyは_送られてきた値を使わず_並びの順で決める() {
        PlanEditForm form = filledForm();
        form.getItems().get(0).setKey("venue");
        form.getItems().get(2).setKey("concept");

        String json = converter.toInput(form).aiDraft();

        assertThat(json).startsWith("{\"items\":[{\"key\":\"concept\"");
        assertThat(json).contains("{\"key\":\"venue\",\"proposal\":\"提案\"");
        assertThat(draftJson.readDraft(json).items()).extracting(PlanDraft.Item::item)
                .containsExactly(PlanItem.values());
    }

    @Test
    void 前後の空白は取って保存する() {
        PlanEditForm form = filledForm();
        form.getItems().get(0).setProposal("  前の空白と後ろの空白  ");
        form.getImportant().get(0).setItem(" 写真 ");

        PlanEditInput input = converter.toInput(form);

        assertThat(input.aiDraft()).contains("\"proposal\":\"前の空白と後ろの空白\"");
        assertThat(input.valueSummary()).contains("\"item\":\"写真\"");
    }

    @Test
    void 項目と理由が両方空の要点の行は捨てる() {
        PlanEditForm form = filledForm();
        form.getImportant().add(new PointRow());
        form.getRemovable().add(new PointRow());
        form.getRemovalOrder().add("  ");

        ValueSummary values = draftJson.readValues(converter.toInput(form).valueSummary());

        assertThat(values.important()).hasSize(1);
        assertThat(values.removable()).hasSize(1);
        assertThat(values.removalOrder()).containsExactly("引出物", "演出");
    }

    @Test
    void 保存されている件数が少ないときも_要点の欄は3行出す() {
        PlanEditForm form = converter.toForm(new PlanEditView(10L, true, draftJson.toDraftJson(draft()),
                draftJson.toValuesJson(values()), ""));

        assertThat(form.getImportant()).hasSize(3);
        assertThat(form.getRemovable()).hasSize(3);
        assertThat(form.getRemovalOrder()).hasSize(3);
        assertThat(form.getRemovalOrder().get(2)).isEmpty();
    }

    @Test
    void 保存されている件数が3より多いときは_その件数の行を出す() {
        ValueSummary many = new ValueSummary(List.of(new ValueSummary.Point("写真", "a")), List.of(),
                List.of("1", "2", "3", "4", "5"));

        PlanEditForm form = converter.toForm(new PlanEditView(10L, true, draftJson.toDraftJson(draft()),
                draftJson.toValuesJson(many), ""));

        assertThat(form.getImportant()).hasSize(3);
        assertThat(form.getRemovalOrder()).containsExactly("1", "2", "3", "4", "5");
    }

    @Test
    void 大枠が読めないときは_大枠の欄を空にして_読めなかったことを知らせる() {
        PlanEditForm form = converter.toForm(new PlanEditView(10L, true, "壊れた文字", "{}", ""));

        assertThat(form.isDraftUnreadable()).isTrue();
        assertThat(form.isValuesUnreadable()).isTrue();
        assertThat(form.getItems()).hasSize(PlanItem.values().length);
        assertThat(form.getItems()).allMatch(row -> row.getProposal().isEmpty() && row.getReason().isEmpty());
    }

    @Test
    void 要点だけ読めないときは_要点の欄だけ空にして知らせる() {
        PlanEditForm form = converter.toForm(new PlanEditView(10L, true, draftJson.toDraftJson(draft()),
                "読めない", ""));

        assertThat(form.isDraftUnreadable()).isFalse();
        assertThat(form.getItems().get(0).getProposal()).isEqualTo("concept の提案");
        assertThat(form.isValuesUnreadable()).isTrue();
        assertThat(form.getImportant()).hasSize(3);
    }

    @Test
    void 保存されていない大枠と要点は_読めないとは出さず_空の欄にする() {
        PlanEditForm form = converter.toForm(new PlanEditView(10L, true, null, null, null));

        assertThat(form.isDraftUnreadable()).isFalse();
        assertThat(form.isValuesUnreadable()).isFalse();
        assertThat(form.getPlannerPlan()).isEmpty();
    }

    @Test
    void 会場の提案が空なら_会場の提案を入力してくださいと出す() {
        PlanEditForm form = filledForm();
        form.getItems().get(2).setProposal("  ");

        assertThatThrownBy(() -> converter.toInput(form))
                .isInstanceOf(PlanEditException.class)
                .hasMessage("会場の提案を入力してください");
    }

    @Test
    void 理由が空なら_項目の理由を入力してくださいと出す() {
        PlanEditForm form = filledForm();
        form.getItems().get(0).setReason("");

        assertThatThrownBy(() -> converter.toInput(form))
                .isInstanceOf(PlanEditException.class)
                .hasMessage("コンセプトの理由を入力してください");
    }

    @Test
    void 大枠の行の数が11でなければ_誤りにする() {
        PlanEditForm form = filledForm();
        form.getItems().remove(10);

        assertThatThrownBy(() -> converter.toInput(form)).isInstanceOf(PlanEditException.class);
    }

    @Test
    void 大事にしていることが1件も無いと_1件以上入力してくださいと出す() {
        PlanEditForm form = filledForm();
        form.getImportant().clear();
        form.getImportant().add(new PointRow());

        assertThatThrownBy(() -> converter.toInput(form))
                .isInstanceOf(PlanEditException.class)
                .hasMessage("大事にしていることを1件以上入力してください");
    }

    @Test
    void 大事にしていることの行で_理由だけ入っていると_何行目かを付けて項目を入力してくださいと出す() {
        PlanEditForm form = filledForm();
        form.getImportant().add(new PointRow());
        PointRow reasonOnly = new PointRow();
        reasonOnly.setReason("理由だけ");
        form.getImportant().add(reasonOnly);

        assertThatThrownBy(() -> converter.toInput(form))
                .isInstanceOf(PlanEditException.class)
                .hasMessage("大事にしていることの3行目：項目を入力してください");
    }

    @Test
    void 削ってもよい部分の行で_理由だけ入っていると_何行目かを付けて項目を入力してくださいと出す() {
        PlanEditForm form = filledForm();
        PointRow reasonOnly = new PointRow();
        reasonOnly.setReason("理由だけ");
        form.getRemovable().add(reasonOnly);

        assertThatThrownBy(() -> converter.toInput(form))
                .isInstanceOf(PlanEditException.class)
                .hasMessage("削ってもよい部分の2行目：項目を入力してください");
    }

    @Test
    void 削ってもよい部分は0件でも保存できる() {
        PlanEditForm form = filledForm();
        form.getRemovable().clear();

        ValueSummary values = draftJson.readValues(converter.toInput(form).valueSummary());

        assertThat(values.removable()).isEmpty();
    }

    @Test
    void 入力欄の見出し用の名前は_誤りになった欄を画面に戻すときに付け直す() {
        PlanEditForm form = new PlanEditForm();
        form.getItems().add(new ItemRow());

        PlanEditForm again = converter.withItemNames(form);

        assertThat(again.getItems()).hasSize(PlanItem.values().length);
        assertThat(again.getItems().get(0).getKey()).isEqualTo("concept");
        assertThat(again.getItems().get(0).getLabel()).isEqualTo("コンセプト");
        assertThat(again.getItems().get(10).getLabel()).isEqualTo("予算の配分の目安");
    }

    /** 11項目と要点を全部入れた入力欄（誤りの無い入力）。 */
    private static PlanEditForm filledForm() {
        PlanEditForm form = new PlanEditForm();
        List<ItemRow> items = new ArrayList<>();
        for (PlanItem item : PlanItem.values()) {
            ItemRow row = new ItemRow();
            row.setProposal("提案");
            row.setReason("理由");
            items.add(row);
        }
        form.setItems(items);
        PointRow important = new PointRow();
        important.setItem("写真");
        important.setReason("思い出を残したい");
        form.getImportant().add(important);
        PointRow removable = new PointRow();
        removable.setItem("引出物");
        form.getRemovable().add(removable);
        form.setRemovalOrder(new ArrayList<>(List.of("引出物", "演出")));
        form.setPlannerPlan("詳細");
        return form;
    }

    /** 11項目の大枠（テスト用。各項目は「key の提案」「key の理由」）。 */
    private static PlanDraft draft() {
        List<PlanDraft.Item> items = new ArrayList<>();
        for (PlanItem item : PlanItem.values()) {
            items.add(new PlanDraft.Item(item, item.getKey() + " の提案", item.getKey() + " の理由"));
        }
        return new PlanDraft(items);
    }

    /** 価値観の要点（テスト用）。 */
    private static ValueSummary values() {
        return new ValueSummary(List.of(new ValueSummary.Point("写真", "思い出を残したい")),
                List.of(new ValueSummary.Point("引出物", "")), List.of("引出物"));
    }
}
