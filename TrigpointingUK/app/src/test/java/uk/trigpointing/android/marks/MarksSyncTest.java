package uk.trigpointing.android.marks;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static uk.trigpointing.android.marks.MarkOp.ADD;
import static uk.trigpointing.android.marks.MarkOp.REMOVE;

import com.google.gson.Gson;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import uk.trigpointing.android.DbHelper;
import uk.trigpointing.android.TestDatabase;
import uk.trigpointing.android.api.TrigApiClient.MarksSyncException;
import uk.trigpointing.android.api.TrigApiClient.MarksSyncRequest;
import uk.trigpointing.android.api.TrigApiClient.MarksSyncResponse;
import uk.trigpointing.android.api.TrigApiClient.SkippedMark;

@RunWith(RobolectricTestRunner.class)
public class MarksSyncTest {
    private static final int USER = 42;
    private static final int OTHER_USER = 43;

    /** Behaves as the API contract describes. */
    private static class FakeServer implements MarksSync.Api, MarksSync.Session {
        final Set<Long> list = new TreeSet<>();
        final Set<Long> unknownTrigs = new HashSet<>();
        final List<List<Long>> added = new ArrayList<>();
        final List<List<Long>> removed = new ArrayList<>();
        int userId = USER;
        int capacity = 1000;
        boolean canHaveList = true;
        int failWithStatus = -1;
        boolean loseResponse;
        Runnable duringRequest = () -> {};

        @Override
        public MarksSyncResponse sync(List<Long> add, List<Long> remove) throws MarksSyncException {
            if (failWithStatus >= 0) {
                throw new MarksSyncException(failWithStatus, "HTTP " + failWithStatus);
            }
            added.add(new ArrayList<>(add));
            removed.add(new ArrayList<>(remove));
            MarksSyncResponse response = new MarksSyncResponse();
            response.skipped = new ArrayList<>();
            list.removeAll(remove);
            for (Long id : add) {
                if (!canHaveList) {
                    skip(response, id, "no_default_list");
                } else if (unknownTrigs.contains(id)) {
                    skip(response, id, "unknown_trig");
                } else if (!list.contains(id) && list.size() >= capacity) {
                    skip(response, id, "list_full");
                } else {
                    list.add(id);
                }
            }
            response.trig_ids = new ArrayList<>(list);
            duringRequest.run();
            if (loseResponse) {
                throw new MarksSyncException(0, "timeout");
            }
            return response;
        }

        private static void skip(MarksSyncResponse response, long id, String reason) {
            SkippedMark skipped = new SkippedMark();
            skipped.trig_id = id;
            skipped.reason = reason;
            response.skipped.add(skipped);
        }

        @Override
        public int userId() {
            return userId;
        }

        @Override
        public boolean isSignedInAs(int id) {
            return id == userId;
        }
    }

    private final FakeServer server = new FakeServer();
    private DbHelper db;

    @Before
    public void setUp() {
        TestDatabase.reset();
        db = new DbHelper(RuntimeEnvironment.getApplication());
        db.open();
    }

    @After
    public void tearDown() {
        TestDatabase.reset();
    }

    private static Set<Long> ids(Long... ids) {
        return new HashSet<>(Arrays.asList(ids));
    }

    private MarksSync.Outcome sync() {
        return new MarksSync(db.marks(), server, server).sync();
    }

    private void mark(long... trigs) {
        for (long trig : trigs) {
            db.setMarkedTrig(trig, true);
        }
    }

    private void assertInSync(Long... expected) {
        assertEquals(MarksSync.Status.SYNCED, sync().status);
        assertEquals(ids(expected), db.marks().marks());
        assertEquals(ids(expected), server.list);
        assertTrue(db.marks().pending().isEmpty());
    }

    @Test
    public void firstSyncMergesAndNeverRemoves() {
        server.list.addAll(ids(1L, 2L, 3L));
        mark(3, 4);
        db.setMarkedTrig(1, true);
        db.setMarkedTrig(1, false);

        assertInSync(1L, 2L, 3L, 4L);
        assertEquals(Collections.singletonList(Collections.emptyList()), server.removed);
        assertTrue(db.marks().isFirstSyncDone());
    }

    @Test
    public void laterSyncsSendChangesAndFollowTheServer() {
        mark(1, 2);
        assertInSync(1L, 2L);
        server.list.remove(1L);  // unmarked on the website
        server.list.add(9L);     // marked on the website
        mark(3);
        db.setMarkedTrig(2, false);

        assertInSync(3L, 9L);
        assertEquals(Collections.singletonList(3L), server.added.get(1));
        assertEquals(Collections.singletonList(2L), server.removed.get(1));
    }

