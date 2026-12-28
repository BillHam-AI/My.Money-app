package id.mymoney;

import java.util.ArrayList;
import java.util.List;

/** Seluruh aturan keuangan. Uang selalu long (Rupiah bulat). */
public class Ledger {
    public static final String INCOME = "INCOME", EXPENSE = "EXPENSE", TRANSFER = "TRANSFER";
    public static final long MAX_AMOUNT = 999999999999999L;

    public static final String[] SCHEMA = {
        "CREATE TABLE wallets(id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, type TEXT NOT NULL,"
            + " initial_balance INTEGER NOT NULL DEFAULT 0, color_hex TEXT NOT NULL, icon_key TEXT NOT NULL,"
            + " is_archived INTEGER NOT NULL DEFAULT 0, sort_order INTEGER NOT NULL DEFAULT 0, created_at INTEGER NOT NULL)",
        "CREATE TABLE categories(id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, type TEXT NOT NULL,"
            + " icon_key TEXT NOT NULL, color_hex TEXT NOT NULL, is_system INTEGER NOT NULL DEFAULT 0,"
            + " is_archived INTEGER NOT NULL DEFAULT 0)",
        "CREATE TABLE transactions(id INTEGER PRIMARY KEY AUTOINCREMENT, type TEXT NOT NULL,"
            + " amount INTEGER NOT NULL CHECK(amount > 0), wallet_id INTEGER NOT NULL REFERENCES wallets(id),"
            + " destination_wallet_id INTEGER REFERENCES wallets(id), category_id INTEGER REFERENCES categories(id),"
            + " linked_fee_transaction_id INTEGER REFERENCES transactions(id), note TEXT NOT NULL DEFAULT '',"
            + " transaction_timestamp INTEGER NOT NULL, created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL)",
        "CREATE INDEX i_time ON transactions(transaction_timestamp DESC)",
        "CREATE INDEX i_wallet ON transactions(wallet_id)",
        "CREATE INDEX i_dest ON transactions(destination_wallet_id)",
        "CREATE INDEX i_type ON transactions(type, transaction_timestamp)",
    };

    public static class Wallet {
        public long id, initial, balance;
        public String name, type, color;
        public boolean archived;
    }
    public static class Category {
        public long id;
        public String name, type, icon;
        public boolean system, archived;
    }
    public static class Tx {
        public long id, amount, walletId, destId, categoryId, feeId, time, fee, parentId;
        public String type, note, wallet, dest, category, icon;
    }
    public static class Filter {
        public String type, text;
        public long walletId, categoryId, from, to; // 0 = tanpa batas; to eksklusif
    }

    private final Store db;
    public Ledger(Store db) { this.db = db; }

    public void create(long now) {
        for (String s : SCHEMA) db.exec(s);
        saveWallet(0, "Tunai", "CASH", 0, "#16A34A", now);
        String[][] ex = {{"Makanan & Minuman", "🍜"}, {"Transportasi", "🚌"}, {"Belanja", "🛒"},
            {"Tagihan & Utilitas", "💡"}, {"Kesehatan", "💊"}, {"Hiburan", "🎬"}, {"Biaya Admin", "🏦"}, {"Lainnya", "📦"}};
        String[][] in = {{"Gaji", "💼"}, {"Bonus", "✨"}, {"Hadiah", "🎁"}, {"Hasil Usaha/Sampingan", "🏪"}, {"Lainnya", "📦"}};
        for (String[] c : ex) addCategory(c[0], EXPENSE, c[1], c[0].equals("Biaya Admin") || c[0].equals("Lainnya"));
        for (String[] c : in) addCategory(c[0], INCOME, c[1], c[0].equals("Lainnya"));
    }

    // ---- Dompet ----
    public long saveWallet(long id, String name, String type, long initial, String color, long now) {
        name = name.trim();
        check(name.length() >= 1 && name.length() <= 30, "Nama dompet wajib 1–30 karakter");
        check(initial >= 0 && initial <= MAX_AMOUNT, "Saldo awal tidak valid");
        if (id == 0)
            return db.insert("INSERT INTO wallets(name,type,initial_balance,color_hex,icon_key,created_at) VALUES(?,?,?,?,?,?)",
                name, type, initial, color, type, now);
        db.exec("UPDATE wallets SET name=?,type=?,initial_balance=?,color_hex=?,icon_key=? WHERE id=?",
            name, type, initial, color, type, id);
        return id;
    }

    public List<Wallet> wallets(boolean archived) {
        List<Wallet> out = new ArrayList<Wallet>();
        for (Object[] r : db.query(
                "SELECT w.id,w.name,w.type,w.initial_balance,w.color_hex,w.is_archived, w.initial_balance"
                + " + COALESCE((SELECT SUM(CASE WHEN type='INCOME' THEN amount ELSE -amount END) FROM transactions WHERE wallet_id=w.id),0)"
                + " + COALESCE((SELECT SUM(amount) FROM transactions WHERE destination_wallet_id=w.id),0)"
                + " FROM wallets w WHERE w.is_archived=? ORDER BY w.sort_order,w.id", archived ? 1 : 0)) {
            Wallet w = new Wallet();
            w.id = num(r[0]); w.name = (String) r[1]; w.type = (String) r[2]; w.initial = num(r[3]);
            w.color = (String) r[4]; w.archived = num(r[5]) == 1; w.balance = num(r[6]);
            out.add(w);
        }
        return out;
    }

