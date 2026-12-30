package uk.trigpointing.android.common;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.res.Resources;
import android.database.DatabaseUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import uk.trigpointing.android.DbHelper;
import uk.trigpointing.android.R;
import uk.trigpointing.android.marks.MarksSync;

/**
 * Warns the user what {@link ClearCacheTask} is about to remove, which includes their own
 * unsent logs, photos and marks as well as cached files.
 */
public final class ClearCacheWarning {
    private ClearCacheWarning() {}

    public static void show(Activity activity) {
        Context app = activity.getApplicationContext();
        CompletableFuture.supplyAsync(() -> describe(app)).whenComplete((message, error) ->
                activity.runOnUiThread(() -> {
                    if (activity.isFinishing() || activity.isDestroyed()) {
                        return;
                    }
                    new AlertDialog.Builder(activity)
                            .setTitle(R.string.clear_cache_title)
                            // The database may be what's broken, so still allow it to be cleared
                            .setMessage(error == null ? message : activity.getString(R.string.clear_cache_unknown))
                            .setPositiveButton(R.string.clear_cache_confirm,
                                    (dialog, which) -> new ClearCacheTask(activity).execute())
                            .setNegativeButton(android.R.string.cancel, null)
                            .show();
                }));
    }

    static String describe(Context context) {
        DbHelper db = new DbHelper(context);
        db.open();
        try {
            Resources res = context.getResources();
            int trigs = (int) DatabaseUtils.queryNumEntries(db.mDb, DbHelper.TRIG_TABLE);
            int logs = db.countUnsynced();
            int photos = db.countPhotos();
            int marks = db.marks().marks().size();
            MarksSync.Unsaved unsaved = MarksSync.Unsaved.count(db);

            List<String> lost = new ArrayList<>();
            addCount(lost, res, R.plurals.clear_cache_logs, logs);
            addCount(lost, res, R.plurals.clear_cache_photos, photos);
            addCount(lost, res, R.plurals.clear_cache_unsaved_marks, unsaved.marks);
            addCount(lost, res, R.plurals.clear_cache_unsent_removals, unsaved.removals);

            List<String> restorable = new ArrayList<>();
            addCount(restorable, res, R.plurals.clear_cache_trigs, trigs);
            restorable.add(res.getString(R.string.clear_cache_logged_status));
            addCount(restorable, res, R.plurals.clear_cache_saved_marks, marks - unsaved.marks);
            restorable.add(res.getString(R.string.clear_cache_files));

            StringBuilder message = new StringBuilder();
            if (!lost.isEmpty()) {
                addSection(message, res.getString(R.string.clear_cache_lost), lost);
            }
            addSection(message, res.getString(R.string.clear_cache_restorable), restorable);
            return message.append(res.getString(R.string.clear_cache_kept)).toString();
        } finally {
            db.close();
        }
    }

    private static void addCount(List<String> items, Resources res, int plural, int count) {
        if (count > 0) {
            items.add(res.getQuantityString(plural, count, count));
        }
    }

    private static void addSection(StringBuilder message, String heading, List<String> items) {
        message.append(heading).append('\n');
        for (String item : items) {
            message.append("• ").append(item).append('\n');
        }
        message.append('\n');
    }
}
