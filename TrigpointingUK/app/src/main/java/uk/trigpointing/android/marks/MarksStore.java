package uk.trigpointing.android.marks;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.DatabaseUtils;
import android.database.sqlite.SQLiteDatabase;

import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.BooleanSupplier;

import uk.trigpointing.android.DbHelper;

/**
 * Stores the user's marks, the changes waiting to be sent to the server, and which
 * TrigpointingUK user they belong to.
 */
public final class MarksStore {
    static final String PENDING_TABLE = "mark_pending";
    private static final String PENDING_TRIG = "trig_id";
    private static final String PENDING_OP = "op";
    private static final String PENDING_QUEUED_AT = "queued_at";
    // Set once a change has been put in a request. Until a sync succeeds we can't tell whether
    // the server applied it, so an opposite change must be sent rather than cancelling it.
    private static final String PENDING_MAYBE_SENT = "maybe_sent";

    // Holds at most one row
    static final String STATE_TABLE = "mark_sync_state";
    private static final String STATE_ID = "_id";
    private static final String STATE_OWNER = "owner_id";
    private static final String STATE_FIRST_SYNC_DONE = "first_sync_done";
    private static final String STATE_NO_LIST_NOTIFIED = "no_list_notified";

    private final SQLiteDatabase db;

    public MarksStore(SQLiteDatabase db) {
        this.db = db;
    }

    /** The local state a sync request is built from. */
    public static final class Snapshot {
        public final boolean firstSync;
        public final Set<Long> marks;
        public final Map<Long, MarkOp> pending;

        Snapshot(boolean firstSync, Set<Long> marks, Map<Long, MarkOp> pending) {
            this.firstSync = firstSync;
            this.marks = marks;
            this.pending = pending;
        }
    }

    public static void createSyncTables(SQLiteDatabase db) {
        db.execSQL("create table if not exists " + PENDING_TABLE + "("
                + PENDING_TRIG + " integer primary key, "
                + PENDING_OP + " text not null, "
                + PENDING_QUEUED_AT + " integer not null, "
                + PENDING_MAYBE_SENT + " integer not null default 0"
                + ");");
        db.execSQL("create table if not exists " + STATE_TABLE + "("
                + STATE_ID + " integer primary key check (" + STATE_ID + " = 1), "
                + STATE_OWNER + " integer, "
                + STATE_FIRST_SYNC_DONE + " integer not null default 0, "
                + STATE_NO_LIST_NOTIFIED + " integer not null default 0"
                + ");");
    }

    /** Mark or unmark a trig and queue the change. Does nothing if it's already in that state. */
    public void setMarked(long trigId, boolean marked) {
        inTransaction(() -> {
            boolean changed;
            if (marked) {
                changed = db.insertWithOnConflict(DbHelper.MARK_TABLE, null, markRow(trigId),
                        SQLiteDatabase.CONFLICT_IGNORE) != -1;
            } else {
                changed = db.delete(DbHelper.MARK_TABLE, DbHelper.MARK_ID + "=" + trigId, null) > 0;
            }
            if (changed) {
                queue(trigId, marked ? MarkOp.ADD : MarkOp.REMOVE);
            }
            return changed;
        });
    }

    private void queue(long trigId, MarkOp op) {
        String where = PENDING_TRIG + "=" + trigId;
        MarkOp existing = pending(where).get(trigId);
        if (existing == op) {
            return;
        }
        boolean maybeSent = existing != null
                && DatabaseUtils.queryNumEntries(db, PENDING_TABLE, where + " and " + PENDING_MAYBE_SENT + "=1") > 0;
        if (existing != null && !maybeSent) {
            db.delete(PENDING_TABLE, where, null);
            return;
        }
        insertPending(trigId, op, maybeSent);
    }

    private void insertPending(long trigId, MarkOp op, boolean maybeSent) {
        ContentValues values = new ContentValues();
        values.put(PENDING_TRIG, trigId);
        values.put(PENDING_OP, op.code());
        values.put(PENDING_QUEUED_AT, System.currentTimeMillis());
        values.put(PENDING_MAYBE_SENT, maybeSent ? 1 : 0);
        db.replaceOrThrow(PENDING_TABLE, null, values);
    }

    public Set<Long> marks() {
        Set<Long> ids = new TreeSet<>();
        try (Cursor c = db.query(DbHelper.MARK_TABLE, new String[]{DbHelper.MARK_ID}, null, null, null, null, null)) {
            while (c.moveToNext()) {
                ids.add(c.getLong(0));
            }
        }
        return ids;
    }

    public Map<Long, MarkOp> pending() {
        return pending(null);
    }

    private Map<Long, MarkOp> pending(String where) {
        Map<Long, MarkOp> ops = new TreeMap<>();
        try (Cursor c = db.query(PENDING_TABLE, new String[]{PENDING_TRIG, PENDING_OP}, where, null, null, null, null)) {
            while (c.moveToNext()) {
                ops.put(c.getLong(0), MarkOp.fromCode(c.getString(1)));
            }
        }
        return ops;
    }

    /** The TrigpointingUK user the marks belong to, or null if nobody has claimed them yet. */
    public Integer ownerId() {
        long owner = stateValue(STATE_OWNER);
        return owner > 0 ? (int) owner : null;
    }

