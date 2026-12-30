package uk.trigpointing.android.marks;

import org.robolectric.util.ReflectionHelpers;

import uk.trigpointing.android.DbHelper;

/** DbHelper shares one connection between all users, so it has to be reset between tests. */
final class TestDatabase {
    private TestDatabase() {}

    static void reset() {
        android.database.sqlite.SQLiteOpenHelper helper =
                ReflectionHelpers.getStaticField(DbHelper.class, "sDbHelper");
        if (helper != null) {
            helper.close();
        }
        ReflectionHelpers.setStaticField(DbHelper.class, "sDbHelper", null);
        ReflectionHelpers.setStaticField(DbHelper.class, "sOpenCount", 0);
    }
}
