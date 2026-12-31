package in.rkm.obsidian;

import android.app.*;
import android.content.*;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.media.*;
import android.os.*;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;

abstract class Screen extends Activity {
  static final int WHITE = 0xfffafafa,
      GRAY = 0xffaeafb5,
      GREEN = 0xff38f56e,
      RED = 0xffff4e48,
      BLACK = Color.BLACK;
  static final int F = -1, W = -2;
  LinearLayout root;
  SharedPreferences prefs;
  ToneGenerator tone;

  protected void onCreate(Bundle b) {
    super.onCreate(b);
    prefs = getSharedPreferences("phone", 0);
    setContentView(R.layout.shell);
    root = findViewById(R.id.root);
    if (Build.VERSION.SDK_INT >= 35) {
      root.setOnApplyWindowInsetsListener(
          (v, i) -> {
            android.graphics.Insets s =
                i.getInsets(
                    WindowInsets.Type.systemBars()
                        | WindowInsets.Type.displayCutout()
                        | WindowInsets.Type.ime());
            v.setPadding(s.left, s.top, s.right, s.bottom);
            return WindowInsets.CONSUMED;
          });
    }
  }

  boolean allowed(String name) {
    return checkSelfPermission(name) == 0;
  }

  boolean opt(String k) {
    return prefs.getBoolean(k, !k.equals("sound") && !k.equals("buzz") && !k.equals("quietSpam"));
  }

  void toast(String s) {
    Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
  }

  void launch(Intent i) {
    try {
      startActivity(i);
    } catch (Exception e) {
      toast("No available app for this action");
    }
  }

  int dp(float n) {
    return n < 0 ? (int) n : Math.round(getResources().getDisplayMetrics().density * n);
  }

  LinearLayout box(boolean vertical) {
    LinearLayout l = new LinearLayout(this);
    l.setOrientation(vertical ? 1 : 0);
    l.setGravity(Gravity.CENTER_VERTICAL);
    return l;
  }

  <T extends View> T put(LinearLayout p, T v, int w, int h, float weight) {
    p.addView(v, new LinearLayout.LayoutParams(dp(w), dp(h), weight));
    return v;
  }

  <T extends View> T put(LinearLayout p, T v, int w, int h) {
    return put(p, v, w, h, 0);
  }

  void gap(LinearLayout p, int h) {
    put(p, new Space(this), F, h);
  }

  void spring(LinearLayout p) {
    put(p, new Space(this), 0, 0, 1);
  }

  void inset(View v, int x, int y) {
    v.setPadding(dp(x), dp(y), dp(x), dp(y));
  }

  TextView txt(String s, int sp, int c) {
    TextView t = new TextView(this);
    t.setText(s);
    t.setTextSize(sp);
    t.setTextColor(c);
    t.setGravity(Gravity.CENTER_VERTICAL);
    t.setIncludeFontPadding(false);
    return t;
  }

  TextView line(String s, int sp, int c) {
    TextView t = txt(s, sp, c);
    t.setMaxLines(1);
    t.setEllipsize(TextUtils.TruncateAt.END);
    return t;
  }

  TextView center(String s, int sp, int c) {
    TextView t = line(s, sp, c);
    t.setGravity(Gravity.CENTER);
    return t;
  }

  GradientDrawable border(int color, int radius) {
    GradientDrawable g = new GradientDrawable();
    g.setCornerRadius(dp(radius));
    g.setColor(BLACK);
    if (color != 0) g.setStroke(Math.max(1, dp(1.25f)), color);
    return g;
  }

  void outline(View v, int color) {
    v.setBackground(
        new RippleDrawable(ColorStateList.valueOf(0x2affffff), border(color, 100), null));
  }

  void tap(View v, Runnable r) {
    v.setOnClickListener(a -> r.run());
    v.setFocusable(true);
    if (v.getBackground() == null) outline(v, 0);
  }

  ImageView icon(int id, int color, int pad) {
    ImageView i = new ImageView(this);
    i.setImageResource(id);
    i.setColorFilter(color);
    inset(i, pad, pad);
    return i;
  }

