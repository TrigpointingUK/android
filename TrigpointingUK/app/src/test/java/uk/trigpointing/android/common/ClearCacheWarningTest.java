package uk.trigpointing.android.common;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

import uk.trigpointing.android.DbHelper;
import uk.trigpointing.android.TestDatabase;
import uk.trigpointing.android.marks.MarksStore;

@RunWith(RobolectricTestRunner.class)
public class ClearCacheWarningTest {
    private Context context;
    private DbHelper db;

    @Before
    public void setUp() {
        TestDatabase.reset();
        context = RuntimeEnvironment.getApplication();
        db = new DbHelper(context);
        db.open();
    }

    @After
    public void tearDown() {
        TestDatabase.reset();
    }

    private void assertLists(String text) {
        String message = ClearCacheWarning.describe(context);
        assertTrue(message, message.contains(text));
    }

    @Test
    public void listsUnsavedMarksSeparatelyFromSavedOnes() {
        Set<Long> server = new HashSet<>();
        Collections.addAll(server, 1L, 2L, 3L);
        MarksStore store = db.marks();
        MarksStore.Snapshot snapshot = store.beginSync(42, () -> true);
        store.finishSync(42, () -> true, snapshot, server, Collections.emptySet());
        db.setMarkedTrig(9, true);
        db.setMarkedTrig(3, false);

        assertLists("• 1 mark not saved");
        assertLists("• 1 trigpoint you unmarked");
        assertLists("• 2 marks saved");
    }

    @Test
    public void listsUnsentLogs() {
        db.mDb.execSQL("insert into log (_id, year, month, day, sendtime, hour, minutes, gridref, fb, condition,"
                + " score, comment, flagadmins, flagusers) values (1, 2026, 1, 1, 0, 0, 0, '', '', 'G', 5, '', 0, 0)");
        assertLists("• 1 log not sent");
    }

    @Test
    public void saysNothingWillBeLostWhenNothingIsUnsaved() {
        assertFalse(ClearCacheWarning.describe(context).contains(
                context.getString(uk.trigpointing.android.R.string.clear_cache_lost)));
    }
}
