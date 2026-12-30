package uk.trigpointing.android.marks;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.preference.PreferenceManager;

import java.lang.ref.WeakReference;

import uk.trigpointing.android.DownloadTrigsActivity;
import uk.trigpointing.android.R;

/**
 * Tells the user about marks the website couldn't store. Syncs run in the background, so the
 * message is saved until there's a screen to show it on.
 */
public final class MarksNotices implements Application.ActivityLifecycleCallbacks {
    private static final String PREF_NOTICE = "marks_sync_notice";

    private static WeakReference<Activity> sVisible = new WeakReference<>(null);

    public static void install(Application application) {
        application.registerActivityLifecycleCallbacks(new MarksNotices());
    }

    static void report(Context context, MarksSync.Outcome outcome) {
        String message = null;
        if (outcome.listFullCount > 0) {
            message = context.getResources().getQuantityString(R.plurals.marks_list_full,
                    outcome.listFullCount, outcome.listFullCount);
        } else if (outcome.newlyWithoutList) {
            message = context.getString(R.string.marks_no_default_list);
        }
        if (message != null) {
            prefs(context).edit().putString(PREF_NOTICE, message).apply();
            new Handler(Looper.getMainLooper()).post(MarksNotices::show);
        }
    }

    private static void show() {
        Activity activity = sVisible.get();
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
            return;
        }
        String message = prefs(activity).getString(PREF_NOTICE, null);
        if (message == null) {
            return;
        }
        prefs(activity).edit().remove(PREF_NOTICE).apply();
        new AlertDialog.Builder(activity)
                .setTitle(R.string.marks_notice_title)
                .setMessage(message)
                .setPositiveButton(android.R.string.ok, null)
                .show();
    }

    private static SharedPreferences prefs(Context context) {
        return PreferenceManager.getDefaultSharedPreferences(context);
    }

    /** Tabs are activities inside another activity, and can't show dialogs themselves. */
    private static Activity root(Activity activity) {
        while (activity.getParent() != null) {
            activity = activity.getParent();
        }
        return activity;
    }

    @Override
    public void onActivityResumed(@NonNull Activity activity) {
        // The download screen closes itself, which would take the message with it
        if (!(activity instanceof DownloadTrigsActivity)) {
            sVisible = new WeakReference<>(root(activity));
            show();
        }
    }

    @Override
    public void onActivityPaused(@NonNull Activity activity) {
        if (sVisible.get() == root(activity)) {
            sVisible = new WeakReference<>(null);
        }
    }

    @Override public void onActivityCreated(@NonNull Activity activity, @Nullable Bundle state) {}
    @Override public void onActivityStarted(@NonNull Activity activity) {}
    @Override public void onActivityStopped(@NonNull Activity activity) {}
    @Override public void onActivitySaveInstanceState(@NonNull Activity activity, @NonNull Bundle state) {}
    @Override public void onActivityDestroyed(@NonNull Activity activity) {}
}
