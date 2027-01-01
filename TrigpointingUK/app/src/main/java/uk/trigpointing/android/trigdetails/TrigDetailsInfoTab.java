package uk.trigpointing.android.trigdetails;

import android.content.Intent;
import android.content.SharedPreferences;
import android.content.SharedPreferences.Editor;
import android.database.Cursor;
import android.os.Bundle;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.preference.PreferenceManager;
import android.util.Log;
import android.view.View;
import android.view.View.OnClickListener;
import android.widget.CheckBox;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Locale;

import uk.trigpointing.android.DbHelper;
import uk.trigpointing.android.R;
import uk.trigpointing.android.mapping.LeafletMapActivity;
import uk.trigpointing.android.marks.MarksSync;
import uk.trigpointing.android.types.Condition;
import uk.trigpointing.android.types.LatLon;
import uk.trigpointing.android.types.Trig;
import uk.trigpointing.android.nearest.NearestActivity;

public class TrigDetailsInfoTab extends TrigTabFragment {
    private static final String TAG="TrigDetailsInfoTab";
    private long     mTrigId;
    private DbHelper mDb;
    private double   mLatitude;
    private double   mLongitude;
    private String   mWaypoint;
    private String   mName;
    private CheckBox mMark;

    public TrigDetailsInfoTab() {
        super(R.layout.triginfo);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        mTrigId = getTrigId();
        mDb = new DbHelper(requireContext());
        mDb.open();

        mMark = view.findViewById(R.id.mark);
        // The database holds the mark; a restored checkbox could be older than the last sync
        mMark.setSaveEnabled(false);
        // Listen for clicks, not changes, so only the user's own changes are recorded
        mMark.setOnClickListener(v -> {
            try {
                MarksSync.setMarked(requireContext(), mDb, mTrigId, mMark.isChecked(), this::refreshMark);
            } catch (Exception e) {
                Log.e(TAG, "Couldn't update mark", e);
            }
            refreshHeader();
        });

        // View on map link
        TextView viewOnMap = view.findViewById(R.id.triginfo_view_on_map);
        if (viewOnMap != null) {
            viewOnMap.setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View v) {
                    try {
                        // Disable auto-centre on GPS position for this session and request centering on this trig
                        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(requireContext());
                        SharedPreferences.Editor ed = prefs.edit();
                        ed.putBoolean("leaflet_disable_autolocate_once", true);
                        ed.putFloat("leaflet_center_lat_once", (float) mLatitude);
                        ed.putFloat("leaflet_center_lon_once", (float) mLongitude);
                        ed.apply();
                        Intent i = new Intent(requireContext(), LeafletMapActivity.class);
                        startActivity(i);
                    } catch (Exception e) {
                        Toast.makeText(requireContext(), "Unable to open map", Toast.LENGTH_LONG).show();
                    }
                }
            });
        }

        // List nearby trigpoints link
        TextView listNearby = view.findViewById(R.id.triginfo_list_nearby);
        if (listNearby != null) {
            listNearby.setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View v) {
                    try {
                        Intent i = new Intent(requireContext(), NearestActivity.class);
                        i.putExtra("extra_anchor_waypoint", mWaypoint);
                        i.putExtra("extra_anchor_name", mName);
                        i.putExtra("extra_anchor_lat", mLatitude);
                        i.putExtra("extra_anchor_lon", mLongitude);
                        i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                        startActivity(i);
                        // Reduce back stack depth: user is clearly switching context back to list
                        requireActivity().finish();
                    } catch (Exception e) {
                        Toast.makeText(requireContext(), "Unable to open list", Toast.LENGTH_LONG).show();
                    }
                }
            });
        }
        
    }


    @Override
    public void onResume() {
        super.onResume();
        populateFields();
    }

    
    /** Show the mark as it stands after a sync, which may have changed it. */
    private void refreshMark() {
        if (getView() == null) {
            return;
        }
        boolean marked = mDb.isMarkedTrig(mTrigId);
        if (marked != mMark.isChecked()) {
            mMark.setChecked(marked);
            refreshHeader();
        }
    }

    private void refreshHeader() {
        ((TrigDetailsActivity) requireActivity()).refreshHeaderNow();
    }

    private void populateFields() {
        // get trig info from database
        View view = requireView();
        Cursor c = mDb.fetchTrigInfo(mTrigId);
        if (c == null || !c.moveToFirst()) {
            if (c != null) c.close();
            Toast.makeText(requireContext(), "Trig not found in database", Toast.LENGTH_LONG).show();
            return;
        }

        int latIndex = c.getColumnIndex(DbHelper.TRIG_LAT);
        int lonIndex = c.getColumnIndex(DbHelper.TRIG_LON);
        int idIndex = c.getColumnIndex(DbHelper.TRIG_ID);
        int conditionIndex = c.getColumnIndex(DbHelper.TRIG_CONDITION);
        int nameIndex = c.getColumnIndex(DbHelper.TRIG_NAME);
        int currentIndex = c.getColumnIndex(DbHelper.TRIG_CURRENT);
        int historicIndex = c.getColumnIndex(DbHelper.TRIG_HISTORIC);
        int typeIndex = c.getColumnIndex(DbHelper.TRIG_TYPE);
        int fbIndex = c.getColumnIndex(DbHelper.TRIG_FB);
        int categoryNameIndex = c.getColumnIndex(DbHelper.TRIG_CATEGORY_NAME);
        int typeNameIndex = c.getColumnIndex(DbHelper.TRIG_TYPE_NAME);
        int gridrefIndex = c.getColumnIndex(DbHelper.TRIG_GRIDREF);
        
        if (latIndex < 0 || lonIndex < 0 || idIndex < 0 || conditionIndex < 0 || 
            nameIndex < 0 || currentIndex < 0 || historicIndex < 0 || typeIndex < 0 || fbIndex < 0) {
            if (c != null) c.close();
            Toast.makeText(requireContext(), "Invalid trig data in database", Toast.LENGTH_LONG).show();
            return;
        }
        
        mLatitude  = c.getDouble(latIndex);
        mLongitude = c.getDouble(lonIndex);
        
        mWaypoint = String.format(Locale.getDefault(), "TP%04d", c.getLong(idIndex));
        
        TextView tv;
        
        tv = view.findViewById(R.id.triginfo_waypoint);
        tv.setText(mWaypoint);

        tv = view.findViewById(R.id.triginfo_condition);
        tv.setText(Condition.fromCode(c.getString(conditionIndex)).toString());

        LatLon ll = new LatLon(c.getDouble(latIndex), c.getDouble(lonIndex));

        mName = c.getString(nameIndex);

        tv = view.findViewById(R.id.triginfo_gridref);
        // Prefer the server's grid ref: ours is a few metres out, and wrong for Irish trigs
        String gridref = gridrefIndex >= 0 ? c.getString(gridrefIndex) : null;
        tv.setText(gridref != null && !gridref.trim().isEmpty() ? gridref : ll.getOSGB10());
        
        tv = view.findViewById(R.id.triginfo_wgs84);
        tv.setText(ll.getWGS());
        
        tv = view.findViewById(R.id.triginfo_current);
        tv.setText(Trig.Current.fromCode(c.getString(currentIndex)).toString());

        tv = view.findViewById(R.id.triginfo_historic);
        tv.setText(Trig.Historic.fromCode(c.getString(historicIndex)).toString());

        tv = view.findViewById(R.id.triginfo_type);
        // Display "category_name · type_name" format, falling back to legacy type if new fields not available
        String categoryName = categoryNameIndex >= 0 ? c.getString(categoryNameIndex) : null;
        String typeName = typeNameIndex >= 0 ? c.getString(typeNameIndex) : null;
        if (categoryName != null && !categoryName.isEmpty() && typeName != null && !typeName.isEmpty()) {
            if (categoryName.equals(typeName)) {
                // Avoid redundant "Pillar · Pillar" display
                tv.setText(categoryName);
            } else {
                tv.setText(categoryName + " · " + typeName);
            }
        } else {
            // Fall back to legacy type display
            tv.setText(Trig.Physical.fromCode(c.getString(typeIndex)).toString());
        }

        tv = view.findViewById(R.id.triginfo_fb);
        tv.setText(c.getString(fbIndex));

        c.close();

        mMark.setChecked(mDb.isMarkedTrig(mTrigId));
        
    
    }

    @Override
    public void onDestroyView() {
        mDb.close();
        super.onDestroyView();
    }
}
