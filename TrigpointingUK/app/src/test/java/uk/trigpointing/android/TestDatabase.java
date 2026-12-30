package uk.trigpointing.android;

import org.robolectric.util.ReflectionHelpers;


/** DbHelper shares one connection between all users, so it has to be reset between tests. */
public final class TestDatabase {
    private TestDatabase() {}

    public static void reset() {
        android.database.sqlite.SQLiteOpenHelper helper =
                ReflectionHelpers.getStaticField(DbHelper.class, "sDbHelper");
        if (helper != null) {
            helper.close();
        }
        ReflectionHelpers.setStaticField(DbHelper.class, "sDbHelper", null);
        ReflectionHelpers.setStaticField(DbHelper.class, "sOpenCount", 0);
    }
}
