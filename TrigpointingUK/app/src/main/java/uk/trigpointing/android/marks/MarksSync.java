package uk.trigpointing.android.marks;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import uk.trigpointing.android.DbHelper;
import uk.trigpointing.android.api.AuthPreferences;
import uk.trigpointing.android.api.TrigApiClient;

/**
 * Keeps the app's marks and the member's default list on the website the same.
 */
public final class MarksSync {
    private static final String TAG = "MarksSync";

    static final int MAX_IDS_PER_REQUEST = 5000;
    private static final String SKIPPED_UNKNOWN_TRIG = "unknown_trig";
    private static final String SKIPPED_LIST_FULL = "list_full";
    private static final String SKIPPED_NO_DEFAULT_LIST = "no_default_list";

    // Each sync has to see the result of the one before
    private static final Object SYNC_LOCK = new Object();
    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();

    public enum Status {
        SYNCED,
        /** The server doesn't have the sync endpoint yet. */
        UNAVAILABLE,
        NOT_SIGNED_IN,
        FAILED
    }

    public static final class Outcome {
        public final Status status;
        public final String errorMessage;
        /** Marks dropped because the website's list is full. */
        public final int listFullCount;
        /** The member has no default list and can't have another; set only the first time. */
        public final boolean newlyWithoutList;

        private Outcome(Status status, String errorMessage, int listFullCount, boolean newlyWithoutList) {
            this.status = status;
            this.errorMessage = errorMessage;
            this.listFullCount = listFullCount;
            this.newlyWithoutList = newlyWithoutList;
        }

        private static Outcome of(Status status, String errorMessage) {
            return new Outcome(status, errorMessage, 0, false);
        }
    }

    interface Api {
        TrigApiClient.MarksSyncResponse sync(List<Long> add, List<Long> remove) throws TrigApiClient.MarksSyncException;
    }

    interface Session {
        /** The signed-in TrigpointingUK user, asking the server if need be. */
        int userId() throws Exception;

        boolean isSignedInAs(int userId);
    }

    private final MarksStore store;
    private final Api api;
    private final Session session;

    MarksSync(MarksStore store, Api api, Session session) {
        this.store = store;
        this.api = api;
        this.session = session;
    }

    /** Send local changes and fetch the server's marks. Blocks, so call it off the main thread. */
    public static Outcome run(Context context) {
        return run(context, false);
    }

    private static Outcome run(Context context, boolean onlyIfNeeded) {
        Context app = context.getApplicationContext();
        if (!new AuthPreferences(app).isLoggedIn()) {
            return Outcome.of(Status.NOT_SIGNED_IN, "Not logged in");
        }
        Outcome outcome;
        synchronized (SYNC_LOCK) {
            DbHelper db = new DbHelper(app);
            try {
                db.open();
                MarksStore store = db.marks();
                if (onlyIfNeeded && store.isFirstSyncDone() && store.pending().isEmpty()) {
                    return Outcome.of(Status.SYNCED, null);
                }
                TrigApiClient client = new TrigApiClient(app);
                outcome = new MarksSync(store, client::syncMarks, new SignedInSession(app, client)).sync();
            } catch (RuntimeException e) {
                Log.e(TAG, "Marks sync failed", e);
                outcome = Outcome.of(Status.FAILED, e.getMessage());
            } finally {
                db.close();
            }
        }
        Log.i(TAG, "Marks sync finished: " + outcome.status);
        MarksNotices.report(app, outcome);
        return outcome;
    }

    /**
     * Record a change the user made to a mark, and send it straight away if they're signed in.
     *
     * @param onSynced run on the main thread after the attempt to send it; not run if signed out
     */
    public static void setMarked(Context context, DbHelper db, long trigId, boolean marked, Runnable onSynced) {
        Context app = context.getApplicationContext();
        claimForCurrentUser(app, db);
        db.setMarkedTrig(trigId, marked);
        if (!new AuthPreferences(app).isLoggedIn()) {
            return;
        }
        EXECUTOR.execute(() -> {
            run(app, true);
            new Handler(Looper.getMainLooper()).post(onSynced);
        });
    }

    /** Changes to marks that would be lost if the local copy were cleared now. */
    public static final class Unsaved {
        public final int marks;
        /** Trigs the user has unmarked that would come back marked. */
        public final int removals;

        public Unsaved(int marks, int removals) {
            this.marks = marks;
            this.removals = removals;
        }

        public boolean isEmpty() {
            return marks == 0 && removals == 0;
        }

        public static Unsaved count(DbHelper db) {
            MarksStore store = db.marks();
            return new Unsaved(store.countUnsavedMarks(), store.countUnsentRemovals());
        }
    }

