package uk.trigpointing.android.marks;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static uk.trigpointing.android.marks.MarkOp.ADD;
import static uk.trigpointing.android.marks.MarkOp.REMOVE;

import android.content.Context;
import android.database.DatabaseUtils;
import android.database.sqlite.SQLiteDatabase;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import java.io.File;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

import uk.trigpointing.android.DbHelper;
import uk.trigpointing.android.TestDatabase;

@RunWith(RobolectricTestRunner.class)
public class MarksStoreTest {
    private static final int USER = 42;
    private static final int OTHER_USER = 43;

    private Context context;
    private DbHelper db;

    @Before
    public void setUp() {
        TestDatabase.reset();
        context = RuntimeEnvironment.getApplication();
    }

    @After
    public void tearDown() {
        TestDatabase.reset();
    }

    private MarksStore open() {
        db = new DbHelper(context);
        db.open();
        return db.marks();
    }

    private static Set<Long> ids(Long... ids) {
        return new HashSet<>(Arrays.asList(ids));
    }

    /** Put the store in the state it's in after a sync that left these trigs marked. */
    private static void synced(MarksStore store, Long... marks) {
        MarksStore.Snapshot snapshot = store.beginSync(USER, () -> true);
        assertTrue(store.finishSync(USER, () -> true, snapshot, ids(marks), ids()));
    }

    @Test
    public void markingAndUnmarkingQueuesChanges() {
        MarksStore store = open();
        synced(store, 5L);

        db.setMarkedTrig(1, true);
        db.setMarkedTrig(5, false);

        assertTrue(db.isMarkedTrig(1));
        assertFalse(db.isMarkedTrig(5));
        assertEquals(ADD, store.pending().get(1L));
        assertEquals(REMOVE, store.pending().get(5L));
        assertEquals(1, store.countUnsavedMarks());
        assertEquals(1, store.countUnsentRemovals());
    }

    @Test
    public void oppositeUnsentChangesCancelOut() {
        MarksStore store = open();
        synced(store, 5L);

        db.setMarkedTrig(1, true);
        db.setMarkedTrig(1, false);
        db.setMarkedTrig(5, false);
        db.setMarkedTrig(5, true);

        assertTrue(store.pending().isEmpty());
        assertEquals(ids(5L), store.marks());
    }

    @Test
    public void settingTheSameStateAgainQueuesNothing() {
        MarksStore store = open();
        synced(store, 5L);

        db.setMarkedTrig(5, true);
        db.setMarkedTrig(6, false);

        assertTrue(store.pending().isEmpty());
    }

    @Test
    public void changesThatMayHaveBeenSentAreReversedNotCancelled() {
        MarksStore store = open();
        synced(store);
        db.setMarkedTrig(1, true);
        store.beginSync(USER, () -> true); // and the response never arrives

        db.setMarkedTrig(1, false);
        assertEquals(REMOVE, store.pending().get(1L));
        db.setMarkedTrig(1, true);
        assertEquals(ADD, store.pending().get(1L));
    }

    @Test
    public void beforeTheFirstSyncEveryMarkCountsAsUnsaved() {
        MarksStore store = open();
        db.setMarkedTrig(1, true);
        db.setMarkedTrig(2, true);
        assertEquals(2, store.countUnsavedMarks());
        assertEquals(0, store.countUnsentRemovals());
    }

    @Test
    public void unownedMarksAreAdoptedButAnotherUsersAreCleared() {
        MarksStore store = open();
        db.setMarkedTrig(1, true);
        store.claimFor(USER, () -> true);
        assertEquals(ids(1L), store.marks());

        store.claimFor(OTHER_USER, () -> true);
        assertTrue(store.marks().isEmpty());
        assertTrue(store.pending().isEmpty());
        assertFalse(store.isFirstSyncDone());
        assertEquals(Integer.valueOf(OTHER_USER), store.ownerId());
    }

    @Test
    public void aResponseArrivingAfterLogoutIsDiscarded() {
        MarksStore store = open();
        MarksStore.Snapshot snapshot = store.beginSync(USER, () -> true);
        db.clearUserLogs();

        assertFalse(store.finishSync(USER, () -> true, snapshot, ids(1L), ids()));
        assertTrue(store.marks().isEmpty());
        assertNull(store.beginSync(USER, () -> false));
        assertNull(store.ownerId());
    }

    @Test
    public void upgradingFromVersion13KeepsMarksWithNoOwner() {
        File path = context.getDatabasePath("trigpointinguk");
        path.getParentFile().mkdirs();
        try (SQLiteDatabase old = SQLiteDatabase.openOrCreateDatabase(path, null)) {
            old.execSQL("create table trig (_id integer primary key, name text)");
            old.execSQL("create table log (_id integer primary key, comment text)");
            old.execSQL("create table photo (_id integer primary key, name text)");
            old.execSQL("create table mark (_id integer primary key)");
            old.execSQL("insert into trig values (1, 'Old')");
            old.execSQL("insert into log values (1, 'Unsent log')");
            old.execSQL("insert into photo values (1, 'Unsent photo')");
            old.execSQL("insert into mark values (101), (102)");
            old.setVersion(13);
        }

        MarksStore store = open();

        assertEquals(14, db.mDb.getVersion());
        assertEquals(ids(101L, 102L), store.marks());
        assertNull(store.ownerId());
        assertFalse(store.isFirstSyncDone());
        assertEquals(Collections.emptyMap(), store.pending());
        assertEquals(1, DatabaseUtils.queryNumEntries(db.mDb, "log"));
        assertEquals(1, DatabaseUtils.queryNumEntries(db.mDb, "photo"));
        assertEquals("trigs are downloaded afresh", 0, DatabaseUtils.queryNumEntries(db.mDb, "trig"));
        assertTrue(store.beginSync(USER, () -> true).firstSync);
    }
}
