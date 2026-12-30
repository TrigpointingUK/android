package uk.trigpointing.android.marks;

import static org.junit.Assert.assertEquals;
import static uk.trigpointing.android.marks.MarkOp.ADD;
import static uk.trigpointing.android.marks.MarkOp.REMOVE;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

public class MarksReconcilerTest {

    private static final Map<Long, MarkOp> NONE = Collections.emptyMap();

    private static Set<Long> ids(Long... ids) {
        return new HashSet<>(Arrays.asList(ids));
    }

    private static Map<Long, MarkOp> ops(Object... pairs) {
        Map<Long, MarkOp> ops = new TreeMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            ops.put((Long) pairs[i], (MarkOp) pairs[i + 1]);
        }
        return ops;
    }

    private static void check(MarksReconciler.Result result, Set<Long> marks, Map<Long, MarkOp> pending) {
        assertEquals(marks, result.marks);
        assertEquals(pending, result.pending);
    }

    @Test
    public void marksMatchTheServerAndSentChangesAreCleared() {
        Map<Long, MarkOp> sent = ops(1L, ADD, 2L, REMOVE);
        check(MarksReconciler.reconcile(ids(1L, 7L), sent, ids(), sent), ids(1L, 7L), NONE);
    }

    @Test
    public void changesMadeInFlightStayQueued() {
        Map<Long, MarkOp> sent = ops(1L, ADD);
        Map<Long, MarkOp> now = ops(1L, ADD, 2L, ADD, 3L, REMOVE);
        check(MarksReconciler.reconcile(ids(1L, 3L), sent, ids(), now), ids(1L, 2L), ops(2L, ADD, 3L, REMOVE));
    }

    @Test
    public void unmarkingAnInFlightAdditionQueuesItsRemoval() {
        check(MarksReconciler.reconcile(ids(1L), ops(1L, ADD), ids(), ops(1L, REMOVE)), ids(), ops(1L, REMOVE));
    }

    @Test
    public void remarkingAnInFlightRemovalQueuesItsAddition() {
        check(MarksReconciler.reconcile(ids(), ops(1L, REMOVE), ids(), ops(1L, ADD)), ids(1L), ops(1L, ADD));
    }

    @Test
    public void inFlightChangesTheServerAlreadyHasAreNotQueued() {
        check(MarksReconciler.reconcile(ids(1L), NONE, ids(), ops(1L, ADD, 2L, REMOVE)), ids(1L), NONE);
    }

    @Test
    public void skippedAdditionsToKeepStayMarkedAndQueued() {
        Map<Long, MarkOp> sent = ops(1L, ADD, 2L, ADD);
        check(MarksReconciler.reconcile(ids(), sent, ids(1L, 2L), sent), ids(1L, 2L), sent);
    }

    @Test
    public void unmarkingASkippedAdditionInFlightDropsIt() {
        check(MarksReconciler.reconcile(ids(), ops(1L, ADD), ids(1L), ops(1L, REMOVE)), ids(), NONE);
    }
}