    public long totalBalance() {
        long sum = 0;
        for (Wallet w : wallets(false)) sum += w.balance;
        return sum;
    }

    public boolean walletUsed(long id) {
        return num(db.query("SELECT COUNT(*) FROM transactions WHERE wallet_id=? OR destination_wallet_id=?", id, id).get(0)[0]) > 0;
    }

    public void archiveWallet(long id, boolean archived) {
        check(!archived || wallets(false).size() > 1, "Minimal harus ada satu dompet aktif");
        db.exec("UPDATE wallets SET is_archived=? WHERE id=?", archived ? 1 : 0, id);
    }

    public void deleteWallet(long id) {
        check(!walletUsed(id), "Dompet punya riwayat transaksi. Arsipkan saja.");
        boolean archived = num(db.query("SELECT is_archived FROM wallets WHERE id=?", id).get(0)[0]) == 1;
        check(archived || wallets(false).size() > 1, "Minimal harus ada satu dompet aktif");
        db.exec("DELETE FROM wallets WHERE id=?", id);
    }

    // ---- Kategori ----
    private long addCategory(String name, String type, String icon, boolean system) {
        return db.insert("INSERT INTO categories(name,type,icon_key,color_hex,is_system) VALUES(?,?,?,?,?)",
            name, type, icon, "#64748B", system ? 1 : 0);
    }

    public long saveCategory(long id, String name, String type, String icon) {
        name = name.trim();
        icon = icon.trim().isEmpty() ? "🏷️" : icon.trim();
        check(name.length() >= 1 && name.length() <= 30, "Nama kategori wajib 1–30 karakter");
        if (id == 0) return addCategory(name, type, icon, false);
        db.exec("UPDATE categories SET name=?,icon_key=? WHERE id=? AND is_system=0", name, icon, id);
        return id;
    }

    /** Soft delete: riwayat lama tetap menampilkan nama kategorinya. */
    public void archiveCategory(long id) {
        db.exec("UPDATE categories SET is_archived=1 WHERE id=? AND is_system=0", id);
    }

    public List<Category> categories(String type, boolean includeArchived) {
        List<Category> out = new ArrayList<Category>();
        for (Object[] r : db.query("SELECT id,name,type,icon_key,is_system,is_archived FROM categories WHERE type=?"
                + (includeArchived ? "" : " AND is_archived=0") + " ORDER BY (name='Lainnya'),id", type)) {
            Category c = new Category();
            c.id = num(r[0]); c.name = (String) r[1]; c.type = (String) r[2]; c.icon = (String) r[3];
            c.system = num(r[4]) == 1; c.archived = num(r[5]) == 1;
            out.add(c);
        }
        return out;
    }

    // ---- Transaksi ----
    /** Simpan (id=0 baru) secara atomik, termasuk biaya admin untuk transfer. */
    public void save(final long id, final String type, final long amount, final long walletId, final long destId,
                     final long categoryId, final long fee, final String note, final long time, final long now) {
        check(amount > 0 && amount <= MAX_AMOUNT, "Nominal harus lebih dari 0");
        check(walletId > 0, "Pilih dompet");
        final boolean transfer = TRANSFER.equals(type);
        if (transfer) {
            check(destId > 0, "Pilih dompet tujuan");
            check(destId != walletId, "Dompet asal dan tujuan tidak boleh sama");
            check(fee >= 0 && fee <= MAX_AMOUNT, "Biaya admin tidak valid");
        } else {
            check(categoryId > 0, "Pilih kategori");
        }
        check(note.length() <= 200, "Catatan maksimal 200 karakter");
        db.tx(new Runnable() { public void run() {
            long oldFee = id == 0 ? 0 : feeIdOf(id);
            Long dest = transfer ? destId : null, cat = transfer ? null : categoryId;
            long rowId = id;
            if (id == 0)
                rowId = db.insert("INSERT INTO transactions(type,amount,wallet_id,destination_wallet_id,category_id,note,"
                    + "transaction_timestamp,created_at,updated_at) VALUES(?,?,?,?,?,?,?,?,?)",
                    type, amount, walletId, dest, cat, note, time, now, now);
            else
                db.exec("UPDATE transactions SET type=?,amount=?,wallet_id=?,destination_wallet_id=?,category_id=?,note=?,"
                    + "transaction_timestamp=?,updated_at=?,linked_fee_transaction_id=NULL WHERE id=?",
                    type, amount, walletId, dest, cat, note, time, now, id);
            if (oldFee > 0) db.exec("DELETE FROM transactions WHERE id=?", oldFee);
            if (transfer && fee > 0) {
                long feeId = db.insert("INSERT INTO transactions(type,amount,wallet_id,category_id,note,"
                    + "transaction_timestamp,created_at,updated_at) VALUES('EXPENSE',?,?,"
                    + "(SELECT id FROM categories WHERE name='Biaya Admin' AND is_system=1),?,?,?,?)",
                    fee, walletId, "Biaya admin transfer", time, now, now);
                db.exec("UPDATE transactions SET linked_fee_transaction_id=? WHERE id=?", feeId, rowId);
            }
        }});
    }

