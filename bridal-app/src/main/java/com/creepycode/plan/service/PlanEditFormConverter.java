package com.creepycode.plan.service;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;

import com.creepycode.plan.dto.PlanEditForm;
import com.creepycode.plan.dto.PlanEditForm.ItemRow;
import com.creepycode.plan.dto.PlanEditForm.PointRow;
import com.creepycode.plan.dto.PlanEditInput;
import com.creepycode.plan.dto.PlanEditView;

/**
 * P-16 の編集画面の入力欄と、保存する JSON（PlanEditInput）を行き来させる。
 * 保存されている JSON は PlanDraftJson で読んで入力欄に入れ、入力欄の値は PlanDraftJson で書いた形の JSON にする。
 * そのため、画面から保存した JSON も、お客様の画面・見る画面がそのまま読める形になる。
 * 入力の誤りは、どの欄かが分かる文を付けた PlanEditException で返す（何も保存しない）。
 */
@Component
public class PlanEditFormConverter {

    /** 削ってもよい部分などの入力欄の最低の行数。保存されている件数がこれより多ければ、その件数にする。 */
    static final int MIN_ROWS = 3;

    private final PlanDraftJson draftJson;

    public PlanEditFormConverter(PlanDraftJson draftJson) {
        this.draftJson = draftJson;
    }

    /**
     * 保存されている中身を入力欄の入れ物にする。読めない JSON は空の欄にし、読めなかったことを flag で知らせる。
     * 大枠は11項目を PlanItem の順に並べる。要点は保存されている件数と MIN_ROWS の大きいほうの行数にする。
     */
    public PlanEditForm toForm(PlanEditView view) {
        PlanEditForm form = new PlanEditForm();
        form.setPlannerPlan(nullToEmpty(view.plannerPlan()));

        String draftText = nullToEmpty(view.aiDraft());
        PlanDraft draft = tryReadDraft(draftText);
        form.setDraftUnreadable(draft == null && !draftText.isBlank());
        Map<PlanItem, PlanDraft.Item> byItem = new EnumMap<>(PlanItem.class);
        if (draft != null) {
            for (PlanDraft.Item found : draft.items()) {
                byItem.put(found.item(), found);
            }
        }
        List<ItemRow> rows = new ArrayList<>();
        for (PlanItem item : PlanItem.values()) {
            ItemRow row = new ItemRow();
            PlanDraft.Item found = byItem.get(item);
            if (found != null) {
                row.setProposal(found.proposal());
                row.setReason(found.reason());
            }
            rows.add(row);
        }
        form.setItems(rows);

        String valuesText = nullToEmpty(view.valueSummary());
        ValueSummary values = tryReadValues(valuesText);
        form.setValuesUnreadable(values == null && !valuesText.isBlank());
        if (values == null) {
            form.setImportant(pointRows(List.of()));
            form.setRemovable(pointRows(List.of()));
            form.setRemovalOrder(orderRows(List.of()));
        } else {
            form.setImportant(pointRows(values.important()));
            form.setRemovable(pointRows(values.removable()));
            form.setRemovalOrder(orderRows(values.removalOrder()));
        }
        return withItemNames(form);
    }

    /**
     * 入力欄の値を、保存する JSON（PlanEditInput）にする。入力の誤りは PlanEditException（どの欄かを文に入れる）。
     * 大枠の項目の key は送られてきた値を使わず、PlanItem の並びの順で決める。行の数が11でなければ誤り。
     * 項目と理由が両方空の要点の行は捨てる。前後の空白は取る。
     */
    public PlanEditInput toInput(PlanEditForm form) {
        String aiDraft = draftJson.toDraftJson(new PlanDraft(draftItems(form.getItems())));
        String valueSummary = draftJson.toValuesJson(new ValueSummary(
                points(form.getImportant(), "大事にしていること", true),
                points(form.getRemovable(), "削ってもよい部分", false),
                removalOrder(form.getRemovalOrder())));
        return new PlanEditInput(aiDraft, valueSummary, nullToEmpty(form.getPlannerPlan()));
    }

