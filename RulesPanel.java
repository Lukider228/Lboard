package dev.lukider.lboard;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

/**
 * Быстрые вставки прямо на странице настроек (раньше отдельным окном за кнопкой "Список вставок"): добавить,
 * изменить нажатием, включить, удалить со второго нажатия. Список из rules.txt, файл хранится построчно,
 * поэтому комментарии в нём при правке отсюда не теряются.
 */
final class RulesPanel {

    private static final int RED = 0xFFFF6B7A;
    private final Context ctx;
    private final float dp;
    private LinearLayout list;
    private TextView warn, addButton, cancel;
    private EditText trigger, body;
    private List<Rules.Item> items;
    private Rules.Item editing;

    RulesPanel(Context ctx) {
        this.ctx = ctx;
        dp = ctx.getResources().getDisplayMetrics().density;
        Look.initRules(ctx);
    }

    /** Поле добавления, предупреждения о конфликтах и список: в колонку страницы. */
    void build(LinearLayout col) {
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(px(14), px(14), px(14), px(14));
        card.setBackground(box(Brand.CARD_HI, Brand.LINE, 16));
        trigger = field("Сокращение");
        trigger.setSingleLine();
        card.addView(trigger, margins(0, 0, 0, 8));
        body = field("Замена");
        card.addView(body, margins(0, 0, 0, 6));
        TextView caret = text("Знак | в замене ставит курсор", 12, Brand.MUTED, false);
        caret.setPadding(px(4), 0, 0, 0);
        card.addView(caret, margins(0, 0, 0, 12));
        LinearLayout buttons = new LinearLayout(ctx);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        addButton = text("Добавить", 16, Brand.BG, true);
        addButton.setGravity(Gravity.CENTER);
        addButton.setPadding(px(10), px(12), px(10), px(12));
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[] { Brand.GOLD_HI, Brand.GOLD_LO });
        g.setCornerRadius(14 * dp);
        addButton.setBackground(g);
        addButton.setOnClickListener(v -> save());
        Ui.pressable(addButton);
        buttons.addView(addButton, new LinearLayout.LayoutParams(0, -2, 1f));
        cancel = text("Отмена", 15, Brand.TEXT, false);
        cancel.setGravity(Gravity.CENTER);
        cancel.setPadding(px(18), px(12), px(18), px(12));
        cancel.setBackground(box(Brand.CARD, Brand.LINE, 14));
        cancel.setOnClickListener(v -> stopEditing());
        Ui.pressable(cancel);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-2, -2);
        cp.setMargins(px(8), 0, 0, 0);
        buttons.addView(cancel, cp);
        card.addView(buttons);
        col.addView(card, margins(0, 0, 0, 12));

        warn = text("", 13, 0xFFFFC46B, false);
        warn.setPadding(px(14), px(10), px(14), px(10));
        warn.setBackground(box(0xFF241E12, 0xFF5A4A26, 12));
        col.addView(warn, margins(0, 0, 0, 12));

        list = new LinearLayout(ctx);
        list.setOrientation(LinearLayout.VERTICAL);
        col.addView(list);

        stopEditing();
        reload();
    }

    private void reload() {
        items = Rules.load();
        list.removeAllViews();
        for (final Rules.Item it : items) if (it.isRule) list.addView(row(it), margins(0, 0, 0, 8));
        warnUpdate();
        for (int i = 0; i < list.getChildCount(); i++) Ui.rise(list.getChildAt(i), 30L * Math.min(i, 10), dp);
    }

    private void warnUpdate() {
        List<String> c = conflicts(items);
        warn.setVisibility(c.isEmpty() ? View.GONE : View.VISIBLE);
        warn.setText(TextUtils.join("\n", c));
    }

    /** Повторы и перекрытия, с учётом того, что сокращение из букв срабатывает только целым словом. */
    static List<String> conflicts(List<Rules.Item> items) {
        List<String> out = new java.util.ArrayList<String>();
        List<Rules.Item> on = new java.util.ArrayList<Rules.Item>();
        for (Rules.Item it : items) if (it.isRule && it.on) on.add(it);
        for (int i = 0; i < on.size(); i++) {
            for (int j = i + 1; j < on.size(); j++) {
                String a = on.get(i).trigger, b = on.get(j).trigger;
                if (a.equals(b)) { out.add("\"" + a + "\" задано дважды, сработает одно"); continue; }
                String shortT = a.length() < b.length() ? a : b, longT = a.length() < b.length() ? b : a;
                if (!longT.endsWith(shortT)) continue;
                char before = longT.charAt(longT.length() - shortT.length() - 1);
                boolean wordLike = Character.isLetterOrDigit(shortT.charAt(0));
                if (!wordLike || !Character.isLetterOrDigit(before)) out.add("\"" + shortT + "\" не сработает в конце \"" + longT + "\"");
            }
        }
        return out;
    }

    private View row(final Rules.Item it) {
        LinearLayout r = new LinearLayout(ctx);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(px(14), px(10), px(8), px(10));
        r.setBackground(box(Brand.CARD, Brand.LINE, 14));
        LinearLayout texts = new LinearLayout(ctx);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView t = text(it.trigger, 16, it.on ? Brand.TEXT : Brand.MUTED, true);
        texts.addView(t);
        TextView bd = text(it.body.replace("\n", " "), 13, Brand.MUTED, false);
        bd.setSingleLine();
        bd.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(bd);
        texts.setOnClickListener(v -> startEditing(it));
        r.addView(texts, new LinearLayout.LayoutParams(0, -2, 1f));
        final Ui.Toggle sw = new Ui.Toggle(ctx, it.on);
        sw.own = true;
        sw.setOnClickListener(v -> { sw.set(!sw.on); it.on = sw.on; Rules.save(items); t.setTextColor(it.on ? Brand.TEXT : Brand.MUTED); warnUpdate(); });
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(px(50), px(30));
        sp.setMargins(px(8), 0, px(4), 0);
        r.addView(sw, sp);
        final TextView del = text("✕", 18, Brand.MUTED, false);
        del.setGravity(Gravity.CENTER);
        del.setPadding(px(10), px(6), px(10), px(6));
        del.setOnClickListener(new View.OnClickListener() {
            boolean armed;
            final Runnable disarm = () -> { armed = false; del.setText("✕"); del.setTextColor(Brand.MUTED); };
            public void onClick(View v) {
                if (!armed) {                                  // первое нажатие только спрашивает
                    armed = true;
                    del.setText("Точно?");
                    del.setTextColor(RED);
                    del.postDelayed(disarm, 3000);
                    return;
                }
                items.remove(it);
                Rules.save(items);
                if (editing == it) stopEditing();
                // строка уезжает влево и тает, остальные остаются на местах
                r.animate().alpha(0f).translationX(-40 * dp).setDuration(220).setInterpolator(Ui.OUT)
                        .withEndAction(() -> { list.removeView(r); warnUpdate(); }).start();
            }
        });
        r.addView(del);
        return r;
    }

    private void startEditing(Rules.Item it) {
        editing = it;
        trigger.setText(it.trigger);
        body.setText(it.body);
        addButton.setText("Сохранить");
        cancel.setVisibility(View.VISIBLE);
    }

    private void stopEditing() {
        editing = null;
        trigger.setText("");
        body.setText("");
        addButton.setText("Добавить");
        cancel.setVisibility(View.GONE);
    }

    private void save() {
        String t = trigger.getText().toString().trim(), b = body.getText().toString();
        if (t.length() == 0 || t.contains("=") || b.length() == 0) return;
        b = b.replace("\n", " ").trim();
        if (editing != null) { editing.trigger = t; editing.body = b; }
        else {
            Rules.Item it = new Rules.Item();
            it.isRule = true;
            it.on = true;
            it.trigger = t;
            it.body = b;
            items.add(it);
        }
        Rules.save(items);
        stopEditing();
        reload();
    }

    // ── помощники ───────────────────────────────────────────────────────────

    private int px(float v) { return Math.round(v * dp); }

    private TextView text(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(ctx);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private EditText field(String hint) {
        EditText e = new EditText(ctx);
        e.setTextColor(Brand.TEXT);
        e.setHintTextColor(Brand.MUTED);
        e.setHint(hint);
        e.setBackground(box(Brand.CARD, Brand.LINE, 12));
        e.setPadding(px(12), px(11), px(12), px(11));
        return e;
    }

    private GradientDrawable box(int fill, int stroke, float radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(radius * dp);
        g.setStroke(px(1), stroke);
        return g;
    }

    private LinearLayout.LayoutParams margins(int l, int t, int r, int b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.setMargins(px(l), px(t), px(r), px(b));
        return p;
    }
}
