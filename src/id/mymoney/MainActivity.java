package id.mymoney;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.app.Dialog;
import android.app.KeyguardManager;
import android.app.TimePickerDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.*;
import java.text.SimpleDateFormat;
import java.util.*;

public class MainActivity extends Activity {
    private static final Locale ID = new Locale("id", "ID");
    private static final String[] WALLET_TYPES = {"CASH", "BANK", "EWALLET", "OTHER"};
    private static final String[] WALLET_LABELS = {"Tunai", "Bank", "E-Wallet", "Lainnya"};
    private static final String[] WALLET_ICONS = {"💵", "🏦", "📱", "👛"};
    private static final String[] COLORS = {"#16A34A", "#2563EB", "#9333EA", "#EA580C", "#DB2777", "#0D9488"};
    private static final int REQ_UNLOCK = 7;

    private Db db;
    private Ledger ledger;
    private SharedPreferences prefs;
    private Bundle st; // seluruh state layar; bertahan saat rotasi / ganti tema
    private boolean dark, locked, authShowing;
    private int bg, card, fg, sub, accent, green, red, blue, line;
    private final List<Dialog> dialogs = new ArrayList<Dialog>();
    private static long stoppedAt;
    private static boolean unlocked;

    // ---------------- siklus hidup ----------------
    @Override protected void onCreate(Bundle saved) {
        prefs = getSharedPreferences("prefs", MODE_PRIVATE);
        String mode = prefs.getString("theme_mode", "SYSTEM");
        dark = mode.equals("DARK") || mode.equals("SYSTEM")
            && (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        setTheme(dark ? android.R.style.Theme_Material_NoActionBar : android.R.style.Theme_Material_Light_NoActionBar);
        super.onCreate(saved);
        palette();
        db = new Db(this);
        ledger = new Ledger(db);
        st = saved != null ? saved.getBundle("st") : null;
        locked = prefs.getBoolean("app_lock_enabled", false) && !unlocked;
        if (saved != null) authShowing = saved.getBoolean("auth");
        if (st == null) {
            st = new Bundle();
            st.putString("screen", prefs.getBoolean("onboarded", false) ? "home" : "onboard");
            st.putBoolean("hidden", prefs.getBoolean("hide_balance_on_launch", false));
        }
        secureFlag();
        render();
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putBundle("st", st);
        out.putBoolean("auth", authShowing);
    }

    @Override protected void onStart() {
        super.onStart();
        if (prefs.getBoolean("app_lock_enabled", false) && stoppedAt > 0 && !authShowing
                && SystemClock.elapsedRealtime() - stoppedAt >= prefs.getInt("lock_delay", 0) * 1000L) {
            locked = true;
            unlocked = false;
            render();
        }
        stoppedAt = 0;
        if (locked && !authShowing) unlock();
    }

    @Override protected void onStop() {
        super.onStop();
        if (!isChangingConfigurations() && !authShowing && !locked) stoppedAt = SystemClock.elapsedRealtime();
    }

    @Override protected void onDestroy() {
        closeDialogs();
        db.close();
        super.onDestroy();
    }

    private void unlock() {
        KeyguardManager km = (KeyguardManager) getSystemService(Context.KEYGUARD_SERVICE);
        Intent i = km.createConfirmDeviceCredentialIntent("My.Money terkunci", "Buka dengan kunci layar perangkat");
        if (i == null) { // kunci layar perangkat sudah dihapus
            prefs.edit().putBoolean("app_lock_enabled", false).apply();
            locked = false;
            secureFlag();
            render();
            return;
        }
        authShowing = true;
        startActivityForResult(i, REQ_UNLOCK);
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        if (req != REQ_UNLOCK) return;
        authShowing = false;
        stoppedAt = 0;
        if (res == RESULT_OK) { locked = false; unlocked = true; render(); }
    }

    @Override public void onBackPressed() {
        String s = st.getString("screen");
        if (locked || s.equals("home") || s.equals("onboard")) super.onBackPressed();
        else if (s.equals("editor")) go(st.getString("back", "home"));
        else if (s.equals("categories")) go("settings");
        else go("home");
    }

    private void secureFlag() {
        if (prefs.getBoolean("app_lock_enabled", false)) getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
    }

    // ---------------- kerangka ----------------
    private void palette() {
        bg = c(dark ? "#0F1115" : "#F4F6F8");
        card = c(dark ? "#1B1F26" : "#FFFFFF");
        fg = c(dark ? "#F1F5F9" : "#111827");
        sub = c(dark ? "#A3AEBE" : "#566072");
        accent = c(dark ? "#5EEAD4" : "#0F766E");
        green = c(dark ? "#4ADE80" : "#15803D");
        red = c(dark ? "#FB923C" : "#C2410C");
        blue = c(dark ? "#93C5FD" : "#1D4ED8");
        line = c(dark ? "#323844" : "#DDE2E8");
        getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(bg));
        getWindow().setStatusBarColor(bg);
        getWindow().setNavigationBarColor(bg);
        // 0x2000 = ikon status bar gelap, 0x10 = ikon navigasi gelap
        getWindow().getDecorView().setSystemUiVisibility(dark ? 0 : 0x2000 | 0x10);
    }

    private void go(String screen) {
        st.putString("screen", screen);
        render();
    }