  ImageView action(LinearLayout p, int id, String desc, int color, Runnable r) {
    ImageView v = put(p, icon(id, color, 12), 48, 48);
    v.setContentDescription(desc);
    tap(v, r);
    return v;
  }

  ImageView circle(LinearLayout p, int id, String desc, int c, Runnable r) {
    ImageView v = put(p, icon(id, c, 19), 70, 70);
    v.setContentDescription(desc);
    outline(v, c);
    tap(v, r);
    return v;
  }

  TextView pill(LinearLayout p, String label, int c, Runnable r) {
    TextView t = put(p, center(label, 15, c), W, 42);
    inset(t, 19, 0);
    outline(t, c);
    tap(t, r);
    return t;
  }

  LinearLayout bar(String title, Runnable back) {
    LinearLayout h = put(root, box(false), F, 68);
    inset(h, 8, 0);
    if (back != null) action(h, R.drawable.back, "Back", WHITE, back);
    TextView t = put(h, line(title, back == null ? 32 : 23, WHITE), 0, F, 1);
    inset(t, back == null ? 15 : 5, 0);
    t.setTypeface(Typeface.create("sans-serif-medium", 0));
    return h;
  }

  LinearLayout scroll() {
    ScrollView sc = put(root, new ScrollView(this), F, 0, 1);
    LinearLayout l = box(true);
    inset(l, 20, 8);
    sc.addView(l, new ScrollView.LayoutParams(F, W));
    return l;
  }

  void sub(LinearLayout p, String s) {
    TextView t = put(p, txt(s, 14, GRAY), F, W);
    inset(t, 7, 16);
  }

  LinearLayout item(LinearLayout p, int id, String text, int color, Runnable r) {
    LinearLayout l = put(p, box(false), F, 56);
    put(l, icon(id, color, 10), 42, 42);
    TextView t = put(l, line(text, 16, color), 0, F, 1);
    inset(t, 8, 0);
    tap(l, r);
    return l;
  }

  LinearLayout control(LinearLayout p, int id, String label, int c, boolean selected, Runnable r) {
    LinearLayout v = put(p, box(true), 0, F, 1);
    v.setGravity(Gravity.CENTER);
    ImageView iv = put(v, icon(id, c, 10), 48, 48);
    if (selected) outline(iv, c);
    put(v, center(label, 14, c), F, 24);
    tap(v, r);
    v.setContentDescription(label);
    return v;
  }

  void feedback(View v, char ch) {
    if (opt("haptic")) v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
    if (opt("sound"))
      try {
        if (tone == null) tone = new ToneGenerator(AudioManager.STREAM_DTMF, 60);
        tone.startTone("0123456789*#".indexOf(ch), 100);
      } catch (Exception ignored) {
      }
  }

  abstract void digit(char ch);

  void keypad(LinearLayout p, boolean live) {
    String[] keys = {"", "ABC", "DEF", "GHI", "JKL", "MNO", "PQRS", "TUV", "WXYZ", "", "+", ""};
    for (int i = 0; i < 4; i++) {
      LinearLayout r = put(p, box(false), F, 0, 1);
      for (int j = 0; j < 3; j++) {
        int k = i * 3 + j;
        char ch = "123456789*0#".charAt(k);
        LinearLayout l = put(r, box(true), 0, F, 1);
        l.setGravity(Gravity.CENTER);
        put(l, center("" + ch, live ? 29 : 34, WHITE), F, W);
        put(l, center(keys[k], 12, WHITE), F, W);
        l.setContentDescription(ch + " " + keys[k]);
        tap(
            l,
            () -> {
              feedback(l, ch);
              digit(ch);
            });
        if (!live && ch == '0')
          l.setOnLongClickListener(
              v -> {
                digit('+');
                return true;
              });
      }
    }
  }

  protected void onDestroy() {
    if (tone != null) tone.release();
    super.onDestroy();
  }
}
