package uk.trigpointing.android.trigdetails;

import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.LayoutRes;
import androidx.fragment.app.Fragment;

import uk.trigpointing.android.DbHelper;

/** One of the tabs on the trig details screen. */
public abstract class TrigTabFragment extends Fragment {
    private final Handler mMainHandler = new Handler(Looper.getMainLooper());

    protected TrigTabFragment(@LayoutRes int layout) {
        super(layout);
    }

    static TrigTabFragment forTrig(TrigTabFragment tab, long trigId) {
        Bundle args = new Bundle();
        args.putLong(DbHelper.TRIG_ID, trigId);
        tab.setArguments(args);
        return tab;
    }

    protected long getTrigId() {
        return requireArguments().getLong(DbHelper.TRIG_ID);
    }

    /** Run on the main thread, unless the tab has closed by then. Downloads can outlast it. */
    protected void runIfOpen(Runnable action) {
        mMainHandler.post(() -> {
            if (getView() != null) {
                action.run();
            }
        });
    }
}