    /**
     * 誤りになった入力欄を画面に戻すための入れ物にする。大枠の11行は key と label（画面に出す名前）を付け直し、
     * 行の数を11に合わせる。入力した文字はそのまま残す。
     */
    public PlanEditForm withItemNames(PlanEditForm form) {
        List<ItemRow> posted = form.getItems() == null ? List.of() : form.getItems();
        PlanItem[] all = PlanItem.values();
        List<ItemRow> rows = new ArrayList<>();
        for (int i = 0; i < all.length; i++) {
            ItemRow row = i < posted.size() && posted.get(i) != null ? posted.get(i) : new ItemRow();
            row.setKey(all[i].getKey());
            row.setLabel(all[i].getLabel());
            rows.add(row);
        }
        form.setItems(rows);
        return form;
    }

    private List<PlanDraft.Item> draftItems(List<ItemRow> rows) {
        PlanItem[] all = PlanItem.values();
        if (rows == null || rows.size() != all.length) {
            throw new PlanEditException("プランの大枠の欄が正しく届きませんでした。画面を開き直して入力してください");
        }
        List<PlanDraft.Item> items = new ArrayList<>();
        for (int i = 0; i < all.length; i++) {
            PlanItem item = all[i];
            ItemRow row = rows.get(i);
            String proposal = row == null ? "" : clean(row.getProposal());
            String reason = row == null ? "" : clean(row.getReason());
            if (proposal.isEmpty()) {
                throw new PlanEditException(item.getLabel() + "の提案を入力してください");
            }
            if (reason.isEmpty()) {
                throw new PlanEditException(item.getLabel() + "の理由を入力してください");
            }
            items.add(new PlanDraft.Item(item, proposal, reason));
        }
        return items;
    }

    /** 項目と理由の行を読む。両方空の行は捨て、項目だけ空の行は誤りにする。required のとき1件以上必要。 */
    private List<ValueSummary.Point> points(List<PointRow> rows, String title, boolean required) {
        List<ValueSummary.Point> points = new ArrayList<>();
        if (rows != null) {
            for (int i = 0; i < rows.size(); i++) {
                PointRow row = rows.get(i);
                String item = row == null ? "" : clean(row.getItem());
                String reason = row == null ? "" : clean(row.getReason());
                if (item.isEmpty() && reason.isEmpty()) {
                    continue;
                }
                if (item.isEmpty()) {
                    throw new PlanEditException(title + "の" + (i + 1) + "行目：項目を入力してください");
                }
                points.add(new ValueSummary.Point(item, reason));
            }
        }
        if (required && points.isEmpty()) {
            throw new PlanEditException("大事にしていることを1件以上入力してください");
        }
        return points;
    }

    /** 削ってよい順を読む。1行1項目で、空の行は捨てる。並びの順がそのまま順番になる。 */
    private List<String> removalOrder(List<String> rows) {
        List<String> order = new ArrayList<>();
        if (rows != null) {
            for (String row : rows) {
                String text = clean(row);
                if (!text.isEmpty()) {
                    order.add(text);
                }
            }
        }
        return order;
    }

    private List<PointRow> pointRows(List<ValueSummary.Point> points) {
        List<PointRow> rows = new ArrayList<>();
        for (ValueSummary.Point point : points) {
            PointRow row = new PointRow();
            row.setItem(point.item());
            row.setReason(point.reason());
            rows.add(row);
        }
        while (rows.size() < MIN_ROWS) {
            rows.add(new PointRow());
        }
        return rows;
    }

    /** 削ってよい順の入力行を作る。保存されている件数と MIN_ROWS の大きいほうの行数にし、足りない行は空の文字にする。 */
    private static List<String> orderRows(List<String> saved) {
        List<String> rows = new ArrayList<>(saved);
        while (rows.size() < MIN_ROWS) {
            rows.add("");
        }
        return rows;
    }

    private PlanDraft tryReadDraft(String text) {
        if (text.isBlank()) {
            return null;
        }
        try {
            return draftJson.readDraft(text);
        } catch (PlanDraftFormatException e) {
            return null;
        }
    }

    private ValueSummary tryReadValues(String text) {
        if (text.isBlank()) {
            return null;
        }
        try {
            return draftJson.readValues(text);
        } catch (PlanDraftFormatException e) {
            return null;
        }
    }

    private static String clean(String value) {
        return value == null ? "" : value.strip();
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}