    private void render() {
        closeDialogs();
        View focused = getCurrentFocus();
        if (focused != null)
            ((android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE))
                .hideSoftInputFromWindow(focused.getWindowToken(), 0);
        String s = st.getString("screen");
        LinearLayout root = col();
        root.setBackgroundColor(bg);
        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            public WindowInsets onApplyWindowInsets(View v, WindowInsets in) {
                v.setPadding(in.getSystemWindowInsetLeft(), in.getSystemWindowInsetTop(),
                    in.getSystemWindowInsetRight(), in.getSystemWindowInsetBottom());
                return in.consumeSystemWindowInsets();
            }
        });
        if (locked) {
            root.setGravity(Gravity.CENTER);
            root.addView(center(text("🔒", 48, fg)));
            root.addView(center(text("My.Money terkunci", 20, fg)));
            root.addView(button("Buka kunci", new Runnable() { public void run() { unlock(); } }), margins(32, 24));
        } else if (s.equals("onboard")) onboard(root);
        else if (s.equals("editor")) editor(root);
        else if (s.equals("categories")) categories(root);
        else {
            if (s.equals("history")) history(root);
            else if (s.equals("wallets")) wallets(root);
            else if (s.equals("settings")) settings(root);
            else home(root);
            nav(root, s);
        }
        setContentView(root);
        root.requestApplyInsets();
    }

    private void nav(LinearLayout root, String current) {
        LinearLayout bar = row();
        bar.setBackgroundColor(card);
        String[][] items = {{"home", "🏠", "Beranda"}, {"history", "🧾", "Riwayat"}, {"wallets", "👛", "Dompet"}, {"settings", "⚙️", "Atur"}};
        for (final String[] it : items) {
            TextView t = text(it[1] + "\n" + it[2], 13, it[0].equals(current) ? accent : sub);
            t.setGravity(Gravity.CENTER);
            t.setMinHeight(dp(60));
            if (it[0].equals(current)) t.setTypeface(Typeface.DEFAULT_BOLD);
            click(t, new Runnable() { public void run() { go(it[0]); } });
            bar.addView(t, weight());
        }
        root.addView(bar);
    }

    // ---------------- layar ----------------
    private void onboard(LinearLayout root) {
        LinearLayout p = scroll(root);
        p.addView(text("My.Money", 32, accent));
        p.addView(text("Catatan keuanganmu tersimpan hanya di perangkat ini. Tanpa akun, tanpa internet.", 17, fg), margins(0, 12));
        p.addView(text("Uang tunai yang kamu punya sekarang (opsional)", 15, sub), margins(0, 8));
        final EditText amount = moneyField("onboard_amount");
        p.addView(amount);
        p.addView(button("Mulai", new Runnable() { public void run() {
            Ledger.Wallet w = ledger.wallets(false).get(0);
            ledger.saveWallet(w.id, w.name, w.type, digits(st.getString("onboard_amount")), w.color, now());
            prefs.edit().putBoolean("onboarded", true).apply();
            go("home");
        }}), margins(0, 16));
    }

    private void home(LinearLayout root) {
        final Calendar m = month();
        long from = m.getTimeInMillis();
        Calendar end = (Calendar) m.clone();
        end.add(Calendar.MONTH, 1);
        long to = end.getTimeInMillis();
        List<Object> rows = new ArrayList<Object>();

        LinearLayout head = col();
        LinearLayout months = row();
        months.addView(chip("‹", false, new Runnable() { public void run() { shiftMonth(-1); } }));
        TextView title = text(new SimpleDateFormat("MMMM yyyy", ID).format(m.getTime()), 18, fg);
        title.setGravity(Gravity.CENTER);
        months.addView(title, weight());
        months.addView(chip("›", false, new Runnable() { public void run() { shiftMonth(1); } }));
        head.addView(months, margins(0, 4));

        boolean hidden = st.getBoolean("hidden");
        LinearLayout total = cardBox();
        LinearLayout top = row();
        top.addView(text("Total saldo", 15, sub), weight());
        TextView eye = text(hidden ? "🙈 Tampilkan" : "👁 Sembunyikan", 14, accent);
        eye.setMinHeight(dp(48));
        eye.setGravity(Gravity.CENTER);
        click(eye, new Runnable() { public void run() { st.putBoolean("hidden", !st.getBoolean("hidden")); render(); } });
        top.addView(eye);
        total.addView(top);
        long bal = ledger.totalBalance();
        total.addView(text(money(bal), 30, bal < 0 ? red : fg));
        head.addView(total, margins(0, 6));

        long[] s = ledger.summary(from, to);
        LinearLayout sum = cardBox();
        sum.addView(pair("Pemasukan", money(s[0]), green));
        sum.addView(pair("Pengeluaran", money(s[1]), red));
        sum.addView(pair("Arus kas", money(s[0] - s[1]), s[0] - s[1] < 0 ? red : green));
        head.addView(sum, margins(0, 6));
        head.addView(text("Transaksi terbaru", 16, fg), margins(4, 8));

        Ledger.Filter f = new Ledger.Filter();
        f.from = from;
        f.to = to;
        rows.addAll(ledger.list(f, 8));
        if (rows.isEmpty()) rows.add("Belum ada transaksi. Tekan + untuk mencatat.");

        FrameLayout frame = new FrameLayout(this);
        ListView list = list(rows);
        list.addHeaderView(head, null, false);
        list.setAdapter(new Rows(rows));
        list.setPadding(dp(12), 0, dp(12), dp(88));
        frame.addView(list);
        frame.addView(fab(), new FrameLayout.LayoutParams(dp(64), dp(64), Gravity.BOTTOM | Gravity.RIGHT));
        ((FrameLayout.LayoutParams) frame.getChildAt(1).getLayoutParams()).setMargins(0, 0, dp(20), dp(16));
        root.addView(frame, new LinearLayout.LayoutParams(-1, 0, 1));
    }

    private View fab() {
        TextView t = text("+", 32, dark ? Color.BLACK : Color.WHITE);
        t.setGravity(Gravity.CENTER);
        t.setBackground(shape(accent, 32, 0));
        t.setElevation(dp(6));
        t.setContentDescription("Tambah transaksi");
        click(t, new Runnable() { public void run() { openEditor(null); } });
        return t;
    }

    private void history(LinearLayout root) {
        LinearLayout p = col();
        p.setPadding(dp(12), dp(8), dp(12), 0);
        final EditText search = field("Cari catatan atau kategori", st.getString("q", ""), InputType.TYPE_CLASS_TEXT);
        p.addView(search);
        LinearLayout chips = row();
        String type = st.getString("ftype", "");
        boolean thisMonth = st.getBoolean("fmonth");
        chips.addView(chip("Semua", type.isEmpty() && !thisMonth, new Runnable() { public void run() {
            for (String k : new String[]{"ftype", "fmonth", "fwallet", "fcat", "ffrom", "fto"}) st.remove(k);
            render();
        }}));
        chips.addView(chip("Bulan ini", thisMonth, new Runnable() { public void run() {
            st.putBoolean("fmonth", !st.getBoolean("fmonth")); st.remove("ffrom"); st.remove("fto"); render();
        }}));
        for (final String[] t : new String[][]{{"INCOME", "Pemasukan"}, {"EXPENSE", "Pengeluaran"}, {"TRANSFER", "Transfer"}})
            chips.addView(chip(t[1], type.equals(t[0]), new Runnable() { public void run() { st.putString("ftype", t[0]); render(); } }));
        boolean advanced = st.getLong("fwallet") > 0 || st.getLong("fcat") > 0 || st.getLong("ffrom") > 0 || st.getLong("fto") > 0;
        chips.addView(chip("Filter lain…", advanced, new Runnable() { public void run() { filterDialog(); } }));
        p.addView(hscroll(chips));
        root.addView(p);

        final List<Object> rows = new ArrayList<Object>();
        final Rows adapter = new Rows(rows);
        ListView list = list(rows);
        list.setAdapter(adapter);
        list.setPadding(dp(12), 0, dp(12), 0);
        root.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
        fillHistory(rows);
        watch(search, new Runnable() { public void run() {
            st.putString("q", search.getText().toString());
            fillHistory(rows);
            adapter.notifyDataSetChanged();
        }});
    }

    private void fillHistory(List<Object> rows) {
        Ledger.Filter f = new Ledger.Filter();
        String type = st.getString("ftype", "");
        f.type = type.isEmpty() ? null : type;
        f.text = st.getString("q", "");
        f.walletId = st.getLong("fwallet");
        f.categoryId = st.getLong("fcat");
        f.from = st.getLong("ffrom");
        f.to = st.getLong("fto") > 0 ? addDays(st.getLong("fto"), 1) : 0;
        if (st.getBoolean("fmonth")) {
            Calendar m = startOfDay(now());
            m.set(Calendar.DAY_OF_MONTH, 1);
            f.from = m.getTimeInMillis();
            m.add(Calendar.MONTH, 1);
            f.to = m.getTimeInMillis();
        }
        rows.clear();
        Day day = null;
        for (Ledger.Tx t : ledger.list(f, 0)) {
            long d = startOfDay(t.time).getTimeInMillis();
            if (day == null || day.start != d) rows.add(day = new Day(d));
            if (t.type.equals(Ledger.INCOME)) day.net += t.amount;
            if (t.type.equals(Ledger.EXPENSE)) day.net -= t.amount;
            rows.add(t);
        }
        if (rows.isEmpty()) rows.add("Tidak ada transaksi yang cocok.");
    }

    private void filterDialog() {
        LinearLayout p = col();
        p.setPadding(dp(20), dp(8), dp(20), dp(8));
        final List<Ledger.Wallet> ws = new ArrayList<Ledger.Wallet>(ledger.wallets(false));
        ws.addAll(ledger.wallets(true));
        List<String> wn = new ArrayList<String>();
        wn.add("Semua dompet");
        for (Ledger.Wallet w : ws) wn.add(w.name);
        final List<Ledger.Category> cs = new ArrayList<Ledger.Category>(ledger.categories(Ledger.EXPENSE, true));
        cs.addAll(ledger.categories(Ledger.INCOME, true));
        List<String> cn = new ArrayList<String>();
        cn.add("Semua kategori");
        for (Ledger.Category c : cs) cn.add(c.name + (c.type.equals(Ledger.INCOME) ? " (masuk)" : " (keluar)"));
        final Spinner wallet = spinner(wn), cat = spinner(cn);
        for (int i = 0; i < ws.size(); i++) if (ws.get(i).id == st.getLong("fwallet")) wallet.setSelection(i + 1);
        for (int i = 0; i < cs.size(); i++) if (cs.get(i).id == st.getLong("fcat")) cat.setSelection(i + 1);
        p.addView(wallet);
        p.addView(cat);
        final long[] range = {st.getLong("ffrom"), st.getLong("fto")};
        String[] labels = {"Dari: ", "Sampai: "};
        for (int i = 0; i < 2; i++) {
            final int k = i;
            final String label = labels[i];
            final TextView t = text(label + (range[k] > 0 ? date(range[k]) : "pilih tanggal"), 16, accent);
            t.setMinHeight(dp(48));
            t.setGravity(Gravity.CENTER_VERTICAL);
            click(t, new Runnable() { public void run() {
                pickDate(range[k] > 0 ? range[k] : now(), new DateChosen() { public void on(long v) {
                    range[k] = startOfDay(v).getTimeInMillis();
                    t.setText(label + date(range[k]));
                }});
            }});
            p.addView(t);
        }
        show(dialog().setTitle("Filter").setView(p).setNegativeButton("Batal", null)
            .setPositiveButton("Terapkan", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int which) {
                    int w = wallet.getSelectedItemPosition(), c = cat.getSelectedItemPosition();
                    st.putLong("fwallet", w == 0 ? 0 : ws.get(w - 1).id);
                    st.putLong("fcat", c == 0 ? 0 : cs.get(c - 1).id);
                    st.putLong("ffrom", range[0]);
                    st.putLong("fto", range[1]);
                    if (range[0] > 0 || range[1] > 0) st.putBoolean("fmonth", false);
                    render();
                }
            }));
    }

    private void wallets(LinearLayout root) {
        LinearLayout p = scroll(root);
        boolean hidden = st.getBoolean("hidden");
        p.addView(text("Dompet", 24, fg));
        p.addView(text("Total aset " + money(ledger.totalBalance()), 17, sub), margins(0, 6));
        for (final Ledger.Wallet w : ledger.wallets(false)) p.addView(walletCard(w), margins(0, 5));
        p.addView(button("+ Tambah dompet", new Runnable() { public void run() { walletDialog(null); } }), margins(0, 10));
        List<Ledger.Wallet> old = ledger.wallets(true);
        if (!old.isEmpty()) {
            p.addView(text("Diarsipkan (tidak masuk total)", 15, sub), margins(0, 8));
            for (Ledger.Wallet w : old) p.addView(walletCard(w), margins(0, 5));
        }
    }

    private View walletCard(final Ledger.Wallet w) {
        LinearLayout box = cardBox();
        box.setOrientation(LinearLayout.HORIZONTAL);
        int i = Math.max(0, Arrays.asList(WALLET_TYPES).indexOf(w.type));
        TextView icon = text(WALLET_ICONS[i], 22, fg);
        icon.setGravity(Gravity.CENTER);
        icon.setBackground(shape((c(w.color) & 0x00FFFFFF) | 0x40000000, 24, 0));
        box.addView(icon, new LinearLayout.LayoutParams(dp(48), dp(48)));
        LinearLayout info = col();
        info.setPadding(dp(12), 0, 0, 0);
        info.addView(text(w.name, 17, fg));
        info.addView(text(money(w.balance) + (w.balance < 0 ? "  ⚠" : ""), 16, w.balance < 0 ? red : sub));
        box.addView(info, weight());
        click(box, new Runnable() { public void run() { walletDialog(w); } });
        return box;
    }

    private void walletDialog(final Ledger.Wallet w) {
        LinearLayout p = col();
        p.setPadding(dp(20), dp(8), dp(20), dp(8));
        final EditText name = field("Nama dompet", w == null ? "" : w.name, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        limit(name, 30);
        p.addView(name);
        final Spinner type = spinner(Arrays.asList(WALLET_LABELS));
        if (w != null) type.setSelection(Math.max(0, Arrays.asList(WALLET_TYPES).indexOf(w.type)));
        p.addView(type);
        p.addView(text("Saldo awal", 14, sub));
        st.putString("wallet_initial", w == null ? "" : String.valueOf(w.initial));
        final EditText initial = moneyField("wallet_initial");
        p.addView(initial);
        final String[] color = {w == null ? COLORS[1] : w.color};
        final LinearLayout swatches = row();
        for (final String hex : COLORS) {
            final View v = new View(this);
            v.setTag(hex);
            v.setContentDescription("Warna " + hex);
            click(v, new Runnable() { public void run() { color[0] = hex; paint(swatches, hex); } });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(48), 1);
            lp.setMargins(dp(3), dp(8), dp(3), 0);
            swatches.addView(v, lp);
        }
        paint(swatches, color[0]);
        p.addView(swatches);
        if (w != null) {
            p.addView(button(w.archived ? "Aktifkan kembali" : "Arsipkan", new Runnable() { public void run() {
                if (w.archived) { ledger.archiveWallet(w.id, false); render(); return; }
                confirm("Arsipkan " + w.name + "? Saldonya tidak dihitung lagi, riwayat tetap ada.", new Runnable() { public void run() {
                    try { ledger.archiveWallet(w.id, true); render(); } catch (IllegalArgumentException e) { toast(e.getMessage()); }
                }});
            }}), margins(0, 8));
            if (!ledger.walletUsed(w.id))
                p.addView(button("Hapus permanen", new Runnable() { public void run() {
                    confirm("Hapus dompet " + w.name + "?", new Runnable() { public void run() {
                        try { ledger.deleteWallet(w.id); render(); } catch (IllegalArgumentException e) { toast(e.getMessage()); }
                    }});
                }}));
        }
        ScrollView sv = new ScrollView(this);
        sv.addView(p);
        final AlertDialog d = show(dialog().setTitle(w == null ? "Dompet baru" : "Ubah dompet").setView(sv)
            .setNegativeButton("Batal", null).setPositiveButton("Simpan", null));
        // ditimpa agar dialog tetap terbuka bila input salah
        click(d.getButton(AlertDialog.BUTTON_POSITIVE), new Runnable() { public void run() {
            try {
                ledger.saveWallet(w == null ? 0 : w.id, name.getText().toString(), WALLET_TYPES[type.getSelectedItemPosition()],
                    digits(st.getString("wallet_initial")), color[0], now());
                render();
            } catch (IllegalArgumentException e) { toast(e.getMessage()); }
        }});
    }

    private void paint(LinearLayout swatches, String selected) {
        for (int i = 0; i < swatches.getChildCount(); i++) {
            View v = swatches.getChildAt(i);
            v.setBackground(shape(c((String) v.getTag()), 8, v.getTag().equals(selected) ? fg : 0));
        }
    }

    private void settings(LinearLayout root) {
        LinearLayout p = scroll(root);
        p.addView(text("Pengaturan", 24, fg));
        p.addView(text("Tema", 15, sub), margins(0, 8));
        LinearLayout themes = row();
        final String mode = prefs.getString("theme_mode", "SYSTEM");
        for (final String[] t : new String[][]{{"SYSTEM", "Ikuti Sistem"}, {"LIGHT", "Mode Siang"}, {"DARK", "Mode Malam"}})
            themes.addView(chip(t[1], mode.equals(t[0]), new Runnable() { public void run() {
                prefs.edit().putString("theme_mode", t[0]).commit();
                recreate();
            }}));
        p.addView(hscroll(themes));
        p.addView(toggle("Sembunyikan saldo saat dibuka", prefs.getBoolean("hide_balance_on_launch", false), new Toggled() {
            public void on(boolean v) { prefs.edit().putBoolean("hide_balance_on_launch", v).apply(); }
        }), margins(0, 8));
        p.addView(toggle("Kunci aplikasi (sidik jari / PIN perangkat)", prefs.getBoolean("app_lock_enabled", false), new Toggled() {
            public void on(boolean v) {
                KeyguardManager km = (KeyguardManager) getSystemService(Context.KEYGUARD_SERVICE);
                if (v && !km.isDeviceSecure()) toast("Aktifkan kunci layar di pengaturan HP dulu");
                else { unlocked = true; prefs.edit().putBoolean("app_lock_enabled", v).apply(); }
                secureFlag();
                render();
            }
        }));
        if (prefs.getBoolean("app_lock_enabled", false)) {
            LinearLayout delay = row();
            int now = prefs.getInt("lock_delay", 0);
            for (final int sec : new int[]{0, 60})
                delay.addView(chip(sec == 0 ? "Kunci langsung" : "Setelah 1 menit", now == sec, new Runnable() {
                    public void run() { prefs.edit().putInt("lock_delay", sec).apply(); render(); }
                }));
            p.addView(delay);
        }
        p.addView(button("Kelola kategori", new Runnable() { public void run() { go("categories"); } }), margins(0, 12));
        LinearLayout warn = cardBox();
        warn.addView(text("⚠ Data hanya ada di perangkat ini. Menghapus data aplikasi atau uninstal akan menghapus seluruh riwayat secara permanen.", 15, red));
        p.addView(warn, margins(0, 8));
        p.addView(text("My.Money versi 1.0 · tanpa izin internet", 13, sub));
    }

    private void categories(LinearLayout root) {
        LinearLayout p = scroll(root);
        p.addView(backBar("Kategori", "settings"));
        final String type = st.getString("cattype", Ledger.EXPENSE);
        LinearLayout tabs = row();
        for (final String[] t : new String[][]{{Ledger.EXPENSE, "Pengeluaran"}, {Ledger.INCOME, "Pemasukan"}})
            tabs.addView(chip(t[1], type.equals(t[0]), new Runnable() { public void run() { st.putString("cattype", t[0]); render(); } }));
        p.addView(tabs);
        for (final Ledger.Category cat : ledger.categories(type, false)) {
            LinearLayout box = cardBox();
            box.addView(text(cat.icon + "  " + cat.name + (cat.system ? "  (bawaan sistem)" : ""), 17, fg));
            if (!cat.system) click(box, new Runnable() { public void run() { categoryDialog(cat, type); } });
            p.addView(box, margins(0, 4));
        }
        p.addView(button("+ Tambah kategori", new Runnable() { public void run() { categoryDialog(null, type); } }), margins(0, 10));
    }

    private void categoryDialog(final Ledger.Category cat, final String type) {
        LinearLayout p = col();
        p.setPadding(dp(20), dp(8), dp(20), dp(8));
        final EditText name = field("Nama kategori", cat == null ? "" : cat.name, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        limit(name, 30);
        final EditText icon = field("Ikon emoji (opsional)", cat == null ? "" : cat.icon, InputType.TYPE_CLASS_TEXT);
        limit(icon, 8);
        p.addView(name);
        p.addView(icon);
        AlertDialog.Builder b = dialog().setTitle(cat == null ? "Kategori baru" : "Ubah kategori").setView(p)
            .setPositiveButton("Simpan", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int which) {
                    try {
                        ledger.saveCategory(cat == null ? 0 : cat.id, name.getText().toString(), type, icon.getText().toString());
                        render();
                    } catch (IllegalArgumentException e) { toast(e.getMessage()); }
                }
            }).setNegativeButton("Batal", null);
        if (cat != null) b.setNeutralButton("Hapus", new DialogInterface.OnClickListener() {
            public void onClick(DialogInterface d, int which) {
                confirm("Hapus kategori " + cat.name + "? Riwayat lama tidak berubah.", new Runnable() {
                    public void run() { ledger.archiveCategory(cat.id); render(); }
                });
            }
        });
        show(b);
    }

    // ---------------- editor transaksi ----------------
    private void openEditor(Ledger.Tx t) {
        if (t != null && t.parentId > 0) t = ledger.get(t.parentId); // biaya admin diubah lewat transfernya
        st.putString("back", st.getString("screen"));
        st.putLong("id", t == null ? 0 : t.id);
        st.putString("type", t == null ? Ledger.EXPENSE : t.type);
        st.putString("amount", t == null ? "" : String.valueOf(t.amount));
        st.putString("fee", t == null || t.fee == 0 ? "" : String.valueOf(t.fee));
        st.putLong("wallet", t == null ? prefs.getLong("last_used_wallet_id", 0) : t.walletId);
        st.putLong("dest", t == null ? 0 : t.destId);
        st.putLong("cat", t == null ? 0 : t.categoryId);
        st.putLong("time", t == null ? now() : t.time);
        st.putString("note", t == null ? "" : t.note);
        go("editor");
    }

    private void editor(LinearLayout root) {
        final long id = st.getLong("id");
        final String type = st.getString("type");
        LinearLayout p = scroll(root);
        p.addView(backBar(id == 0 ? "Transaksi baru" : "Ubah transaksi", st.getString("back", "home")));
        LinearLayout tabs = row();
        for (final String[] t : new String[][]{{Ledger.EXPENSE, "Pengeluaran"}, {Ledger.INCOME, "Pemasukan"}, {Ledger.TRANSFER, "Transfer"}})
            tabs.addView(chip(t[1], type.equals(t[0]), new Runnable() { public void run() {
                st.putString("type", t[0]); st.putLong("cat", 0); render();
            }}), weight());
        p.addView(tabs);
        final EditText amount = moneyField("amount");
        amount.setTextSize(32);
        amount.setTextColor(type.equals(Ledger.INCOME) ? green : type.equals(Ledger.EXPENSE) ? red : blue);
        p.addView(amount);

        final boolean transfer = type.equals(Ledger.TRANSFER);
        List<Ledger.Wallet> ws = ledger.wallets(false);
        // dompet arsip tetap terlihat saat mengubah transaksi lamanya
        if (id != 0) for (Ledger.Wallet w : ledger.wallets(true))
            if (w.id == st.getLong("wallet") || w.id == st.getLong("dest")) ws.add(w);
        boolean found = false;
        for (Ledger.Wallet w : ws) found |= w.id == st.getLong("wallet");
        if (!found) st.putLong("wallet", ws.get(0).id);
        p.addView(text(transfer ? "Dari dompet" : "Dompet", 14, sub), margins(0, 6));
        p.addView(walletChips(ws, "wallet"));
        if (transfer) {
            p.addView(text("Ke dompet", 14, sub), margins(0, 6));
            if (ws.size() < 2) p.addView(text("Tambahkan dompet kedua di menu Dompet.", 15, red));
            else p.addView(walletChips(ws, "dest"));
            p.addView(text("Biaya admin (opsional)", 14, sub), margins(0, 6));
            p.addView(moneyField("fee"));
        } else {
            p.addView(text("Kategori", 14, sub), margins(0, 6));
            List<Ledger.Category> cs = ledger.categories(type, false);
            boolean has = false;
            for (Ledger.Category c : cs) has |= c.id == st.getLong("cat");
            if (!has && st.getLong("cat") > 0) // kategori sudah dihapus
                for (Ledger.Category c : ledger.categories(type, true)) if (c.id == st.getLong("cat")) cs.add(c);
            final List<TextView> views = new ArrayList<TextView>();
            LinearLayout grid = col();
            LinearLayout line = null;
            for (int i = 0; i < cs.size(); i++) {
                final Ledger.Category cat = cs.get(i);
                if (i % 2 == 0) grid.addView(line = row());
                final TextView v = chip(cat.icon + " " + cat.name, st.getLong("cat") == cat.id, null);
                v.setTag(cat.id);
                views.add(v);
                click(v, new Runnable() { public void run() { st.putLong("cat", cat.id); select(views, cat.id); } });
                line.addView(v, weight());
            }
            if (cs.size() % 2 == 1) line.addView(new View(this), weight());
            p.addView(grid);
        }

        final TextView when = text("", 16, accent);
        when.setMinHeight(dp(48));
        when.setGravity(Gravity.CENTER_VERTICAL);
        when.setText("📅 " + dateTime(st.getLong("time")));
        click(when, new Runnable() { public void run() {
            pickDate(st.getLong("time"), new DateChosen() { public void on(long v) {
                final Calendar c = Calendar.getInstance();
                c.setTimeInMillis(v);
                show(new TimePickerDialog(MainActivity.this, new TimePickerDialog.OnTimeSetListener() {
                    public void onTimeSet(TimePicker tp, int h, int m) {
                        c.set(Calendar.HOUR_OF_DAY, h);
                        c.set(Calendar.MINUTE, m);
                        st.putLong("time", c.getTimeInMillis());
                        when.setText("📅 " + dateTime(st.getLong("time")));
                    }
                }, c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), true));
            }});
        }});
        p.addView(when, margins(0, 6));
        final EditText note = field("Catatan (opsional)", st.getString("note"), InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        limit(note, 200);
        watch(note, new Runnable() { public void run() { st.putString("note", note.getText().toString()); } });
        p.addView(note);
        if (id != 0) p.addView(button("Hapus transaksi", new Runnable() { public void run() {
            confirm(transfer ? "Hapus transfer ini beserta biaya adminnya?" : "Hapus transaksi ini?", new Runnable() {
                public void run() { ledger.delete(id); go(st.getString("back", "home")); }
            });
        }}), margins(0, 8));

        TextView save = button("Simpan", new Runnable() { public void run() {
            try {
                ledger.save(id, type, digits(st.getString("amount")), st.getLong("wallet"), st.getLong("dest"),
                    st.getLong("cat"), digits(st.getString("fee")), st.getString("note").trim(), st.getLong("time"), now());
                prefs.edit().putLong("last_used_wallet_id", st.getLong("wallet")).apply();
                go(st.getString("back", "home"));
            } catch (IllegalArgumentException e) { toast(e.getMessage()); }
        }});
        LinearLayout bottom = col();
        bottom.setPadding(dp(12), dp(6), dp(12), dp(8));
        bottom.addView(save);
        root.addView(bottom); // selalu terlihat di atas keyboard

        if (id == 0 && st.getString("amount").isEmpty()) {
            amount.requestFocus();
            getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE
                | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            amount.postDelayed(new Runnable() { public void run() {
                ((android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).showSoftInput(amount, 0);
            }}, 150);
        } else getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN
            | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
    }

    private View walletChips(List<Ledger.Wallet> ws, final String key) {
        LinearLayout r = row();
        final List<TextView> views = new ArrayList<TextView>();
        for (final Ledger.Wallet w : ws) {
            final TextView v = chip(w.name, st.getLong(key) == w.id, null);
            v.setTag(w.id);
            views.add(v);
            click(v, new Runnable() { public void run() { st.putLong(key, w.id); select(views, w.id); } });
            r.addView(v);
        }
        return hscroll(r);
    }

    // ---------------- daftar ----------------
    private static class Day {
        final long start;
        long net;
        Day(long start) { this.start = start; }
    }

    private class Rows extends BaseAdapter {
        private final List<Object> items;
        Rows(List<Object> items) { this.items = items; }
        public int getCount() { return items.size(); }
        public Object getItem(int i) { return items.get(i); }
        public long getItemId(int i) { return i; }
        public View getView(int i, View old, ViewGroup parent) {
            Object o = items.get(i);
            LinearLayout wrap = col();
            wrap.setPadding(0, dp(3), 0, dp(3));
            if (o instanceof String) {
                TextView t = text((String) o, 15, sub);
                t.setPadding(dp(8), dp(24), dp(8), dp(24));
                wrap.addView(center(t));
            } else if (o instanceof Day) {
                Day d = (Day) o;
                LinearLayout r = pair(dayLabel(d.start), (d.net > 0 ? "+" : "") + money(d.net), d.net < 0 ? red : d.net > 0 ? green : sub);
                r.setPadding(dp(4), dp(10), dp(4), dp(2));
                wrap.addView(r);
            } else {
                final Ledger.Tx t = (Ledger.Tx) o;
                boolean tr = t.type.equals(Ledger.TRANSFER), in = t.type.equals(Ledger.INCOME);
                LinearLayout box = cardBox();
                LinearLayout top = row();
                TextView name = text(tr ? "🔁 " + t.wallet + " → " + t.dest : t.icon + " " + t.category, 16, fg);
                name.setMaxLines(1);
                name.setEllipsize(TextUtils.TruncateAt.END);
                top.addView(name, weight());
                top.addView(text((tr ? "" : in ? "+" : "−") + money(t.amount), 16, tr ? blue : in ? green : red));
                box.addView(top);
                String info = (tr ? "Transfer" : t.wallet) + " · " + (st.getString("screen").equals("home") ? date(t.time) : new SimpleDateFormat("HH:mm", ID).format(new Date(t.time)))
                    + (t.note.isEmpty() ? "" : " · " + t.note);
                TextView s = text(info, 13, sub);
                s.setMaxLines(1);
                s.setEllipsize(TextUtils.TruncateAt.END);
                box.addView(s);
                click(box, new Runnable() { public void run() { openEditor(ledger.get(t.id)); } });
                wrap.addView(box);
            }
            return wrap;
        }
    }

    private ListView list(List<Object> rows) {
        ListView l = new ListView(this);
        l.setDivider(null);
        l.setClipToPadding(false);
        l.setSelector(android.R.color.transparent);
        return l;
    }

    // ---------------- util tampilan ----------------
    private interface DateChosen { void on(long millis); }
    private interface Toggled { void on(boolean value); }

    private static int c(String hex) { return Color.parseColor(hex); }
    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
    private static long now() { return System.currentTimeMillis(); }

    private GradientDrawable shape(int color, int radius, int stroke) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radius));
        if (stroke != 0) g.setStroke(dp(2), stroke);
        return g;
    }

    private LinearLayout col() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private LinearLayout row() {
        LinearLayout l = new LinearLayout(this);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    private LinearLayout cardBox() {
        LinearLayout l = col();
        l.setBackground(shape(card, 14, 0));
        l.setPadding(dp(14), dp(10), dp(14), dp(10));
        l.setMinimumHeight(dp(48));
        return l;
    }

    private LinearLayout scroll(LinearLayout root) {
        ScrollView s = new ScrollView(this);
        LinearLayout p = col();
        p.setPadding(dp(16), dp(10), dp(16), dp(16));
        s.addView(p);
        root.addView(s, new LinearLayout.LayoutParams(-1, 0, 1));
        return p;
    }

    private View hscroll(View child) {
        HorizontalScrollView h = new HorizontalScrollView(this);
        h.setHorizontalScrollBarEnabled(false);
        h.addView(child);
        return h;
    }

    private static LinearLayout.LayoutParams weight() { return new LinearLayout.LayoutParams(0, -2, 1); }

    private LinearLayout.LayoutParams margins(int h, int v) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.setMargins(dp(h), dp(v), dp(h), dp(v));
        return p;
    }

    private TextView text(String s, int sp, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        return t;
    }

    private TextView center(TextView t) {
        t.setGravity(Gravity.CENTER);
        return t;
    }

    private LinearLayout pair(String a, String b, int color) {
        LinearLayout r = row();
        r.addView(text(a, 15, sub), weight());
        r.addView(text(b, 16, color));
        return r;
    }

    private void click(View v, final Runnable r) {
        v.setOnClickListener(new View.OnClickListener() { public void onClick(View x) { r.run(); } });
    }

    private TextView button(String label, Runnable r) {
        TextView t = text(label, 17, dark ? Color.BLACK : Color.WHITE);
        t.setGravity(Gravity.CENTER);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setMinHeight(dp(52));
        t.setBackground(shape(accent, 14, 0));
        click(t, r);
        return t;
    }

    private TextView chip(String label, boolean selected, Runnable r) {
        TextView t = text(label, 14, fg);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(dp(48));
        t.setMinWidth(dp(48));
        t.setPadding(dp(12), dp(4), dp(12), dp(4));
        style(t, selected);
        if (r != null) click(t, r);
        return t;
    }

    private void style(TextView t, boolean selected) {
        android.graphics.drawable.InsetDrawable d = new android.graphics.drawable.InsetDrawable(
            shape(selected ? (accent & 0x00FFFFFF) | 0x33000000 : card, 12, selected ? accent : line), dp(3));
        int l = t.getPaddingLeft(), top = t.getPaddingTop(), r = t.getPaddingRight(), b = t.getPaddingBottom();
        t.setBackground(d);
        t.setPadding(l, top, r, b);
        t.setSelected(selected);
    }

    private void select(List<TextView> views, long id) {
        for (TextView v : views) style(v, (Long) v.getTag() == id);
    }

    private EditText field(String hint, String value, int inputType) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setInputType(inputType);
        e.setText(value);
        e.setTextColor(fg);
        e.setHintTextColor(sub);
        e.setMinHeight(dp(48));
        return e;
    }

    private void limit(EditText e, int max) { e.setFilters(new InputFilter[]{new InputFilter.LengthFilter(max)}); }

    private void watch(EditText e, final Runnable r) {
        e.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(Editable s) { r.run(); }
        });
    }

    /** Input Rupiah dengan pemisah ribuan; nilai mentah disimpan di st[key]. */
    private EditText moneyField(final String key) {
        final EditText e = field("Rp 0", "", InputType.TYPE_CLASS_PHONE);
        e.setKeyListener(android.text.method.DigitsKeyListener.getInstance("0123456789.Rp "));
        e.setRawInputType(InputType.TYPE_CLASS_NUMBER);
        final boolean[] busy = {false};
        watch(e, new Runnable() { public void run() {
            if (busy[0]) return;
            busy[0] = true;
            String d = e.getText().toString().replaceAll("\\D", "");
            if (d.length() > 15) d = d.substring(0, 15);
            st.putString(key, d.isEmpty() ? "" : String.valueOf(Long.parseLong(d)));
            e.setText(d.isEmpty() ? "" : "Rp " + group(Long.parseLong(d)));
            e.setSelection(e.getText().length());
            busy[0] = false;
        }});
        e.setText(st.getString(key, "").equals("0") ? "" : st.getString(key, ""));
        return e;
    }

    private Spinner spinner(List<String> items) {
        Spinner s = new Spinner(this);
        ArrayAdapter<String> a = new ArrayAdapter<String>(this, android.R.layout.simple_spinner_item, items);
        a.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        s.setAdapter(a);
        s.setMinimumHeight(dp(48));
        return s;
    }

    private View toggle(String label, boolean value, final Toggled t) {
        Switch s = new Switch(this);
        s.setText(label);
        s.setTextSize(16);
        s.setTextColor(fg);
        s.setMinHeight(dp(52));
        s.setChecked(value);
        s.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(CompoundButton b, boolean v) { t.on(v); }
        });
        return s;
    }

    private View backBar(String title, final String target) {
        LinearLayout r = row();
        TextView back = text("←", 26, fg);
        back.setGravity(Gravity.CENTER);
        back.setContentDescription("Kembali");
        click(back, new Runnable() { public void run() { go(target); } });
        r.addView(back, new LinearLayout.LayoutParams(dp(48), dp(48)));
        r.addView(text(title, 20, fg));
        return r;
    }

    private AlertDialog.Builder dialog() { return new AlertDialog.Builder(this); }

    private AlertDialog show(AlertDialog.Builder b) {
        AlertDialog d = b.create();
        show(d);
        return d;
    }

    private void show(Dialog d) {
        dialogs.add(d);
        d.show();
    }

    private void closeDialogs() {
        for (Dialog d : dialogs) if (d.isShowing()) d.dismiss();
        dialogs.clear();
    }

    private void confirm(String message, final Runnable yes) {
        show(dialog().setMessage(message).setNegativeButton("Batal", null)
            .setPositiveButton("Ya", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int which) { yes.run(); }
            }));
    }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }

    private void pickDate(long initial, final DateChosen chosen) {
        final Calendar c = Calendar.getInstance();
        c.setTimeInMillis(initial);
        show(new DatePickerDialog(this, new DatePickerDialog.OnDateSetListener() {
            public void onDateSet(DatePicker p, int y, int m, int d) {
                c.set(y, m, d);
                chosen.on(c.getTimeInMillis());
            }
        }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)));
    }

    // ---------------- format ----------------
    private static long digits(String s) { return s == null || s.isEmpty() ? 0 : Long.parseLong(s); }
    private static String group(long v) { return String.format(Locale.US, "%,d", v).replace(',', '.'); }

    private String money(long v) {
        if (st.getBoolean("hidden")) return "Rp ••••••";
        return (v < 0 ? "−Rp " : "Rp ") + group(Math.abs(v));
    }

    private static String date(long t) { return new SimpleDateFormat("d MMM yyyy", ID).format(new Date(t)); }
    private static String dateTime(long t) { return new SimpleDateFormat("d MMM yyyy, HH:mm", ID).format(new Date(t)); }

    private static Calendar startOfDay(long t) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(t);
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c;
    }

    private static long addDays(long t, int n) {
        Calendar c = startOfDay(t);
        c.add(Calendar.DAY_OF_MONTH, n);
        return c.getTimeInMillis();
    }

    private static String dayLabel(long day) {
        long today = startOfDay(now()).getTimeInMillis();
        if (day == today) return "Hari Ini";
        if (day == addDays(today, -1)) return "Kemarin";
        return date(day);
    }

    private Calendar month() {
        Calendar c = startOfDay(now());
        c.set(Calendar.DAY_OF_MONTH, 1);
        c.add(Calendar.MONTH, st.getInt("month"));
        return c;
    }

    private void shiftMonth(int by) {
        st.putInt("month", st.getInt("month") + by);
        render();
    }
}