    /**
     * Make a last attempt to send any unsaved changes before logging out. Blocks for up to the
     * time given, so call it off the main thread.
     *
     * @return what still hasn't been saved
     */
    public static Unsaved saveBeforeLogout(Context context, long timeoutSeconds) {
        Context app = context.getApplicationContext();
        DbHelper db = new DbHelper(app);
        db.open();
        try {
            Unsaved unsaved = Unsaved.count(db);
            if (unsaved.isEmpty()) {
                return unsaved;
            }
            try {
                EXECUTOR.submit(() -> run(app)).get(timeoutSeconds, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (ExecutionException | TimeoutException e) {
                Log.w(TAG, "Couldn't save marks before logout", e);
            }
            return Unsaved.count(db);
        } finally {
            db.close();
        }
    }

    /** Note who the marks belong to as soon as we know, so they can't end up in another account. */
    public static void claimForCurrentUser(Context context, DbHelper db) {
        AuthPreferences auth = new AuthPreferences(context);
        Integer userId = auth.getVerifiedApiUserId();
        if (userId != null) {
            db.marks().claimFor(userId, () -> auth.isLoggedInAs(userId));
        }
    }

    Outcome sync() {
        int userId;
        try {
            userId = session.userId();
        } catch (Exception e) {
            String reason = e.getMessage();
            return Outcome.of(Status.FAILED, reason != null ? reason : "Unable to determine user id");
        }

        MarksStore.Snapshot snapshot = store.beginSync(userId, () -> session.isSignedInAs(userId));
        if (snapshot == null) {
            return Outcome.of(Status.NOT_SIGNED_IN, "Not logged in");
        }

        List<Long> add = new ArrayList<>();
        List<Long> remove = new ArrayList<>();
        if (snapshot.firstSync) {
            // Merge with whatever is already on the server, never delete from it
            add.addAll(snapshot.marks);
        } else {
            for (Map.Entry<Long, MarkOp> change : snapshot.pending.entrySet()) {
                (change.getValue() == MarkOp.ADD ? add : remove).add(change.getKey());
            }
        }

        Set<Long> serverIds = Collections.emptySet();
        List<TrigApiClient.SkippedMark> skipped = new ArrayList<>();
        try {
            int sent = 0;
            do {
                TrigApiClient.MarksSyncResponse response = api.sync(batch(add, sent), batch(remove, sent));
                if (response == null || response.trig_ids == null) {
                    return Outcome.of(Status.FAILED, "Unexpected response from server");
                }
                serverIds = new HashSet<>(response.trig_ids);
                if (response.skipped != null) {
                    skipped.addAll(response.skipped);
                }
                sent += MAX_IDS_PER_REQUEST;
            } while (sent < Math.max(add.size(), remove.size()));
        } catch (TrigApiClient.MarksSyncException e) {
            return Outcome.of(e.httpStatus == 404 ? Status.UNAVAILABLE : Status.FAILED, e.getMessage());
        }

        int listFullCount = 0;
        boolean noDefaultList = false;
        Set<Long> keepQueued = new HashSet<>();
        for (TrigApiClient.SkippedMark skip : skipped) {
            if (SKIPPED_LIST_FULL.equals(skip.reason)) {
                listFullCount++;
            } else if (!SKIPPED_UNKNOWN_TRIG.equals(skip.reason)) {
                // Includes any reason added to the API later: better to try again than lose the mark
                keepQueued.add(skip.trig_id);
                noDefaultList |= SKIPPED_NO_DEFAULT_LIST.equals(skip.reason);
            }
        }

        if (!store.finishSync(userId, () -> session.isSignedInAs(userId), snapshot, serverIds, keepQueued)) {
            return Outcome.of(Status.NOT_SIGNED_IN, "Not logged in");
        }
        return new Outcome(Status.SYNCED, null, listFullCount, store.noteNoDefaultList(noDefaultList));
    }

    private static List<Long> batch(List<Long> ids, int from) {
        return from >= ids.size() ? Collections.emptyList()
                : ids.subList(from, Math.min(ids.size(), from + MAX_IDS_PER_REQUEST));
    }

    private static final class SignedInSession implements Session {
        private final AuthPreferences auth;
        private final TrigApiClient client;

        SignedInSession(Context context, TrigApiClient client) {
            this.auth = new AuthPreferences(context);
            this.client = client;
        }

        @Override
        public int userId() throws Exception {
            Integer known = auth.getVerifiedApiUserId();
            if (known != null) {
                return known;
            }
            CompletableFuture<TrigApiClient.UserProfile> profile = new CompletableFuture<>();
            CompletableFuture<String> error = new CompletableFuture<>();
            client.getCurrentUser(new TrigApiClient.ApiCallback<TrigApiClient.UserProfile>() {
                @Override
                public void onSuccess(TrigApiClient.UserProfile result) {
                    profile.complete(result);
                }

                @Override
                public void onError(String errorMessage) {
                    error.complete(errorMessage);
                }
            });
            CompletableFuture.anyOf(profile, error).get(60, TimeUnit.SECONDS);
            if (error.isDone()) {
                throw new Exception(error.get());
            }
            TrigApiClient.UserProfile user = profile.get();
            if (user == null || user.id <= 0) {
                throw new Exception("Unable to determine user id");
            }
            if (auth.isLoggedIn()) {
                auth.storeApiUser(user);
            }
            return user.id;
        }

        @Override
        public boolean isSignedInAs(int userId) {
            return auth.isLoggedInAs(userId);
        }
    }
}
