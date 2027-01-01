package uk.trigpointing.android.trigdetails;

import java.util.ArrayList;

import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.widget.ListView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import uk.trigpointing.android.R;
import uk.trigpointing.android.types.Condition;
import uk.trigpointing.android.types.TrigLog;
import uk.trigpointing.android.api.TrigApiClient;
import android.widget.Toast;

public class TrigDetailsLoglistTab extends TrigTabFragment {
    private static final String TAG="TrigDetailsLoglistTab";
    
    private long                         mTrigId;
    private ArrayList<TrigLog>             mTrigLogs;
    private TrigDetailsLoglistAdapter     mTrigLogsAdapter;
    private TextView                     mEmptyView;
    private ListView                     mListView;
    private TrigApiClient trigApiClient;

    public TrigDetailsLoglistTab() {
        super(R.layout.triglogs);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        mTrigId = getTrigId();
        Log.i(TAG, "Trig_id = "+mTrigId);

        // Find ListView and set up adapter
        mListView = view.findViewById(android.R.id.list);
        mTrigLogs = new ArrayList<TrigLog>();
        mTrigLogsAdapter = new TrigDetailsLoglistAdapter(requireContext(), R.layout.triglogrow, mTrigLogs);
        mListView.setAdapter(mTrigLogsAdapter);

        // find view for empty list notification
        mEmptyView = view.findViewById(android.R.id.empty);
        mListView.setEmptyView(mEmptyView);
        
        // get list of logs
        populateLogs(false);
    }

    private void populateLogs(boolean refresh) {
        mEmptyView.setText(R.string.downloadingLogs);
        if (trigApiClient == null) {
            trigApiClient = new TrigApiClient(requireContext());
        }

        mTrigLogs.clear();
        mTrigLogsAdapter.notifyDataSetChanged();

        fetchTrigLogsPage(null, refresh);
    }

    private void fetchTrigLogsPage(String nextLink, boolean refresh) {
        trigApiClient.listTrigLogs(mTrigId, 100, nextLink, new TrigApiClient.ApiCallback<TrigApiClient.TrigLogPage>() {
            @Override
            public void onSuccess(TrigApiClient.TrigLogPage result) {
                runIfOpen(() -> {
                    if (result != null && result.data != null) {
                        for (TrigApiClient.TrigLog log : result.data) {
                            Condition condition = Condition.fromCode(log.condition);
                            TrigLog tl = new TrigLog(log.user_name, log.date, condition, log.comment);
                            mTrigLogs.add(tl);
                        }
                        mTrigLogsAdapter.notifyDataSetChanged();
                        mEmptyView.setText(R.string.noLogs);
                        if (result.links != null && result.links.next != null && !result.links.next.isEmpty()) {
                            fetchTrigLogsPage(result.links.next, refresh);
                        }
                    } else {
                        mEmptyView.setText(R.string.noLogs);
                    }
                });
            }

            @Override
            public void onError(String errorMessage) {
                runIfOpen(() -> {
                    Log.e(TAG, "Failed to load trig logs: " + errorMessage);
                    Toast.makeText(requireContext(), getString(R.string.error_loading_logs, errorMessage), Toast.LENGTH_LONG).show();
                    mEmptyView.setText(R.string.noLogs);
                });
            }
        });
    }

    public void refreshLogs() {
        Log.i(TAG, "refreshLogs");
        populateLogs(true);
    }
}
