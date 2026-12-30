package uk.trigpointing.android.common;

import android.content.Context;
import android.content.res.Resources;

import java.util.ArrayList;
import java.util.List;

import uk.trigpointing.android.DbHelper;
import uk.trigpointing.android.R;
import uk.trigpointing.android.marks.MarksSync;

/**
 * Describes the user's own work that is only on this device, so they can be warned before
 * something deletes it.
 */
public final class UnsavedWork {
    private UnsavedWork() {}

    /** One line for each kind of unsaved work; empty if everything is saved. */
    static List<String> list(Resources res, DbHelper db) {
        MarksSync.Unsaved marks = MarksSync.Unsaved.count(db);
        List<String> lines = new ArrayList<>();
        addCount(lines, res, R.plurals.unsaved_logs, db.countUnsynced());
        addCount(lines, res, R.plurals.unsaved_photos, db.countPhotos());
        addCount(lines, res, R.plurals.unsaved_marks, marks.marks);
        addCount(lines, res, R.plurals.unsaved_removals, marks.removals);
        return lines;
    }

    /** What logging out would lose, or null if nothing. */
    public static String describeForLogout(Context context) {
        DbHelper db = new DbHelper(context);
        db.open();
        try {
            Resources res = context.getResources();
            List<String> lost = list(res, db);
            if (lost.isEmpty()) {
                return null;
            }
            StringBuilder message = new StringBuilder();
            addSection(message, res.getString(R.string.logout_lost), lost);
            return message.append(res.getString(R.string.logout_sync_first)).toString();
        } finally {
            db.close();
        }
    }

    static void addCount(List<String> lines, Resources res, int plural, int count) {
        if (count > 0) {
            lines.add(res.getQuantityString(plural, count, count));
        }
    }

    static void addSection(StringBuilder message, String heading, List<String> lines) {
        message.append(heading).append('\n');
        for (String line : lines) {
            message.append("• ").append(line).append('\n');
        }
        message.append('\n');
    }
}
