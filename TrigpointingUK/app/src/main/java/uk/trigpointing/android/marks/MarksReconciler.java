package uk.trigpointing.android.marks;

import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Works out the local marks and queue that should follow a successful marks sync.
 * Pure logic, with no Android dependencies.
 */
public final class MarksReconciler {

    private MarksReconciler() {}

    public static final class Result {
        public final Set<Long> marks;
        public final Map<Long, MarkOp> pending;

        Result(Set<Long> marks, Map<Long, MarkOp> pending) {
            this.marks = marks;
            this.pending = pending;
        }
    }

    /**
     * @param serverIds      the list's contents after the sync
     * @param pendingAtStart the queue when the request was built; all of it is now dealt with
     * @param keepQueued     additions the server skipped that should stay marked and queued
     * @param pendingNow     the queue now, including changes made while the request was in flight
     */
    public static Result reconcile(Set<Long> serverIds, Map<Long, MarkOp> pendingAtStart,
                                   Set<Long> keepQueued, Map<Long, MarkOp> pendingNow) {
        Set<Long> marks = new TreeSet<>(serverIds);
        Map<Long, MarkOp> pending = new TreeMap<>();

        for (Long id : keepQueued) {
            if (marks.add(id)) {
                pending.put(id, MarkOp.ADD);
            }
        }

        // Re-apply whatever changed while the request was in flight
        for (Map.Entry<Long, MarkOp> change : pendingNow.entrySet()) {
            Long id = change.getKey();
            MarkOp op = change.getValue();
            if (op == pendingAtStart.get(id)) {
                continue;
            }
            boolean onServer = serverIds.contains(id);
            if (op == MarkOp.ADD) {
                marks.add(id);
                if (!onServer) {
                    pending.put(id, MarkOp.ADD);
                }
            } else {
                marks.remove(id);
                if (onServer) {
                    pending.put(id, MarkOp.REMOVE);
                } else {
                    pending.remove(id);
                }
            }
        }
        return new Result(marks, pending);
    }
}
