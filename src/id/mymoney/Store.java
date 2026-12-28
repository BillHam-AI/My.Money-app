package id.mymoney;

import java.util.List;

/** Akses SQL minimal agar Ledger bisa diuji di JVM. Semua angka berupa Long. */
public interface Store {
    long insert(String sql, Object... args);
    void exec(String sql, Object... args);
    List<Object[]> query(String sql, Object... args);
    void tx(Runnable body);
}
