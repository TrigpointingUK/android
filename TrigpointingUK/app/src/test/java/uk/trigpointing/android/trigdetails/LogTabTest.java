package uk.trigpointing.android.trigdetails;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Intent;
import android.database.Cursor;
import android.os.Looper;
import android.widget.EditText;

import androidx.appcompat.app.AlertDialog;

import com.google.android.material.tabs.TabLayout;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.ShadowDialog;

import uk.trigpointing.android.DbHelper;
import uk.trigpointing.android.R;
import uk.trigpointing.android.TestDatabase;
import uk.trigpointing.android.types.Condition;
import uk.trigpointing.android.types.Trig;

/** The log tab holds logs that haven't been sent yet, so mustn't lose or change them. */
@RunWith(RobolectricTestRunner.class)
public class LogTabTest {
    private static final long TRIG_ID = 17890;
    private static final int LOG_TAB = 4;
    private static final int INFO_TAB = 0;

    private DbHelper db;
    private ActivityController<TrigDetailsActivity> screen;

    @Before
    public void setUp() {
        TestDatabase.reset();
        db = new DbHelper(RuntimeEnvironment.getApplication());
        db.open();
        db.createTrig(TRIG_ID, "Aston Hill", "TP17890", 52.75544, -2.39165, "SJ 73664 17606", Trig.Physical.PILLAR,
                Condition.GOOD, Condition.TRIGNOTLOGGED, Trig.Current.NONE, Trig.Historic.UNKNOWN, "Pillar", "Pillar", "");
        db.createLog(TRIG_ID, 2026, 11, 20, 1, 3, 15, "SJ 73664 17606", "S1234", Condition.GOOD, 7, "Windy", 0, 0);

        Intent intent = new Intent().putExtra(DbHelper.TRIG_ID, TRIG_ID);
        screen = Robolectric.buildActivity(TrigDetailsActivity.class, intent).setup();
        openTab(LOG_TAB);
    }

    @After
    public void tearDown() {
        db.close();
        TestDatabase.reset();
    }

    private void openTab(int position) {
        TabLayout tabs = screen.get().findViewById(R.id.trig_tabs);
        tabs.selectTab(tabs.getTabAt(position));
        shadowOf(Looper.getMainLooper()).idle();
    }

    private void leave() {
        screen.pause().stop().destroy();
    }

    private AlertDialog unsavedLogDialog() {
        return (AlertDialog) ShadowDialog.getLatestDialog();
    }

    @Test
    public void openingALogKeepsItsTime() {
        leave();

        try (Cursor log = db.fetchLog(TRIG_ID)) {
            assertEquals(3, log.getInt(log.getColumnIndexOrThrow(DbHelper.LOG_HOUR)));
            assertEquals(15, log.getInt(log.getColumnIndexOrThrow(DbHelper.LOG_MINUTES)));
        }
    }

    @Test
    public void editsAreSavedOnLeaving() {
        ((EditText) screen.get().findViewById(R.id.logComment)).setText("Sunny");
        leave();

        try (Cursor log = db.fetchLog(TRIG_ID)) {
            assertEquals("Sunny", log.getString(log.getColumnIndexOrThrow(DbHelper.LOG_COMMENT)));
        }
    }

    @Test
    public void deletedLogStaysDeleted() {
        openTab(INFO_TAB);
        assertNotNull(unsavedLogDialog());
        unsavedLogDialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        shadowOf(Looper.getMainLooper()).idle();
        assertNull(db.fetchLog(TRIG_ID));

        leave();
        assertNull(db.fetchLog(TRIG_ID));
    }

    @Test
    public void backAsksAboutAnUnsentLog() {
        screen.get().getOnBackPressedDispatcher().onBackPressed();

        assertTrue(unsavedLogDialog().isShowing());
        assertFalse(screen.get().isFinishing());
    }

    @Test
    public void logTabIsStillOpenAfterRecreation() {
        screen.recreate();
        shadowOf(Looper.getMainLooper()).idle();

        TabLayout tabs = screen.get().findViewById(R.id.trig_tabs);
        assertEquals(LOG_TAB, tabs.getSelectedTabPosition());
        assertEquals("Windy", ((EditText) screen.get().findViewById(R.id.logComment)).getText().toString());
    }
}
