package uk.trigpointing.android.trigdetails;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.fragment.app.FragmentTransaction;
import android.view.MenuItem;
import android.view.Menu;
import uk.trigpointing.android.R;
import uk.trigpointing.android.common.BaseActivity;
import uk.trigpointing.android.logging.LogTrigFragment;
import uk.trigpointing.android.DbHelper;
import androidx.browser.customtabs.CustomTabsIntent;
import com.google.android.material.tabs.TabLayout;
import androidx.activity.OnBackPressedCallback;
import android.widget.ImageView;
import android.widget.Toast;
import android.database.Cursor;

import java.util.Locale;

public class TrigDetailsActivity extends BaseActivity {

    private static final String TAG="TrigDetailsActivity";
    private static final String STATE_TAB_TAG = "saved_tab_tag";

    private static final String TAB_INFO = "info";
    private static final String TAB_LOGS = "logs";
    private static final String TAB_ALBUM = "album";
    private static final String TAB_MAP = "map";
    private static final String TAB_MY_LOG = "mylog";

    private TabLayout mTabs;
    private String mCurrentTab;
    private boolean mSkipUnsavedLogPrompt = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.trigdetails);

        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        }

        if (getTrigId() <= 0) {
            android.util.Log.w(TAG, "No valid trig ID provided");
            showToast("Invalid trigpoint");
            finish();
            return;
        }

        refreshHeaderNow();
        setupTabs(savedInstanceState);

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (!promptIfLeavingUnsavedLog()) {
                    finish();
                }
            }
        });
    }

    private long getTrigId() {
        return getIntent().getLongExtra(DbHelper.TRIG_ID, -1);
    }

    private void setupTabs(Bundle savedInstanceState) {
        mTabs = findViewById(R.id.trig_tabs);
        addTab(TAB_INFO, android.R.drawable.ic_menu_info_details);
        addTab(TAB_LOGS, android.R.drawable.ic_menu_agenda);
        addTab(TAB_ALBUM, android.R.drawable.ic_menu_gallery);
        addTab(TAB_MAP, android.R.drawable.ic_menu_mapmode);
        addTab(TAB_MY_LOG, android.R.drawable.ic_menu_edit);

        mTabs.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
            @Override
            public void onTabSelected(TabLayout.Tab tab) {
                boolean leavingLog = TAB_MY_LOG.equals(mCurrentTab);
                showTab((String) tab.getTag());
                if (leavingLog && !mSkipUnsavedLogPrompt) {
                    promptIfUnsavedLog();
                }
            }

            @Override
            public void onTabUnselected(TabLayout.Tab tab) {}

            @Override
            public void onTabReselected(TabLayout.Tab tab) {}
        });

        String savedTab = savedInstanceState != null ? savedInstanceState.getString(STATE_TAB_TAG) : null;
        selectTab(savedTab != null ? savedTab : TAB_INFO);
    }

    private void addTab(String tag, int icon) {
        // A custom view, as TabLayout shrinks ordinary icons
        ImageView view = new ImageView(this);
        view.setImageResource(icon);
        mTabs.addTab(mTabs.newTab().setTag(tag).setCustomView(view), false);
    }

    private void selectTab(String tag) {
        for (int i = 0; i < mTabs.getTabCount(); i++) {
            TabLayout.Tab tab = mTabs.getTabAt(i);
            if (tab != null && tag.equals(tab.getTag())) {
                mTabs.selectTab(tab);
                return;
            }
        }
    }

    /** Tabs are created when first opened, then hidden rather than closed, so they keep their place. */
    private void showTab(String tag) {
        FragmentManager fragments = getSupportFragmentManager();
        FragmentTransaction transaction = fragments.beginTransaction();
        Fragment current = mCurrentTab != null ? fragments.findFragmentByTag(mCurrentTab) : null;
        if (current != null) {
            transaction.hide(current);
        }
        Fragment next = fragments.findFragmentByTag(tag);
        if (next != null) {
            transaction.show(next);
        } else {
            transaction.add(R.id.trig_tab_content, TrigTabFragment.forTrig(createTab(tag), getTrigId()), tag);
        }
        transaction.commitNow();
        mCurrentTab = tag;
    }

    private TrigTabFragment createTab(String tag) {
        switch (tag) {
            case TAB_LOGS: return new TrigDetailsLoglistTab();
            case TAB_ALBUM: return new TrigDetailsAlbumTab();
            case TAB_MAP: return new TrigDetailsOSMapTab();
            case TAB_MY_LOG: return new LogTrigFragment();
            default: return new TrigDetailsInfoTab();
        }
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putString(STATE_TAB_TAG, mCurrentTab);
    }

    /** @return whether the user is being asked what to do with their log, so shouldn't leave yet */
    private boolean promptIfLeavingUnsavedLog() {
        return TAB_MY_LOG.equals(mCurrentTab) && promptIfUnsavedLog();
    }

    private boolean promptIfUnsavedLog() {
        LogTrigFragment log = (LogTrigFragment) getSupportFragmentManager().findFragmentByTag(TAB_MY_LOG);
        if (log == null || !log.hasUnsavedChanges()) {
            return false;
        }
        log.showUnsavedLogDialog();
        return true;
    }

    /** Go back to the info tab without asking about an unsaved log. */
    public void switchToInfoTab() {
        mSkipUnsavedLogPrompt = true;
        selectTab(TAB_INFO);
        mSkipUnsavedLogPrompt = false;
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        if (menu == null) {
            android.util.Log.w(TAG, "Menu is null");
            return false;
        }
        
        try {
            if (getMenuInflater() != null) {
                getMenuInflater().inflate(R.menu.trigdetails_actions, menu);
                

                
                return true;
            } else {
                android.util.Log.w(TAG, "Menu inflater is null");
                return false;
            }
        } catch (Exception e) {
            android.util.Log.e(TAG, "Error creating options menu: " + e.getMessage(), e);
            return false;
        }
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item == null) {
            android.util.Log.w(TAG, "Menu item is null");
            return false;
        }
        
        if (item.getItemId() == android.R.id.home) {
            if (promptIfLeavingUnsavedLog()) {
                return true;
            }
            if (TAB_MY_LOG.equals(mCurrentTab)) {
                switchToInfoTab();
            } else {
                finish();
            }
            return true;
        }
        
        try {
            long trigId = getTrigId();
            if (trigId <= 0) {
                showToast("Invalid trigpoint id");
                return true;
            }
            
            double[] coords = loadTrigLatLon(trigId);
            double lat = coords[0];
            double lon = coords[1];

            int id = item.getItemId();
            if (id == R.id.action_open_web) {
                String url = "https://trigpointing.uk/trig/" + trigId;
                try {
                    // Prefer in-app WebView to avoid external browser lifecycle issues
                    Intent i = new Intent(this, uk.trigpointing.android.common.WebViewActivity.class);
                    i.putExtra(uk.trigpointing.android.common.WebViewActivity.EXTRA_URL, url);
                    startActivity(i);
                } catch (Exception e) {
                    android.util.Log.e(TAG, "Error opening in-app web view: " + e.getMessage(), e);
                    // Fallback to previous external handling if WebViewActivity fails
                    try {
                        openWebPage(url);
                    } catch (Exception ex) {
                        android.util.Log.e(TAG, "Error opening web page: " + ex.getMessage(), ex);
                        showToast("Error opening web page");
                    }
                }
                return true;
            } else if (id == R.id.action_navigate) {
                if (lat != 0d || lon != 0d) {
                    try {
                        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(navigationUri(lat, lon)));
                        if (intent.resolveActivity(getPackageManager()) != null) {
                            startActivity(Intent.createChooser(intent, "Navigate to trigpoint"));
                        } else {
                            showToast("No navigation app found");
                        }
                    } catch (Exception e) {
                        android.util.Log.e(TAG, "Error creating navigation intent: " + e.getMessage(), e);
                        showToast("Error opening navigation");
                    }
                } else {
                    showToast("Unable to get trigpoint coordinates");
                }
                return true;

            } else if (id == R.id.action_compass) {
                if (lat != 0d || lon != 0d) {
                    try {
                        Intent intent = new Intent(this, uk.trigpointing.android.compass.CompassActivity.class);
                        intent.putExtra(DbHelper.TRIG_ID, trigId);
                        intent.putExtra(DbHelper.TRIG_LAT, lat);
                        intent.putExtra(DbHelper.TRIG_LON, lon);
                        startActivity(intent);
                    } catch (Exception e) {
                        android.util.Log.e(TAG, "Error creating compass intent: " + e.getMessage(), e);
                        showToast("Error opening compass");
                    }
                } else {
                    showToast("Unable to get trigpoint coordinates");
                }
                return true;
            } else if (id == R.id.action_refresh) {
                refreshTabs();
                return true;
            }
        } catch (Exception e) {
            android.util.Log.e(TAG, "Error handling menu action: " + e.getMessage(), e);
            showToast("Error processing action");
        }
        
        return super.onOptionsItemSelected(item);
    }

    /** Download everything again, for the tabs that have been opened. */
    private void refreshTabs() {
        FragmentManager fragments = getSupportFragmentManager();
        TrigDetailsOSMapTab map = (TrigDetailsOSMapTab) fragments.findFragmentByTag(TAB_MAP);
        if (map != null) {
            map.refreshImages();
            showToast("Refreshing maps and photos");
        } else {
            showToast("Map tab not active yet");
        }
        TrigDetailsAlbumTab album = (TrigDetailsAlbumTab) fragments.findFragmentByTag(TAB_ALBUM);
        if (album != null) {
            album.refreshAlbum();
        }
        TrigDetailsLoglistTab logs = (TrigDetailsLoglistTab) fragments.findFragmentByTag(TAB_LOGS);
        if (logs != null) {
            logs.refreshLogs();
        }
    }

    private double[] loadTrigLatLon(long trigId) {
        double lat = 0d, lon = 0d;
        if (trigId <= 0) return new double[]{lat, lon};
        DbHelper db = null;
        Cursor c = null;
        try {
            if (this != null) {
                db = new DbHelper(this);
                if (db != null) {
                    try {
                        db.open();
                        c = db.fetchTrigInfo(trigId);
                        if (c != null && c.moveToFirst()) {
                            try {
                                int latIndex = c.getColumnIndex(DbHelper.TRIG_LAT);
                                int lonIndex = c.getColumnIndex(DbHelper.TRIG_LON);
                                if (latIndex >= 0 && lonIndex >= 0) {
                                    lat = c.getDouble(latIndex);
                                    lon = c.getDouble(lonIndex);
                                } else {
                                    android.util.Log.w(TAG, "Invalid column indices for coordinates");
                                }
                            } catch (Exception e) {
                                android.util.Log.w(TAG, "Error reading coordinates from cursor: " + e.getMessage());
                            }
                        } else {
                            android.util.Log.w(TAG, "No trig info found for ID: " + trigId);
                        }
                    } catch (Exception e) {
                        android.util.Log.w(TAG, "Error opening database or fetching trig info: " + e.getMessage());
                    }
                } else {
                    android.util.Log.w(TAG, "Database helper is null");
                }
            } else {
                android.util.Log.w(TAG, "Context is null");
            }
        } catch (Exception e) {
            android.util.Log.w(TAG, "Error creating database helper: " + e.getMessage());
        } finally {
            if (c != null) {
                try {
                    c.close();
                } catch (Exception e) {
                    android.util.Log.w(TAG, "Error closing cursor: " + e.getMessage());
                }
            }
            if (db != null) {
                try {
                    db.close();
                } catch (Exception e) {
                    android.util.Log.w(TAG, "Error closing database: " + e.getMessage());
                }
            }
        }
        return new double[]{lat, lon};
    }

    // Map database type code to green map icon resource for header prominence
    private int mapGreenTypeIconResource(String typeCode, boolean highlight) {
        if (typeCode == null) return R.drawable.mapicon_passive_green;
        switch (typeCode) {
            case "PI": return highlight ? R.drawable.mapicon_pillar_green_h : R.drawable.mapicon_pillar_green;
            case "FB": return highlight ? R.drawable.mapicon_fbm_green_h : R.drawable.mapicon_fbm_green;
            case "IN": return highlight ? R.drawable.mapicon_intersected_green_h : R.drawable.mapicon_intersected_green;
            default: return highlight ? R.drawable.mapicon_passive_green_h : R.drawable.mapicon_passive_green;
        }
    }

    // No custom mapping for condition; using built-in Condition icons

    // Lets tabs refresh the header immediately (e.g., when mark toggled)
    public void refreshHeaderNow() {
        try {
            long trigId = getTrigId();
            if (trigId <= 0) { return; }
            android.widget.TextView header = findViewById(R.id.trig_header_title);
            android.widget.ImageView typeIcon = findViewById(R.id.trig_header_type_icon);
            android.widget.ImageView condIcon = findViewById(R.id.trig_header_condition_icon);
            if (header == null) { return; }
            DbHelper db = new DbHelper(this);
            db.openReadable();
            try (android.database.Cursor c = db.fetchTrigInfo(trigId)) {
                if (c != null && c.moveToFirst()) {
                    int idxName = c.getColumnIndex(DbHelper.TRIG_NAME);
                    int idxType = c.getColumnIndex(DbHelper.TRIG_TYPE);
                    int idxCond = c.getColumnIndex(DbHelper.TRIG_CONDITION);
                    String name = (idxName >= 0) ? c.getString(idxName) : "";
                    String typeCode = (idxType >= 0) ? c.getString(idxType) : null;
                    String condCode = (idxCond >= 0) ? c.getString(idxCond) : null;
                    header.setText(name != null ? name : "");
                    uk.trigpointing.android.types.Condition condition = uk.trigpointing.android.types.Condition.fromCode(condCode);
                    boolean isMarked = false;
                    try { isMarked = db.isMarkedTrig(trigId); } catch (Exception ignored) {}
                    if (typeIcon != null) {
                        try { typeIcon.setImageResource(mapGreenTypeIconResource(typeCode, isMarked)); } catch (Exception ignored) {}
                    }
                    if (condIcon != null) {
                        try { condIcon.setImageResource(condition.icon()); } catch (Exception ignored) {}
                    }
                }
            } catch (Exception ignored) {
            } finally {
                try { db.close(); } catch (Exception ignored2) {}
            }
        } catch (Exception ignored) {}
    }

    /**
     * Safely opens a web page with proper error handling and fallback mechanisms
     * @param url The URL to open
     */
    private void openWebPage(String url) {
        android.util.Log.d(TAG, "openWebPage called with URL: " + url);
        
        if (url == null || url.trim().isEmpty()) {
            showToast("Invalid URL");
            return;
        }

        // Check if the activity is still valid
        if (isFinishing() || isDestroyed()) {
            android.util.Log.w(TAG, "Activity is finishing or destroyed, cannot open web page");
            return;
        }

        // Validate the URL format
        Uri uri;
        try {
            uri = Uri.parse(url);
            if (uri == null) {
                showToast("Invalid URL format");
                return;
            }
        } catch (Exception e) {
            android.util.Log.e(TAG, "Error parsing URL: " + e.getMessage());
            showToast("Invalid URL format");
            return;
        }

        try {
            // First, try to use CustomTabsIntent for a better user experience
            CustomTabsIntent.Builder builder = new CustomTabsIntent.Builder();
            if (builder != null) {
                CustomTabsIntent customTabsIntent = builder.build();
                if (customTabsIntent != null) {
                    // Add error handling for CustomTabsIntent
                    try {
                        // Check if there's a browser that supports custom tabs
                        if (customTabsIntent.intent.resolveActivity(getPackageManager()) != null) {
                            // Add additional safety check for the activity state
                            if (!isFinishing() && !isDestroyed()) {
                                android.util.Log.d(TAG, "Launching custom tabs for URL: " + url);
                                customTabsIntent.launchUrl(this, uri);
                                return; // Success, exit method
                            } else {
                                android.util.Log.w(TAG, "Activity state changed, cannot launch custom tabs");
                            }
                        } else {
                            android.util.Log.w(TAG, "No browser supports custom tabs, falling back to regular intent");
                        }
                    } catch (Exception e) {
                        // Log the error but continue to fallback
                        android.util.Log.w(TAG, "CustomTabsIntent failed: " + e.getMessage());
                    }
                }
            }
        } catch (Exception e) {
            // Log the error but continue to fallback
            android.util.Log.w(TAG, "CustomTabsIntent builder failed: " + e.getMessage());
        }

        // Fallback to regular browser intent
        try {
            Intent webIntent = new Intent(Intent.ACTION_VIEW, uri);
            
            // Check if there's an app to handle this intent
            if (webIntent.resolveActivity(getPackageManager()) != null) {
                // Add additional safety check
                if (!isFinishing() && !isDestroyed()) {
                    android.util.Log.d(TAG, "Launching regular intent for URL: " + url);
                    startActivity(webIntent);
                } else {
                    android.util.Log.w(TAG, "Activity state changed, cannot start web intent");
                }
            } else {
                android.util.Log.w(TAG, "No browser app found to handle web intent");
                showToast("No browser app found");
            }
        } catch (Exception e) {
            android.util.Log.e(TAG, "Failed to open web page: " + e.getMessage());
            showToast("Failed to open web page");
        }
    }

    /** Locale.ROOT, as the address needs decimal points and some languages use a comma. */
    static String navigationUri(double lat, double lon) {
        return String.format(Locale.ROOT, "google.navigation:q=%f,%f", lat, lon);
    }

    private void showToast(String message) {
        try {
            if (!isFinishing() && !isDestroyed()) {
                Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
            }
        } catch (Exception e) {
            android.util.Log.w(TAG, "Error showing toast: " + e.getMessage());
        }
    }
}