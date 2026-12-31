package uk.trigpointing.android;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.util.ReflectionHelpers;

import uk.trigpointing.android.types.Condition;
import uk.trigpointing.android.types.Trig;

@RunWith(RobolectricTestRunner.class)
public class DbHelperGridrefTest {
    private Context context;

    @Before
    public void setUp() {
        resetSharedConnection();
        context = RuntimeEnvironment.getApplication();
    }

    @After
    public void tearDown() {
        resetSharedConnection();
    }

    /** DbHelper shares one connection between all users, so it has to be reset between tests. */
    private static void resetSharedConnection() {
        SQLiteOpenHelper helper = ReflectionHelpers.getStaticField(DbHelper.class, "sDbHelper");
        if (helper != null) {
            helper.close();
        }
        ReflectionHelpers.setStaticField(DbHelper.class, "sDbHelper", null);
        ReflectionHelpers.setStaticField(DbHelper.class, "sOpenCount", 0);
    }

    private DbHelper open() {
        DbHelper db = new DbHelper(context);
        db.open();
        return db;
    }

    private static void assertStored(DbHelper db, long id, double lat, double lon, String gridref) {
        db.createTrig(id, "Name", "TP" + id, lat, lon, gridref, Trig.Physical.PILLAR, Condition.GOOD,
                Condition.TRIGNOTLOGGED, Trig.Current.NONE, Trig.Historic.UNKNOWN, "Pillar", "Pillar", "");
        try (Cursor c = db.fetchTrigInfo(id)) {
            assertTrue(c.moveToFirst());
            assertEquals(gridref, c.getString(c.getColumnIndexOrThrow(DbHelper.TRIG_GRIDREF)));
        }
    }

    @Test
    public void gridrefsAreStoredAsSentByTheServer() {
        DbHelper db = open();
        assertStored(db, 17890, 52.75544, -2.39165, "SJ 73664 17606");
        assertStored(db, 7335, 52.96714, -6.46464, "T 03208 91776");
    }

    @Test
    public void upgradingAnOlderDatabaseAddsTheGridrefAndForcesADownload() {
        // Create the current database, then make it look like version 13
        DbHelper db = open();
        db.setMarkedTrig(5, true);
        String path = db.mDb.getPath();
        resetSharedConnection();
        try (SQLiteDatabase old = SQLiteDatabase.openDatabase(
                path, null, SQLiteDatabase.OPEN_READWRITE)) {
            old.execSQL("drop table trig");
            old.execSQL("create table trig (_id integer primary key, name text)");
            old.execSQL("insert into trig values (1, 'Fetlar')");
            old.setVersion(13);
        }

        db = open();
        assertFalse(db.isTrigTablePopulated());
        assertTrue(db.isMarkedTrig(5));
        assertStored(db, 1, 60.62025, -0.86484, "HU 62228 93520");
    }
}
