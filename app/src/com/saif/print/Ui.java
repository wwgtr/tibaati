package com.saif.print;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import com.example.liquidglass.LiquidGlassButton;
import com.example.liquidglass.LiquidGlassView;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

/** The look of the app: one place for sizes, colours, cards, glass and sheets. */
final class Ui {
    static final int TEXT = Color.WHITE, DIM = 0xB3FFFFFF, ACCENT = 0xFF4C8DFF;

    private final Activity a;
    private final View backdrop;

    Ui(Activity activity, View backdrop) {
        this.a = activity;
        this.backdrop = backdrop;
    }

    int dp(float v) {
        return Math.round(v * a.getResources().getDisplayMetrics().density);
    }

    static LinearLayout.LayoutParams full(int top) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = top;
        return p;
    }

    GradientDrawable round(int color, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radius));
        return d;
    }

    LinearLayout column() {
        LinearLayout l = new LinearLayout(a);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    LinearLayout row() {
        LinearLayout l = new LinearLayout(a);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    TextView text(LinearLayout parent, CharSequence s, float sp, int color) {
        TextView t = new TextView(a);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        parent.addView(t, full(0));
        return t;
    }

    void title(LinearLayout page, String title, String subtitle) {
        text(page, title, 30, TEXT).setTypeface(Typeface.DEFAULT_BOLD);
        text(page, subtitle, 14, DIM);
    }

    void section(LinearLayout page, String s) {
        TextView t = text(page, s, 15, DIM);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(dp(4), dp(22), dp(4), dp(8));
    }

    /** A translucent panel for rows of settings; glass is kept for what is pressed. */
    LinearLayout card(LinearLayout page) {
        LinearLayout c = column();
        c.setBackground(round(0x24FFFFFF, 22));
        c.setPadding(dp(16), dp(10), dp(16), dp(10));
        page.addView(c, full(dp(10)));
        return c;
    }

    private void glassify(LiquidGlassView g, int radius) {
        g.setBackdropSource(backdrop);
        g.setCornerRadius(dp(radius));
        g.setBevelWidth(dp(16));
        g.setRefractionHeight(dp(10));
        g.setClickable(true);
    }

    LiquidGlassButton button(String label, boolean primary, View.OnClickListener click) {
        LiquidGlassButton b = new LiquidGlassButton(a);
        glassify(b, 28);
        b.setText(label);
        b.setTextSize(primary ? 18f : 15f);
        b.setTextColor(TEXT);
        if (primary) b.setGlassTint(ACCENT, 0.55f);
        b.setOnClickListener(click);
        return b;
    }

    /** A big glass square: an icon, what it does and a few words more. */
    private View tile(int icon, String label, String detail, View.OnClickListener click) {
        LiquidGlassView g = new LiquidGlassView(a);
        glassify(g, 26);
        LinearLayout in = column();
        in.setGravity(Gravity.CENTER);
        in.setPadding(dp(10), dp(18), dp(10), dp(16));
        ImageView i = new ImageView(a);
        i.setImageResource(icon);
        in.addView(i, new LinearLayout.LayoutParams(dp(34), dp(34)));
        TextView t = text(in, label, 16, TEXT);
        t.setGravity(Gravity.CENTER);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(0, dp(8), 0, 0);
        text(in, detail, 12, DIM).setGravity(Gravity.CENTER);
        g.addView(in, new android.widget.FrameLayout.LayoutParams(-1, -2));
        g.setContentDescription(label);
        g.setOnClickListener(click);
        return g;
    }

    static final class Tile {
        final int icon;
        final String label, detail;
        final View.OnClickListener click;

        Tile(int icon, String label, String detail, View.OnClickListener click) {
            this.icon = icon;
            this.label = label;
            this.detail = detail;
            this.click = click;
        }
    }

    /** Tiles two a row, the same size; an odd last one takes the whole row. */
    void grid(LinearLayout page, Tile... tiles) {
        for (int i = 0; i < tiles.length; i += 2) {
            LinearLayout r = row();
            r.setBaselineAligned(false);
            for (int k = i; k < Math.min(i + 2, tiles.length); k++) {
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(136), 1);
                p.setMargins(dp(6), 0, dp(6), 0);
                r.addView(tile(tiles[k].icon, tiles[k].label, tiles[k].detail, tiles[k].click), p);
            }
            page.addView(r, full(dp(12)));
        }
    }

    void toggle(LinearLayout card, String label, boolean on, Consumer<Boolean> changed) {
        Switch s = new Switch(a);
        s.setText(label);
        s.setTextColor(TEXT);
        s.setTextSize(15);
        s.setChecked(on);
        s.setPadding(0, dp(10), 0, dp(10));
        s.setOnCheckedChangeListener((v, value) -> changed.accept(value));
        card.addView(s, full(0));
    }

    EditText field(LinearLayout parent, String label, String value, int type) {
        text(parent, label, 13, DIM).setPadding(0, dp(10), 0, 0);
        EditText e = new EditText(a);
        e.setInputType(type);
        e.setText(value);
        e.setTextColor(TEXT);
        e.setHintTextColor(0x66FFFFFF);
        if ((type & InputType.TYPE_TEXT_FLAG_MULTI_LINE) != 0) e.setMinLines(3);
        parent.addView(e, full(0));
        return e;
    }

    /** A pressable line in a sheet. */
    TextView item(LinearLayout parent, CharSequence label, boolean primary, View.OnClickListener click) {
        TextView t = new TextView(a);
        t.setText(label);
        t.setTextSize(16);
        t.setTextColor(TEXT);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(14), dp(14), dp(14), dp(14));
        t.setBackground(round(primary ? ACCENT : 0x1FFFFFFF, 18));
        t.setClickable(true);
        t.setFocusable(true);
        t.setOnClickListener(click);
        parent.addView(t, full(dp(8)));
        return t;
    }

    /** A panel that rises from the bottom, in place of the system's dialogs. */
    Dialog sheet(String title, View content) {
        Dialog d = new Dialog(a);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = column();
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        box.setBackground(round(0xF21C1F3F, 30));
        box.setPadding(dp(20), dp(20), dp(20), dp(20));
        text(box, title, 20, TEXT).setTypeface(Typeface.DEFAULT_BOLD);
        ScrollView s = new ScrollView(a);
        s.addView(content);
        box.addView(s, new LinearLayout.LayoutParams(-1, 0, 1));
        // The list takes what it needs, and scrolls where the screen is shorter.
        ((LinearLayout.LayoutParams) s.getLayoutParams()).height = ViewGroup.LayoutParams.WRAP_CONTENT;
        d.setContentView(box);
        Window w = d.getWindow();
        w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        w.setGravity(Gravity.BOTTOM);
        w.setLayout(-1, -2);
        d.show();
        return d;
    }

    void choose(String title, List<String> names, IntConsumer picked) {
        LinearLayout list = column();
        final Dialog[] d = new Dialog[1];
        for (int i = 0; i < names.size(); i++) {
            final int index = i;
            item(list, names.get(i), false, v -> {
                d[0].dismiss();
                picked.accept(index);
            });
        }
        d[0] = sheet(title, list);
    }

    /** A form with one button that takes it. */
    void ask(String title, LinearLayout form, String ok, Runnable then) {
        final Dialog[] d = new Dialog[1];
        item(form, ok, true, v -> {
            d[0].dismiss();
            then.run();
        });
        d[0] = sheet(title, form);
    }
}