    @Test
    public void changesMadeDuringARequestAreKeptAndSentNextTime() {
        mark(1);
        assertInSync(1L);
        mark(2);
        server.duringRequest = () -> {
            db.setMarkedTrig(2, false);
            mark(3);
        };
        sync();
        assertEquals(ids(1L, 3L), db.marks().marks());
        assertEquals(REMOVE, db.marks().pending().get(2L));
        assertEquals(ADD, db.marks().pending().get(3L));

        server.duringRequest = () -> {};
        assertInSync(1L, 3L);
    }

    @Test
    public void unmarkingAfterALostResponseStillReachesTheServer() {
        assertInSync();
        mark(1);
        server.loseResponse = true;
        assertEquals(MarksSync.Status.FAILED, sync().status);
        assertEquals(ids(1L), server.list);

        db.setMarkedTrig(1, false);
        server.loseResponse = false;
        assertInSync();
    }

    @Test
    public void aFullListUnmarksWhatDidNotFitAndCountsIt() {
        server.capacity = 2;
        mark(1, 2, 3, 4);
        MarksSync.Outcome outcome = sync();
        assertEquals(2, outcome.listFullCount);
        assertEquals(ids(1L, 2L), db.marks().marks());
        assertEquals(0, db.marks().countUnsavedMarks());
        assertEquals(0, sync().listFullCount);
    }

    @Test
    public void withoutAListMarksAreKeptAndTheUserIsToldOnce() {
        server.canHaveList = false;
        mark(1, 2);
        assertTrue(sync().newlyWithoutList);
        assertEquals(ids(1L, 2L), db.marks().marks());
        assertEquals(2, db.marks().countUnsavedMarks());
        assertFalse(sync().newlyWithoutList);

        server.canHaveList = true;
        assertInSync(1L, 2L);
        server.canHaveList = false;
        mark(3);
        assertTrue("told again if it recurs", sync().newlyWithoutList);
    }

    @Test
    public void unknownTrigsAreDroppedSilently() {
        server.unknownTrigs.add(2L);
        mark(1, 2);
        MarksSync.Outcome outcome = sync();
        assertEquals(0, outcome.listFullCount);
        assertFalse(outcome.newlyWithoutList);
        assertInSync(1L);
    }

    @Test
    public void aMissingEndpointOrErrorLeavesEverythingAlone() {
        mark(1);
        server.failWithStatus = 404;
        assertEquals(MarksSync.Status.UNAVAILABLE, sync().status);
        server.failWithStatus = 401;
        assertEquals(MarksSync.Status.FAILED, sync().status);
        assertEquals(ids(1L), db.marks().marks());
        assertEquals(1, db.marks().countUnsavedMarks());
        assertFalse(db.marks().isFirstSyncDone());
    }

    @Test
    public void aResponseWithoutAListOfTrigsDoesNotWipeMarks() {
        mark(1);
        MarksSync sync = new MarksSync(db.marks(), (add, remove) -> new MarksSyncResponse(), server);
        assertEquals(MarksSync.Status.FAILED, sync.sync().status);
        assertEquals(ids(1L), db.marks().marks());
    }

    @Test
    public void anotherUsersMarksAreClearedNotMerged() {
        mark(1, 2);
        assertInSync(1L, 2L);
        mark(3);

        server.userId = OTHER_USER;
        server.list.clear();
        server.list.add(8L);
        assertInSync(8L);
    }

    @Test
    public void loggingOutDuringARequestDiscardsTheResponse() {
        mark(1);
        server.duringRequest = () -> {
            server.userId = 0;
            db.clearUserLogs();
        };
        assertEquals(MarksSync.Status.NOT_SIGNED_IN, sync().status);
        assertTrue(db.marks().marks().isEmpty());
        assertEquals(null, db.marks().ownerId());
    }

    @Test
    public void largeChangesAreSentInBatches() {
        server.capacity = Integer.MAX_VALUE;
        int count = MarksSync.MAX_IDS_PER_REQUEST + 1;
        db.mDb.execSQL("with recursive n(i) as (select 1 union all select i + 1 from n where i < " + count + ") "
                + "insert into mark select i from n");
        sync();
        assertEquals(2, server.added.size());
        assertEquals(count, server.list.size());
        assertEquals(count, db.marks().marks().size());
    }

    @Test
    public void jsonMatchesTheApiContract() {
        Gson gson = new Gson();
        assertEquals("{\"add\":[101,102],\"remove\":[]}",
                gson.toJson(new MarksSyncRequest(Arrays.asList(101L, 102L), Collections.emptyList())));

        MarksSyncResponse response = gson.fromJson("{\"list_id\": 123, \"list_name\": \"Marked\", "
                + "\"trig_ids\": [1, 2], \"skipped\": [{\"trig_id\": 999999, \"reason\": \"unknown_trig\"}]}",
                MarksSyncResponse.class);
        assertEquals(Arrays.asList(1L, 2L), response.trig_ids);
        assertEquals(999999, response.skipped.get(0).trig_id);
        assertEquals("unknown_trig", response.skipped.get(0).reason);
    }
}
