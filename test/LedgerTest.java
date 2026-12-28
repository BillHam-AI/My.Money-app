import id.mymoney.*;
import java.sql.*;
import java.util.*;

public class LedgerTest {
    static class Jdbc implements Store {
        Connection c;
        boolean failOnFee;
        Jdbc() throws Exception { c = DriverManager.getConnection("jdbc:sqlite::memory:"); exec("PRAGMA foreign_keys=ON"); }
        PreparedStatement p(String s, Object[] a, boolean asText) throws Exception {
            PreparedStatement st = c.prepareStatement(s);
            for (int i = 0; i < a.length; i++) st.setObject(i + 1, asText && a[i] != null ? String.valueOf(a[i]) : a[i]);
            return st;
        }
        public long insert(String s, Object... a) {
            if (failOnFee && s.contains("'EXPENSE'")) throw new RuntimeException("gagal disengaja");
            exec(s, a);
            return ((Number) query("SELECT last_insert_rowid()").get(0)[0]).longValue();
        }
        public void exec(String s, Object... a) {
            try { p(s, a, false).execute(); } catch (Exception e) { throw new RuntimeException(e); }
        }
        public List<Object[]> query(String s, Object... a) {
            try {
                ResultSet r = p(s, a, true).executeQuery(); // sama seperti rawQuery Android
                List<Object[]> out = new ArrayList<>();
                int n = r.getMetaData().getColumnCount();
                while (r.next()) { Object[] row = new Object[n]; for (int i = 0; i < n; i++) row[i] = r.getObject(i + 1); out.add(row); }
                return out;
            } catch (Exception e) { throw new RuntimeException(e); }
        }
        public void tx(Runnable b) {
            try {
                c.setAutoCommit(false);
                try { b.run(); c.commit(); } catch (RuntimeException e) { c.rollback(); throw e; }
                finally { c.setAutoCommit(true); }
            } catch (SQLException e) { throw new RuntimeException(e); }
        }
    }
    static int n;
    static void eq(long want, long got) { n++; if (want != got) throw new AssertionError("#" + n + " want " + want + " got " + got); }
    static void fails(Runnable r) { n++; try { r.run(); } catch (RuntimeException e) { return; } throw new AssertionError("#" + n + " harus gagal"); }
    static long bal(Ledger l, long id) { for (Ledger.Wallet w : l.wallets(false)) if (w.id == id) return w.balance; return -1; }

    public static void main(String[] args) throws Exception {
        Jdbc db = new Jdbc();
        final Ledger l = new Ledger(db);
        l.create(1);
        final long cash = l.wallets(false).get(0).id;
        final long bca = l.saveWallet(0, "BCA", "BANK", 500000, "#000000", 1);
        final long gopay = l.saveWallet(0, "GoPay", "EWALLET", 0, "#000000", 1);
        long food = l.categories("EXPENSE", false).get(0).id, salary = l.categories("INCOME", false).get(0).id;
        eq(8, l.categories("EXPENSE", false).size()); eq(5, l.categories("INCOME", false).size());

        l.save(0, "INCOME", 1000000, bca, 0, salary, 0, "gaji", 100, 1);
        l.save(0, "EXPENSE", 20000, cash, 0, food, 0, "kopi 100%", 101, 1);
        l.save(0, "TRANSFER", 100000, bca, gopay, 0, 1000, "topup", 102, 1);
        eq(1399000, bal(l, bca)); eq(100000, bal(l, gopay)); eq(-20000, bal(l, cash));
        eq(1479000, l.totalBalance());
        long[] s = l.summary(0, 1000); eq(1000000, s[0]); eq(21000, s[1]); // transfer tidak dihitung

        Ledger.Filter f = new Ledger.Filter(); f.type = "TRANSFER";
        final long tid = l.list(f, 0).get(0).id;
        l.save(tid, "TRANSFER", 200000, bca, cash, 0, 2500, "edit", 102, 2);
        eq(1297500, bal(l, bca)); eq(0, bal(l, gopay)); eq(180000, bal(l, cash)); eq(22500, l.summary(0, 1000)[1]);
        eq(4, l.list(new Ledger.Filter(), 0).size()); // biaya lama tidak tertinggal

        db.failOnFee = true; // atomik: gagal di biaya admin -> tidak ada yang berubah
        fails(new Runnable() { public void run() { l.save(tid, "TRANSFER", 999, bca, gopay, 0, 5, "", 102, 3); } });
        db.failOnFee = false;
        eq(1297500, bal(l, bca)); eq(180000, bal(l, cash)); eq(2500, l.get(tid).fee);

        long feeId = l.get(tid).feeId;
        eq(tid, l.get(feeId).parentId);
        l.delete(tid);
        eq(1500000, bal(l, bca)); eq(-20000, bal(l, cash)); eq(20000, l.summary(0, 1000)[1]); eq(2, l.list(new Ledger.Filter(), 0).size());

        fails(new Runnable() { public void run() { l.save(0, "TRANSFER", 1, bca, bca, 0, 0, "", 1, 1); } });
        fails(new Runnable() { public void run() { l.save(0, "EXPENSE", 0, bca, 0, 1, 0, "", 1, 1); } });
        fails(new Runnable() { public void run() { l.deleteWallet(bca); } });
        l.deleteWallet(gopay); eq(2, l.wallets(false).size());
        l.archiveWallet(cash, true); eq(1500000, l.totalBalance());
        fails(new Runnable() { public void run() { l.archiveWallet(bca, true); } });

        long custom = l.saveCategory(0, "Kopi", "EXPENSE", "");
        l.save(0, "EXPENSE", 5000, bca, 0, custom, 0, "", 200, 1);
        l.archiveCategory(custom);
        Ledger.Filter q = new Ledger.Filter(); q.text = "kopi";
        eq(2, l.list(q, 0).size());
        q.text = "%"; eq(1, l.list(q, 0).size());
        Ledger.Filter d = new Ledger.Filter(); d.from = 101; d.to = 200; eq(1, l.list(d, 0).size());
        Ledger.Filter w = new Ledger.Filter(); w.walletId = bca; eq(2, l.list(w, 0).size());
        System.out.println("LULUS " + n + " pengecekan");
    }
}
