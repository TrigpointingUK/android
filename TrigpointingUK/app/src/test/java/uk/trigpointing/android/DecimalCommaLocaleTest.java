package uk.trigpointing.android;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.database.Cursor;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import java.util.Locale;

import uk.trigpointing.android.mapping.BoundingBox;
import uk.trigpointing.android.types.Condition;
import uk.trigpointing.android.types.Trig;

/** Many languages write 54.45 as 54,45, which must not reach the database. */
@RunWith(RobolectricTestRunner.class)
public class DecimalCommaLocaleTest {
    private Locale originalLocale;

    @Before
    public void setUp() {
        originalLocale = Locale.getDefault();
        Locale.setDefault(Locale.GERMANY);
        TestDatabase.reset();
    }

    @After
    public void tearDown() {
        TestDatabase.reset();
        Locale.setDefault(originalLocale);
    }

    @Test
    public void mapFindsTrigpointsNearestTheCentreFirst() {
        DbHelper db = new DbHelper(RuntimeEnvironment.getApplication());
        db.open();
        createTrig(db, 1, "Far", 54.60, -3.40);
        createTrig(db, 2, "Near", 54.45, -3.21);

        try (Cursor c = db.fetchTrigMapList(new BoundingBox(54.7, -2.9, 54.2, -3.5))) {
            assertEquals(2, c.getCount());
            assertTrue(c.moveToFirst());
            assertEquals("Near", c.getString(c.getColumnIndexOrThrow(DbHelper.TRIG_NAME)));
        }
    }

    private static void createTrig(DbHelper db, long id, String name, double lat, double lon) {
        db.createTrig(id, name, "TP" + id, lat, lon, "", Trig.Physical.PILLAR, Condition.GOOD,
                Condition.TRIGNOTLOGGED, Trig.Current.NONE, Trig.Historic.UNKNOWN, "Pillar", "Pillar", "");
    }
}