    public boolean isFirstSyncDone() {
        return stateValue(STATE_FIRST_SYNC_DONE) == 1;
    }

    /**
     * Record the marks as belonging to this user. Unowned marks are adopted; marks belonging
     * to somebody else are cleared first, so they never reach the wrong account.
     *
     * @param stillSignedIn checked inside the transaction, so a logout can't slip in between
     */
    public void claimFor(int userId, BooleanSupplier stillSignedIn) {
        inTransaction(() -> {
            if (!stillSignedIn.getAsBoolean()) {
                return false;
            }
            Integer owner = ownerId();
            if (owner != null && owner == userId) {
                return true;
            }
            if (owner != null) {
                clear();
            }
            updateState(STATE_OWNER, userId);
            return true;
        });
    }

    /** Marks that aren't known to be on the server, so would be lost if cleared now. */
    public int countUnsavedMarks() {
        if (!isFirstSyncDone()) {
            return marks().size();
        }
        return countPending(MarkOp.ADD);
    }

    /** Marks the user has removed that are still on the server, so would come back. */
    public int countUnsentRemovals() {
        return isFirstSyncDone() ? countPending(MarkOp.REMOVE) : 0;
    }

    private int countPending(MarkOp op) {
        return (int) DatabaseUtils.queryNumEntries(db, PENDING_TABLE, PENDING_OP + "=?", new String[]{op.code()});
    }

    /** Remove all marks, the queue and the record of who they belong to. */
    public void clear() {
        inTransaction(() -> {
            db.delete(DbHelper.MARK_TABLE, null, null);
            db.delete(PENDING_TABLE, null, null);
            db.delete(STATE_TABLE, null, null);
            return true;
        });
    }

    /**
     * Claim the marks for this user and capture what needs to be sent.
     *
     * @return null if the user is no longer signed in
     */
    public Snapshot beginSync(int userId, BooleanSupplier stillSignedIn) {
        Snapshot[] snapshot = new Snapshot[1];
        inTransaction(() -> {
            if (!stillSignedIn.getAsBoolean()) {
                return false;
            }
            claimFor(userId, stillSignedIn);
            snapshot[0] = new Snapshot(!isFirstSyncDone(), marks(), pending());
            ContentValues values = new ContentValues();
            values.put(PENDING_MAYBE_SENT, 1);
            db.update(PENDING_TABLE, values, null, null);
            return true;
        });
        return snapshot[0];
    }

    /**
     * Make the local marks match the server, keeping changes made since {@link #beginSync}.
     *
     * @return false, changing nothing, if the user has logged out or changed in the meantime
     */
    public boolean finishSync(int userId, BooleanSupplier stillSignedIn, Snapshot snapshot,
                              Set<Long> serverIds, Set<Long> keepQueued) {
        return inTransaction(() -> {
            Integer owner = ownerId();
            if (owner == null || owner != userId || !stillSignedIn.getAsBoolean()) {
                return false;
            }
            MarksReconciler.Result result =
                    MarksReconciler.reconcile(serverIds, snapshot.pending, keepQueued, pending());

            db.delete(DbHelper.MARK_TABLE, null, null);
            for (Long id : result.marks) {
                db.insertOrThrow(DbHelper.MARK_TABLE, null, markRow(id));
            }
            db.delete(PENDING_TABLE, null, null);
            for (Map.Entry<Long, MarkOp> change : result.pending.entrySet()) {
                insertPending(change.getKey(), change.getValue(), false);
            }
            updateState(STATE_FIRST_SYNC_DONE, 1);
            return true;
        });
    }

    /**
     * Record whether the server is currently refusing to create a default list.
     *
     * @return true if that's news to the user, who should be told
     */
    public boolean noteNoDefaultList(boolean refused) {
        return inTransaction(() -> {
            boolean alreadyNotified = stateValue(STATE_NO_LIST_NOTIFIED) == 1;
            if (refused != alreadyNotified) {
                updateState(STATE_NO_LIST_NOTIFIED, refused ? 1 : 0);
            }
            return refused && !alreadyNotified;
        });
    }

    private long stateValue(String column) {
        try (Cursor c = db.query(STATE_TABLE, new String[]{column}, null, null, null, null, null)) {
            return c.moveToFirst() ? c.getLong(0) : 0;
        }
    }

    private void updateState(String column, int value) {
        ContentValues values = new ContentValues();
        values.put(STATE_ID, 1);
        db.insertWithOnConflict(STATE_TABLE, null, values, SQLiteDatabase.CONFLICT_IGNORE);
        values.put(column, value);
        db.update(STATE_TABLE, values, null, null);
    }

    private static ContentValues markRow(long trigId) {
        ContentValues values = new ContentValues();
        values.put(DbHelper.MARK_ID, trigId);
        return values;
    }

    /** Rolls back only on an exception: work that returns false must not have changed anything. */
    private boolean inTransaction(BooleanSupplier work) {
        db.beginTransaction();
        try {
            boolean ok = work.getAsBoolean();
            db.setTransactionSuccessful();
            return ok;
        } finally {
            db.endTransaction();
        }
    }
}