    public void delete(final long id) {
        db.tx(new Runnable() { public void run() {
            long fee = feeIdOf(id);
            // Jika yang dihapus baris biaya admin, lepaskan tautan dari transfernya.
            db.exec("UPDATE transactions SET linked_fee_transaction_id=NULL WHERE linked_fee_transaction_id=?", id);
            db.exec("DELETE FROM transactions WHERE id=?", id);
            if (fee > 0) db.exec("DELETE FROM transactions WHERE id=?", fee);
        }});
    }

    private long feeIdOf(long id) {
        List<Object[]> r = db.query("SELECT linked_fee_transaction_id FROM transactions WHERE id=?", id);
        return r.isEmpty() ? 0 : num(r.get(0)[0]);
    }

    private static final String SELECT =
        "SELECT t.id,t.type,t.amount,t.wallet_id,t.destination_wallet_id,t.category_id,t.linked_fee_transaction_id,"
        + "t.transaction_timestamp,t.note,w.name,d.name,c.name,c.icon_key,f.amount,p.id FROM transactions t"
        + " JOIN wallets w ON w.id=t.wallet_id LEFT JOIN wallets d ON d.id=t.destination_wallet_id"
        + " LEFT JOIN categories c ON c.id=t.category_id LEFT JOIN transactions f ON f.id=t.linked_fee_transaction_id"
        + " LEFT JOIN transactions p ON p.linked_fee_transaction_id=t.id";

    private List<Tx> read(String tail, Object... args) {
        List<Tx> out = new ArrayList<Tx>();
        for (Object[] r : db.query(SELECT + tail, args)) {
            Tx t = new Tx();
            t.id = num(r[0]); t.type = (String) r[1]; t.amount = num(r[2]); t.walletId = num(r[3]); t.destId = num(r[4]);
            t.categoryId = num(r[5]); t.feeId = num(r[6]); t.time = num(r[7]); t.note = (String) r[8];
            t.wallet = (String) r[9]; t.dest = (String) r[10]; t.category = (String) r[11]; t.icon = (String) r[12];
            t.fee = num(r[13]); t.parentId = num(r[14]);
            out.add(t);
        }
        return out;
    }

    public Tx get(long id) {
        List<Tx> r = read(" WHERE t.id=?", id);
        return r.isEmpty() ? null : r.get(0);
    }

    public List<Tx> list(Filter f, int limit) {
        StringBuilder w = new StringBuilder(" WHERE 1=1");
        List<Object> a = new ArrayList<Object>();
        if (f.type != null) { w.append(" AND t.type=?"); a.add(f.type); }
        if (f.walletId > 0) { w.append(" AND (t.wallet_id=? OR t.destination_wallet_id=?)"); a.add(f.walletId); a.add(f.walletId); }
        if (f.categoryId > 0) { w.append(" AND t.category_id=?"); a.add(f.categoryId); }
        if (f.from > 0) { w.append(" AND t.transaction_timestamp>=?"); a.add(f.from); }
        if (f.to > 0) { w.append(" AND t.transaction_timestamp<?"); a.add(f.to); }
        if (f.text != null && f.text.trim().length() > 0) {
            String q = "%" + f.text.trim().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
            w.append(" AND (t.note LIKE ? ESCAPE '\\' OR c.name LIKE ? ESCAPE '\\')"); a.add(q); a.add(q);
        }
        w.append(" ORDER BY t.transaction_timestamp DESC, t.id DESC");
        if (limit > 0) w.append(" LIMIT ").append(limit);
        return read(w.toString(), a.toArray());
    }

    /** {pemasukan, pengeluaran} pada [from,to). Transfer tidak dihitung. */
    public long[] summary(long from, long to) {
        Object[] r = db.query("SELECT COALESCE(SUM(CASE WHEN type='INCOME' THEN amount END),0),"
            + "COALESCE(SUM(CASE WHEN type='EXPENSE' THEN amount END),0) FROM transactions"
            + " WHERE transaction_timestamp>=? AND transaction_timestamp<?", from, to).get(0);
        return new long[]{num(r[0]), num(r[1])};
    }

    static long num(Object o) { return o == null ? 0 : ((Number) o).longValue(); }
    static void check(boolean ok, String msg) { if (!ok) throw new IllegalArgumentException(msg); }
}
