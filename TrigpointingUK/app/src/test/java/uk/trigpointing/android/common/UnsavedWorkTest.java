package uk.trigpointing.android.common;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import android.content.Context;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import java.util.Collections;

import uk.trigpointing.android.DbHelper;
import uk.trigpointing.android.TestDatabase;
import uk.trigpointing.android.marks.MarksStore;
import uk.trigpointing.android.types.Condition;
import uk.trigpointing.android.types.PhotoSubject;

@RunWith(RobolectricTestRunner.class)
public class UnsavedWorkTest {
    private static final String LOST = "These will be permanently lost if you log out now:\n";
    private static final String SYNC_FIRST = "\nTo keep them, cancel and sync first.";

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

    private void addLog(long trigId) {
        db.createLog(trigId, 2026, 1, 1, 0, 0, 0, "", "", Condition.GOOD, 5, "", 0, 0);
    }

    private void addPhoto(long trigId) {
        db.createPhoto(trigId, "", "", "icon.jpg", "photo.jpg", PhotoSubject.TRIGPOINT, 1);
    }

    @Test
    public void noLogoutWarningWhenNothingIsUnsaved() {
        assertNull(UnsavedWork.describeForLogout(context));
    }

    @Test
    public void noLogoutWarningForSavedMarks() {
        MarksStore store = db.marks();
        MarksStore.Snapshot snapshot = store.beginSync(42, () -> true);
        store.finishSync(42, () -> true, snapshot, Collections.singleton(1L), Collections.emptySet());
        assertNull(UnsavedWork.describeForLogout(context));
    }

    @Test
    public void warnsAboutUnsentLogOnItsOwn() {
        addLog(1);
        assertEquals(LOST + "• 1 log not sent to TrigpointingUK yet\n" + SYNC_FIRST,
                UnsavedWork.describeForLogout(context));
    }

    @Test
    public void warnsAboutUnsentPhotoWhoseLogWasSent() {
        addPhoto(1);
        assertEquals(LOST + "• 1 photo not sent to TrigpointingUK yet\n" + SYNC_FIRST,
                UnsavedWork.describeForLogout(context));
    }

    @Test
    public void listsEverythingUnsaved() {
        MarksStore store = db.marks();
        MarksStore.Snapshot snapshot = store.beginSync(42, () -> true);
        store.finishSync(42, () -> true, snapshot, Collections.singleton(1L), Collections.emptySet());
        db.setMarkedTrig(1, false);
        db.setMarkedTrig(2, true);
        addLog(1);
        addLog(2);
        addPhoto(1);
        addPhoto(1);
        addPhoto(2);
        assertEquals(LOST
                        + "• 2 logs not sent to TrigpointingUK yet\n"
                        + "• 3 photos not sent to TrigpointingUK yet\n"
                        + "• 1 mark not saved to your TrigpointingUK account yet\n"
                        + "• 1 trigpoint you unmarked, which will be marked again\n"
                        + SYNC_FIRST,
                UnsavedWork.describeForLogout(context));
    }
}
