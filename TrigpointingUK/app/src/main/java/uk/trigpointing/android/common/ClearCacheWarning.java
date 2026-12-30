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
            int savedMarks = db.marks().marks().size() - MarksSync.Unsaved.count(db).marks;
            List<String> lost = UnsavedWork.list(res, db);

            List<String> restorable = new ArrayList<>();
            UnsavedWork.addCount(restorable, res, R.plurals.clear_cache_trigs, trigs);
            restorable.add(res.getString(R.string.clear_cache_logged_status));
            UnsavedWork.addCount(restorable, res, R.plurals.clear_cache_saved_marks, savedMarks);
            restorable.add(res.getString(R.string.clear_cache_files));

            StringBuilder message = new StringBuilder();
            if (!lost.isEmpty()) {
                UnsavedWork.addSection(message, res.getString(R.string.clear_cache_lost), lost);
            }
            UnsavedWork.addSection(message, res.getString(R.string.clear_cache_restorable), restorable);
            return message.append(res.getString(R.string.clear_cache_kept)).toString();
        } finally {
            db.close();
        }
    }
}
