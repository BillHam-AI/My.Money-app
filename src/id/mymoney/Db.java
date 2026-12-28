package id.mymoney;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.database.sqlite.SQLiteStatement;
import java.util.ArrayList;
import java.util.List;

public class Db extends SQLiteOpenHelper implements Store {
    private SQLiteDatabase creating;

    public Db(Context c) { super(c, "mymoney.db", null, 1); }

    @Override public void onConfigure(SQLiteDatabase db) { db.setForeignKeyConstraintsEnabled(true); }

    @Override public void onCreate(SQLiteDatabase db) {
        creating = db;
        new Ledger(this).create(System.currentTimeMillis());
        creating = null;
    }

    @Override public void onUpgrade(SQLiteDatabase db, int oldV, int newV) { }

    private SQLiteDatabase db() { return creating != null ? creating : getWritableDatabase(); }

    private SQLiteStatement prepare(String sql, Object[] args) {
        SQLiteStatement s = db().compileStatement(sql);
        for (int i = 0; i < args.length; i++) {
            if (args[i] == null) s.bindNull(i + 1);
            else if (args[i] instanceof Number) s.bindLong(i + 1, ((Number) args[i]).longValue());
            else s.bindString(i + 1, args[i].toString());
        }
        return s;
    }

    public long insert(String sql, Object... args) {
        SQLiteStatement s = prepare(sql, args);
        try { return s.executeInsert(); } finally { s.close(); }
    }

    public void exec(String sql, Object... args) {
        SQLiteStatement s = prepare(sql, args);
        try { s.execute(); } finally { s.close(); }
    }

    public List<Object[]> query(String sql, Object... args) {
        String[] a = new String[args.length];
        for (int i = 0; i < a.length; i++) a[i] = String.valueOf(args[i]);
        List<Object[]> out = new ArrayList<Object[]>();
        Cursor c = db().rawQuery(sql, a);
        try {
            while (c.moveToNext()) {
                Object[] r = new Object[c.getColumnCount()];
                for (int i = 0; i < r.length; i++) {
                    int t = c.getType(i);
                    r[i] = t == Cursor.FIELD_TYPE_NULL ? null : t == Cursor.FIELD_TYPE_INTEGER ? (Object) c.getLong(i) : c.getString(i);
                }
                out.add(r);
            }
        } finally { c.close(); }
        return out;
    }

    public void tx(Runnable body) {
        SQLiteDatabase d = db();
        d.beginTransaction();
        try { body.run(); d.setTransactionSuccessful(); } finally { d.endTransaction(); }
    }
}
