package uk.trigpointing.android.logging;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.List;

// import org.acra.ErrorReporter;

import androidx.appcompat.app.AlertDialog;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.widget.ProgressBar;
import android.widget.LinearLayout;
import android.util.TypedValue;
import android.content.Context;

import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;

import android.database.Cursor;
import android.location.Location;
import android.location.LocationManager;
import android.net.Uri;
import android.os.Bundle;
import androidx.preference.PreferenceManager;
import android.provider.MediaStore;
import android.util.Log;
import android.view.View;
import android.view.View.OnClickListener;
import android.view.MotionEvent;
import android.view.View.OnFocusChangeListener;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.DatePicker;
import android.widget.DatePicker.OnDateChangedListener;
import android.widget.EditText;

import androidx.activity.result.ActivityResult;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.location.LocationListenerCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.RecyclerView;
import androidx.recyclerview.widget.GridLayoutManager;
import android.widget.RatingBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.TimePicker;
import android.widget.Toast;
import android.widget.ViewSwitcher;
import android.widget.ScrollView;
import android.view.GestureDetector;
import android.view.GestureDetector.SimpleOnGestureListener;

import uk.trigpointing.android.DbHelper;
import uk.trigpointing.android.R;
import uk.trigpointing.android.trigdetails.TrigDetailsActivity;
import uk.trigpointing.android.trigdetails.TrigTabFragment;
import uk.trigpointing.android.types.Condition;
import uk.trigpointing.android.types.LatLon;
import uk.trigpointing.android.types.LatLon.UNITS;
import uk.trigpointing.android.types.TrigPhoto;

public class LogTrigFragment extends TrigTabFragment implements OnDateChangedListener, LocationListenerCompat, SyncListener {
    private static final String TAG            = "LogTrigFragment";
    private SharedPreferences     mPrefs;

    private LatLon.UNITS        mUnits;
    private String                mStrUnits;
    
    private long                mTrigId;
    private LatLon                mTrigLocation;
    
    private ViewSwitcher         mSwitcher;
    private ScrollView            mScroll;
    private CheckBox            mSendTime;
    private DatePicker            mDate;
    private TimePicker            mTime;
    private EditText            mGridref;
    private EditText            mFb;
    private Spinner                mCondition;
    private RatingBar            mScore;
    private EditText            mComment;
    private CheckBox            mAdminFlag;
    private CheckBox            mUserFlag;
    private RecyclerView            mGallery;
    private TextView            mLocationError;
    
    private DbHelper             mDb;
    private boolean                mHaveLog;
    
    private    List<TrigPhoto>     mPhotos; 
    private PhotoManager        mPhotoManager;

    private AlertDialog      mProgressDialog;
    private ProgressBar      mProgressBar;
    private TextView         mProgressText;
    private LocationManager     mLocationManager;
    
    private static final String PHOTO_DIALOG_TAG = "photo_metadata";

    private final ActivityResultLauncher<Intent> mPhotoPicker = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), this::onPhotosPicked);

    private final ActivityResultLauncher<String[]> mLocationPermission = registerForActivityResult(
            new ActivityResultContracts.RequestMultiplePermissions(), granted -> {
                if (granted.containsValue(true)) {
                    getLocation();
                } else {
                    Toast.makeText(requireContext(), "Location permission denied", Toast.LENGTH_LONG).show();
                }
            });

    public LogTrigFragment() {
        super(R.layout.logtrig);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        Log.i(TAG, "onViewCreated");
        super.onViewCreated(view, savedInstanceState);

        // Using GlobalScope so photos are still saved if the screen closes while they're processed
        mPhotoManager = new PhotoManager(requireContext().getApplicationContext(), kotlinx.coroutines.GlobalScope.INSTANCE);

        // After a rotation, open photo dialogs come back without their callbacks
        for (Fragment dialog : getChildFragmentManager().getFragments()) {
            if (dialog instanceof PhotoMetadataDialog) {
                setPhotoDialogCallbacks((PhotoMetadataDialog) dialog);
            }
        }

        mPrefs = PreferenceManager.getDefaultSharedPreferences(requireContext());

        mTrigId = getTrigId();
        Log.i(TAG, "Trig_id = "+mTrigId);
        
        // should we list m or yards?
        if (mPrefs.getString("units", "metric").equals("metric")) {
            mUnits = UNITS.METRES;
            mStrUnits = "m";
        } else {
            mUnits = UNITS.YARDS;
            mStrUnits = "yds";
        }

        
        // Get references to various views and form elements
        mSwitcher         = view.findViewById(R.id.logswitcher);
        mScroll            = view.findViewById(R.id.logScroll);
        
        mSendTime        = view.findViewById(R.id.sendTime);
           mTime            = view.findViewById(R.id.logTime);
           mDate            = view.findViewById(R.id.logDate);
           mGridref         = view.findViewById(R.id.logGridref);
           mLocationError     = view.findViewById(R.id.locationError);
           mFb             = view.findViewById(R.id.logFB);
           mCondition        = view.findViewById(R.id.logCondition);
           mScore            = view.findViewById(R.id.logScore);
           
               // Allow half-stars with minimum 0.5
           mScore.setOnRatingBarChangeListener(new RatingBar.OnRatingBarChangeListener() {
               @Override
               public void onRatingChanged(RatingBar ratingBar, float rating, boolean fromUser) {
                   if (!fromUser) { return; }
                   if (rating < 0.5f) { ratingBar.setRating(0.5f); return; }
                   // Snap to nearest half-star for consistency
                   float snapped = Math.round(rating * 2f) / 2f;
                   if (Math.abs(snapped - rating) > 0.01f) {
                       ratingBar.setRating(snapped);
                   }
               }
           });
        
           // Setup CheckBox listener for time logging
           mSendTime.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
               @Override
               public void onCheckedChanged(android.widget.CompoundButton buttonView, boolean isChecked) {
                   updateTimeVisibility();
               }
           });
           mComment        = view.findViewById(R.id.logComment);

        // Setup time picker options which cannot be set in the config xml
         mTime.setIs24HourView(true);

           mAdminFlag        = view.findViewById(R.id.logAdminFlag);
           mUserFlag        = view.findViewById(R.id.logUserFlag);
            mGallery         = view.findViewById(R.id.logGallery);
        // Use a grid that adds rows as photos are added
        int spanCount = computePhotoGridSpanCount();
        mGallery.setLayoutManager(new GridLayoutManager(requireContext(), spanCount));
        // Let the form's ScrollView handle scrolling; gallery expands to fit content
        mGallery.setNestedScrollingEnabled(false);

        


        // Setup condition spinner
         List<Condition> loggableConditions = new ArrayList<Condition>(Arrays.asList(Condition.values()));
         loggableConditions.remove(Condition.TRIGNOTLOGGED);
        ArrayAdapter<Condition> adapter = new ArrayAdapter<Condition> (requireContext(), android.R.layout.simple_spinner_item, loggableConditions);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        mCondition.setAdapter(adapter);

        // Switch off logUserFlag
        if (!mPrefs.getBoolean("experimental", false)) {
            mUserFlag.setVisibility(View.INVISIBLE);
        }
            
        
        // Setup listener on gallery photos
        final GestureDetector tapDetector = new GestureDetector(requireContext(), new SimpleOnGestureListener() {
            @Override
            public boolean onSingleTapUp(MotionEvent e) {
                return true;
            }
        });
        mGallery.addOnItemTouchListener(new RecyclerView.OnItemTouchListener() {
            @Override
            public boolean onInterceptTouchEvent(RecyclerView rv, MotionEvent e) {
                if (!tapDetector.onTouchEvent(e)) {
                    return false; // not a tap, let RecyclerView handle (scroll/drag)
                }
                View child = rv.findChildViewUnder(e.getX(), e.getY());
                if (child != null) {
                    int position = rv.getChildAdapterPosition(child);
                    if (position != RecyclerView.NO_POSITION && mPhotos != null && position < mPhotos.size()) {
                        Log.i(TAG, "Clicked photo icon number : " + position);
                        Long photoId = mPhotos.get(position).getLogID();
                        showPhotoMetadataDialog(photoId);
                        return true;
                    }
                }
                return false;
            }

            @Override
            public void onTouchEvent(RecyclerView rv, MotionEvent e) {}

            @Override
            public void onRequestDisallowInterceptTouchEvent(boolean disallowIntercept) {}
        });

        
        // Connect to database
        mDb = new DbHelper(requireContext());
        mDb.open();
        
        // Fetch trigpoint info
        Cursor c = mDb.fetchTrigInfo(mTrigId);
        c.moveToFirst();
        int latIndex = c.getColumnIndex(DbHelper.TRIG_LAT);
        int lonIndex = c.getColumnIndex(DbHelper.TRIG_LON);
        if (latIndex >= 0 && lonIndex >= 0) {
            Double lat = Double.valueOf(c.getString(latIndex));
            Double lon = Double.valueOf(c.getString(lonIndex));
            mTrigLocation = new LatLon(lat, lon);
        }
        c.close();


        // Check to see whether log already exists
        mHaveLog = (mDb.fetchLog(mTrigId) != null);
        
        // Set initial ViewSwitcher state:
        // - If no log exists, show the "Log this trigpoint" button (index 0)
        // - If log exists, show the form (index 1)
        if (mHaveLog) {
            mSwitcher.setDisplayedChild(1); // Show form
        } else {
            mSwitcher.setDisplayedChild(0); // Show button
        }
        
        
        // Setup button to add photo
        Button takePhotoBtn = view.findViewById(R.id.logAddPhoto);
        takePhotoBtn.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View arg0) {
                choosePhoto();
            }
        });    

        // Setup button to create a new log
        Button addLogBtn = view.findViewById(R.id.addLog);
        addLogBtn.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View arg0) {
                Log.i(TAG, "Create Log");
                createNewLog();
            populateFields();
                mSwitcher.setDisplayedChild(1); // Show form
                mHaveLog = true;
            }
        });    

        // Setup button to delete the log
        Button deleteLogBtn = view.findViewById(R.id.logDelete);
        deleteLogBtn.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View arg0) {
                Log.i(TAG, "Delete Log");
                deleteLog();
                switchToInfoTab();
            }
        });    

        // Setup button to add the current location
        Button locationBtn = view.findViewById(R.id.logGetLocation);
        locationBtn.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View arg0) {
                getLocation();
            }
        });    




        
        // Setup button to upload the log
        Button uploadBtn = view.findViewById(R.id.logUploadNow);
        uploadBtn.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View arg0) {
                uploadLog();
                switchToInfoTab();
            }
        });    

        // Setup button to sync the log later (switch to info tab)
        Button syncLaterBtn = view.findViewById(R.id.logSyncLater);
        syncLaterBtn.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View arg0) {
                Toast.makeText(requireContext(), "Log will be synced later", Toast.LENGTH_SHORT).show();
                switchToInfoTab();
            }
        });    

        // Setup change listener for sendTime button
        mSendTime.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View arg0) {
                updateTimeVisibility();
            }
        });    

        
        // check new grid references
        mGridref.setOnFocusChangeListener(new OnFocusChangeListener() {            @Override
            public void onFocusChange(View v, boolean hasFocus) {
                if (!hasFocus) {
                    checkDistance();
                }
            }
        });
    }
    
    /**
     * Check if there are unsaved changes (i.e., if the user has started logging)
     */
    public boolean hasUnsavedChanges() {
        return mHaveLog;
    }
    
    /**
     * Switch to the info tab in the parent TrigDetailsActivity
     */
    private void switchToInfoTab() {
        ((TrigDetailsActivity) requireActivity()).switchToInfoTab();
    }
    
    /**
     * Show confirmation dialog when navigating away from log form with unsaved changes
     */
    public void showUnsavedLogDialog() {
        AlertDialog.Builder builder = new AlertDialog.Builder(requireContext());
        builder.setTitle("Unsaved Changes");
        builder.setMessage("You have unsaved changes to your log. What would you like to do?");
        
        builder.setPositiveButton("Delete Log", (dialog, which) -> {
            Log.i(TAG, "User chose to delete log");
            deleteLog();
            dialog.dismiss();
            switchToInfoTab();
        });
        
        builder.setNeutralButton("Upload Now", (dialog, which) -> {
            Log.i(TAG, "User chose to upload log now");
            uploadLog();
            dialog.dismiss();
            switchToInfoTab();
        });
        
        builder.setNegativeButton("Sync Later", (dialog, which) -> {
            Log.i(TAG, "User chose to sync later");
            Toast.makeText(requireContext(), "Log will be synced later", Toast.LENGTH_SHORT).show();
            dialog.dismiss();
            switchToInfoTab();
        });
        
        AlertDialog dialog = builder.create();
        dialog.show();
    }

    public void checkDistance() {
        Log.i(TAG, "checkDistance");
        try {
            LatLon ll = new LatLon(mGridref.getText().toString());
            Double dist = ll.distanceTo(mTrigLocation, mUnits);
            Log.e(TAG, "trig " + mTrigLocation.getOSGB10() + " - " + mTrigLocation.getWGS());
            Log.e(TAG, "log " + ll.getOSGB10() + " - " + ll.getWGS());
            Log.e(TAG, "Gridref " + dist.intValue() + " " + mUnits + " from database location");
            if (dist >= 50) {
                mLocationError.setText(getString(R.string.location_warning_format, dist.intValue(), mStrUnits));
                mLocationError.setTextColor(ContextCompat.getColor(requireContext(), R.color.errorcolour));
            } else {
                mLocationError.setText(getString(R.string.location_distance_format, dist.intValue(), mStrUnits));
                mLocationError.setTextColor(ContextCompat.getColor(requireContext(), R.color.okcolour));
            }
        } catch (IllegalArgumentException e) {
            Log.e(TAG, e.getMessage());
            mLocationError.setText(e.getMessage());
            mLocationError.setTextColor(ContextCompat.getColor(requireContext(), R.color.errorcolour));
        }        
    }
    
    private void tryPrePopulateGridReference() {
        if (mLocationManager == null) {
            mLocationManager = (LocationManager) requireContext().getSystemService(Context.LOCATION_SERVICE);
        }
        
        try {
            // Check if GPS is enabled
            if (!mLocationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                Log.d(TAG, "GPS not enabled, cannot pre-populate grid reference");
                return;
            }
            
            // Get last known location
            Location lastLocation = mLocationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER);
            if (lastLocation != null) {
                // Check if location is recent (within last 10 minutes)
                long locationAge = System.currentTimeMillis() - lastLocation.getTime();
                if (locationAge < 10 * 60 * 1000) { // 10 minutes in milliseconds
                    LatLon ll = new LatLon(lastLocation);
                    mGridref.setText(ll.getOSGB10());
                    checkDistance();
                    Log.d(TAG, "Pre-populated grid reference with GPS: " + ll.getOSGB10());
                } else {
                    Log.d(TAG, "Last GPS location too old (" + (locationAge / 60000) + " minutes), not using");
                }
            } else {
                Log.d(TAG, "No last known GPS location available");
            }
        } catch (SecurityException e) {
            Log.w(TAG, "No location permission, cannot pre-populate grid reference");
        } catch (Exception e) {
            Log.e(TAG, "Error trying to pre-populate grid reference", e);
        }
    }
    
    @Override
    public void onPause() {
        Log.i(TAG, "onPause - calling saveLog");
        super.onPause();
        saveLog();
    }
    
    @Override
    public void onResume() {
        Log.i(TAG, "onResume - calling populateFields");
        super.onResume();
        populateFields();
    }
    
    private void onPhotosPicked(ActivityResult result) {
        Intent data = result.getData();
        Log.i(TAG, "onPhotosPicked: resultCode=" + result.getResultCode() + ", data=" + (data != null ? "present" : "null"));
        if (result.getResultCode() != Activity.RESULT_OK || data == null) {
            return;
        }
        List<Uri> selectedUris = new ArrayList<>();
        
        // Check for multiple selection via ClipData
        if (data.getClipData() != null) {
            int count = data.getClipData().getItemCount();
            Log.i(TAG, "ClipData found with " + count + " items");
            for (int i = 0; i < count; i++) {
                Uri uri = data.getClipData().getItemAt(i).getUri();
                if (uri != null) {
                    selectedUris.add(uri);
                    Log.d(TAG, "Added URI from ClipData: " + uri);
                }
            }
        } else if (data.getData() != null) {
            // Single selection
            Uri uri = data.getData();
            selectedUris.add(uri);
            Log.i(TAG, "Single photo selected: " + uri);
        } else {
            Log.w(TAG, "No URI found in result data");
        }

        if (!selectedUris.isEmpty()) {
            Log.i(TAG, "Processing " + selectedUris.size() + " selected photo(s)");
            handleSelectedPhotos(selectedUris);
        } else {
            Log.w(TAG, "No valid URIs found in result");
            Toast.makeText(requireContext(), "No photos were selected", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    public void onDestroyView() {
        Log.i(TAG, "onDestroyView");
        stopGettingLocation();
        mDb.close();
        super.onDestroyView();
    }

    // service request to choose a photo using modern approach
    public void choosePhoto() {
        Log.i(TAG, "choosePhoto() called - Starting photo selection process");
        
        try {
            Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
            intent.setType("image/*");
            intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
            intent.addCategory(Intent.CATEGORY_OPENABLE);

            if (intent.resolveActivity(requireContext().getPackageManager()) != null) {
                mPhotoPicker.launch(Intent.createChooser(intent, "Select photos"));
            } else {
                // Final fallback - single image picker
                Log.w(TAG, "Multi-select not available, falling back to single image picker");
                mPhotoPicker.launch(new Intent(Intent.ACTION_PICK, MediaStore.Images.Media.EXTERNAL_CONTENT_URI));
            }
        } catch (Exception e) {
            Log.e(TAG, "Failed to launch photo picker", e);
            Toast.makeText(requireContext(), "Failed to open photo picker: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }
    
    // Handle photos selected from the modern picker
    private void handleSelectedPhotos(List<Uri> uris) {
        Log.i(TAG, "handleSelectedPhotos() called with " + uris.size() + " URIs");
        
        Log.d(TAG, "Processing photos for trigpoint ID: " + mTrigId);
        
        // Filter URIs to only image/* MIME types
        List<Uri> imageUris = new ArrayList<>();
        for (Uri uri : uris) {
            try {
                String type = requireContext().getContentResolver().getType(uri);
                if (type != null && type.startsWith("image/")) {
                    imageUris.add(uri);
                } else {
                    Log.w(TAG, "Skipping non-image URI: " + uri + " type=" + type);
                }
            } catch (Exception e) {
                Log.w(TAG, "Could not determine MIME type for URI: " + uri, e);
            }
        }
        if (imageUris.isEmpty()) {
            Toast.makeText(requireContext(), "Only images are supported", Toast.LENGTH_LONG).show();
            return;
        }
        // Enforce maximum of 5 selections
        if (imageUris.size() > 5) {
            imageUris = imageUris.subList(0, 5);
            Toast.makeText(requireContext(), "Limited to 5 photos at a time", Toast.LENGTH_SHORT).show();
        }
        
        // Show progress dialog (using AlertDialog instead of deprecated ProgressDialog)
        AlertDialog.Builder builder = new AlertDialog.Builder(requireContext());
        builder.setMessage("Processing photos...");
        builder.setCancelable(false);
        AlertDialog progressDialog = builder.create();
        progressDialog.show();
        Log.d(TAG, "Progress dialog shown");
        
        mPhotoManager.processSelectedPhotos(
            mTrigId,
            imageUris,
            (Long photoId) -> {
                // Photo added successfully, show metadata dialog
                runIfOpen(() -> {
                    progressDialog.dismiss();
                    // New photo just created -> suppress Cancel in dialog
                    showPhotoMetadataDialog(photoId, true);
                });
                return kotlin.Unit.INSTANCE;
            },
            () -> {
                // All photos processed
                runIfOpen(() -> {
                    progressDialog.dismiss();
                    updateGallery();
                    Toast.makeText(requireContext(), "Photos added successfully", Toast.LENGTH_SHORT).show();
                });
                return kotlin.Unit.INSTANCE;
            },
            (String error) -> {
                // Error occurred
                runIfOpen(() -> {
                    progressDialog.dismiss();
                    Toast.makeText(requireContext(), "Error: " + error, Toast.LENGTH_LONG).show();
                });
                return kotlin.Unit.INSTANCE;
            }
        );
    }
    
    private void showPhotoMetadataDialog(Long photoId) {
        showPhotoMetadataDialog(photoId, false);
    }

    private void showPhotoMetadataDialog(Long photoId, boolean isNew) {
        if (getChildFragmentManager().isStateSaved()) {
            return; // In the background, where dialogs can't be shown. The photo is already saved.
        }
        PhotoMetadataDialog dialog = PhotoMetadataDialog.Companion.newInstance(photoId.longValue(), isNew);
        setPhotoDialogCallbacks(dialog);
        dialog.show(getChildFragmentManager(), PHOTO_DIALOG_TAG);
    }

    private void setPhotoDialogCallbacks(PhotoMetadataDialog dialog) {
        dialog.setCallbacks(
            metadata -> {
                // Metadata saved
                updateGallery();
                return kotlin.Unit.INSTANCE;
            },
            () -> {
                // Photo deleted
                updateGallery();
                return kotlin.Unit.INSTANCE;
            }
        );
    }

    
    
    
    private void populateFields() {
        Log.i(TAG, "populateFields");
        Cursor c = mDb.fetchLog(mTrigId);
        if (c == null) {return;}

        // Get column indices
        int yearIndex = c.getColumnIndex(DbHelper.LOG_YEAR);
        int monthIndex = c.getColumnIndex(DbHelper.LOG_MONTH);
        int dayIndex = c.getColumnIndex(DbHelper.LOG_DAY);
        int commentIndex = c.getColumnIndex(DbHelper.LOG_COMMENT);
        int gridrefIndex = c.getColumnIndex(DbHelper.LOG_GRIDREF);

        // set Date
        if (yearIndex >= 0 && monthIndex >= 0 && dayIndex >= 0) {
            mDate.init(c.getInt(yearIndex), c.getInt(monthIndex), c.getInt(dayIndex), this);
        }

        // set Text fields        
        if (commentIndex >= 0) {
            mComment.setText(c.getString(commentIndex));
        }
        if (gridrefIndex >= 0) {
            String gridref = c.getString(gridrefIndex);
            mGridref.setText(gridref);
        }
        
        int fbIndex = c.getColumnIndex(DbHelper.LOG_FB);
        if (fbIndex >= 0) {
            mFb.setText(c.getString(fbIndex));
        }
        
        // set Time
        int sendTimeIndex = c.getColumnIndex(DbHelper.LOG_SENDTIME);
        if (sendTimeIndex >= 0) {
            mSendTime.setChecked(c.getInt(sendTimeIndex) > 0);
        }
        
        int hourIndex = c.getColumnIndex(DbHelper.LOG_HOUR);
        int minuteIndex = c.getColumnIndex(DbHelper.LOG_MINUTES);
        if (hourIndex >= 0 && minuteIndex >= 0) {
            mTime.setHour(c.getInt(hourIndex));
            mTime.setMinute(c.getInt(minuteIndex));
        }
        updateTimeVisibility();
        
        // set Flags
        int adminFlagIndex = c.getColumnIndex(DbHelper.LOG_FLAGADMINS);
        int userFlagIndex = c.getColumnIndex(DbHelper.LOG_FLAGUSERS);
        if (adminFlagIndex >= 0) {
            mAdminFlag.setChecked(c.getInt(adminFlagIndex) > 0);
        }
        if (userFlagIndex >= 0) {
            mUserFlag.setChecked(c.getInt(userFlagIndex) > 0);
        }
        
        // set Score: stored value is number of half-stars (1..10); convert to 0.5..5.0
        int scoreIndex = c.getColumnIndex(DbHelper.LOG_SCORE);
        if (scoreIndex >= 0) {
            int storedScore = c.getInt(scoreIndex);
            float stars = Math.max(0.5f, Math.min(5.0f, storedScore / 2f));
            mScore.setRating(stars);
        }
        
        // set Condition
        int conditionIndex = c.getColumnIndex(DbHelper.LOG_CONDITION);
        if (conditionIndex >= 0) {
            Condition cond = Condition.fromCode(c.getString(conditionIndex));
            mCondition.setSelection(Arrays.asList(Condition.values()).indexOf(cond));
        }

        c.close();
        
        updateGallery();
        checkDistance();

        }
    
    private void updateTimeVisibility () {
        mTime.setEnabled(mSendTime.isChecked());
    }

    
    private void updateGallery() {
        Log.i(TAG, "updateGallery() called for trigId: " + mTrigId);
        mPhotos = new ArrayList<TrigPhoto>(); 
        Cursor c = mDb.fetchPhotos(mTrigId);
        if (c != null && c.moveToFirst()) {
            Log.d(TAG, "Found photos in database, processing...");
            int count = 0;
            do {
                TrigPhoto photo = new TrigPhoto();
                int photoIdIndex = c.getColumnIndex(DbHelper.PHOTO_ID);
                int iconUrlIndex = c.getColumnIndex(DbHelper.PHOTO_ICON);
                int photoUrlIndex = c.getColumnIndex(DbHelper.PHOTO_PHOTO);
                
                if (photoIdIndex < 0 || iconUrlIndex < 0 || photoUrlIndex < 0) {
                    continue; // Skip this photo if columns are missing
                }
                
                long photoId = c.getLong(photoIdIndex);
                String iconUrl = c.getString(iconUrlIndex);
                String photoUrl = c.getString(photoUrlIndex);
                // Only include photos that have valid thumbnail and photo paths
                if (iconUrl != null && !iconUrl.trim().isEmpty() && new File(iconUrl).exists()) {
                    photo.setLogID(photoId);
                    photo.setIconURL(iconUrl);
                    photo.setPhotoURL(photoUrl);
                    mPhotos.add(photo);
                    count++;
                    Log.d(TAG, "Added photo to gallery - ID: " + photoId + ", Icon: " + iconUrl);
                } else {
                    Log.w(TAG, "Skipping photo ID " + photoId + " due to missing or invalid thumbnail: '" + iconUrl + "'");
                }
            } while (c.moveToNext());
            c.close();
            Log.i(TAG, "Added " + count + " photos to gallery list");
        } else {
            Log.d(TAG, "No photos found in database for trigId: " + mTrigId);
        }
        
        // Ensure grid spans are appropriate for current width/orientation
        RecyclerView.LayoutManager lm = mGallery.getLayoutManager();
        if (lm instanceof GridLayoutManager) {
            ((GridLayoutManager) lm).setSpanCount(computePhotoGridSpanCount());
        }

        Log.d(TAG, "Setting adapter with " + mPhotos.size() + " photos");
        mGallery.setAdapter(new LogTrigRecyclerAdapter(requireContext(), mPhotos.toArray(new TrigPhoto[mPhotos.size()])));
        Log.d(TAG, "Gallery adapter updated successfully");
        adjustGalleryHeight();
    }

    private int computePhotoGridSpanCount() {
        final float density = getResources().getDisplayMetrics().density;
        int screenWidthPx = getResources().getDisplayMetrics().widthPixels;
        // Target ~3 columns in portrait (~120dp tiles + margins), more in landscape
        int desiredItemPx = (int) (124 * density); // 120dp tile + ~4dp margin
        int span = Math.max(2, screenWidthPx / Math.max(1, desiredItemPx));
        return span;
    }

    private void adjustGalleryHeight() {
        try {
            RecyclerView.LayoutManager lm = mGallery.getLayoutManager();
            if (!(lm instanceof GridLayoutManager)) { return; }
            GridLayoutManager glm = (GridLayoutManager) lm;
            int span = glm.getSpanCount();
            int count = (mPhotos != null) ? mPhotos.size() : 0;
            if (count <= 0 || span <= 0) {
                // No photos; let layout wrap content naturally
                android.view.ViewGroup.LayoutParams lp = mGallery.getLayoutParams();
                lp.height = android.view.ViewGroup.LayoutParams.WRAP_CONTENT;
                mGallery.setLayoutParams(lp);
                return;
            }
            int rows = (count + span - 1) / span;
            float density = getResources().getDisplayMetrics().density;
            // Tile height plus vertical margins (4dp top + 4dp bottom). Keep in sync with adapter
            int itemHeightPx = (int) (120 * density) + (int) (8 * density);
            int desiredHeight = rows * itemHeightPx;
            android.view.ViewGroup.LayoutParams lp = mGallery.getLayoutParams();
            if (lp.height != desiredHeight) {
                lp.height = desiredHeight;
                mGallery.setLayoutParams(lp);
            }
        } catch (Exception ignored) {}
    }

    private void saveLog() {
        Log.i(TAG, "saveLog");
        
        // Only save the log if one already exists
        if (!mHaveLog) {return;}
        
        // Save the changes to the database
        try {
            mDb.mDb.beginTransaction();
            mDb.deleteLog(mTrigId);
            int currentHour = mTime.getHour();
            int currentMinute = mTime.getMinute();
            
            mDb.createLog(mTrigId, 
                mDate.getYear(), 
                mDate.getMonth(), 
                mDate.getDayOfMonth(),
                mSendTime.isChecked()?1:0,
                currentHour, 
                currentMinute, 
                mGridref.getText().toString(), 
                mFb.getText().toString(), 
                (Condition) mCondition.getSelectedItem(), 
                // Save number of half-stars (1..10)
                Math.max(1, Math.min(10, Math.round(mScore.getRating() * 2f))), 
                mComment.getText().toString(),
                mAdminFlag.isChecked()?1:0, 
                mUserFlag.isChecked()?1:0);
            
            mDb.mDb.setTransactionSuccessful();
            Log.i(TAG, "Transaction Successful");
        } catch (Exception e) {
            Log.i(TAG, "Transaction rolled back");
        } finally {
            mDb.mDb.endTransaction();
        }
    }


    private void createNewLog() {
        // Create an empty log with default values for time, score etc
        Calendar now = Calendar.getInstance();
        mDb.createLog(mTrigId, 
                now.get(Calendar.YEAR), 
                now.get(Calendar.MONTH), 
                now.get(Calendar.DAY_OF_MONTH),
                1,
                now.get(Calendar.HOUR_OF_DAY), 
                now.get(Calendar.MINUTE), 
                "", 
                "", 
                Condition.CONDITIONNOTLOGGED, 
                6, // Start with 3.0 stars default -> 6 half-stars
                "", 
                0, 
                0);
    }
    
    private void deleteLog() {
        // delete log records from DB
        mDb.deleteLog(mTrigId);
        // delete image files from filesystem
        Cursor c = mDb.fetchPhotos(mTrigId);
        if (c!=null) {
            do {
                int photoIndex = c.getColumnIndex(DbHelper.PHOTO_PHOTO);
                int iconIndex = c.getColumnIndex(DbHelper.PHOTO_ICON);
                if (photoIndex >= 0) {
                    new File(c.getString(photoIndex)).delete();
                }
                if (iconIndex >= 0) {
                    new File(c.getString(iconIndex)).delete();
                }
            } while (c.moveToNext());
        }
        // delete photo records from DB
        mDb.deletePhotosForTrig(mTrigId);
        // Without this, the log would be saved again on leaving the screen
        showAddLogButton();
        Toast.makeText(requireContext(), "Log deleted", Toast.LENGTH_SHORT).show();
    }

    private void showAddLogButton() {
        mHaveLog = false;
        mSwitcher.setDisplayedChild(0);
        mScroll.fullScroll(View.FOCUS_UP);
    }

    
    
    private void uploadLog() {
        Log.i(TAG, "uploadLog");
        
        // check for login credentials in prefs
        
        // Check if user is logged in with Auth0 before syncing
        uk.trigpointing.android.api.AuthPreferences authPreferences = new uk.trigpointing.android.api.AuthPreferences(requireContext());
        
        if (!authPreferences.isLoggedIn()) {
            Toast.makeText(requireContext(), R.string.toastPleaseLogin, Toast.LENGTH_LONG).show();
            return;
        }
        
        saveLog();
        new SyncTask(requireContext(), this).execute(false, mTrigId);
    }

    
    @Override
    public void onDateChanged(DatePicker view, int pYear, int pMonth, int pDay) {
        Log.i(TAG, "Date changed");
        Calendar cal = Calendar.getInstance();
        int day = cal.get(Calendar.DATE);
        int month = cal.get(Calendar.MONTH);
        int year = cal.get(Calendar.YEAR);
        if ( pYear  > year
        || ( pYear == year && pMonth  > month)
        || ( pYear == year && pMonth == month && pDay > day) ) {
            view.updateDate(year, month, day);
        }
    }

    
    
    
       private void getLocation() {
            Log.i(TAG, "Start location listener and put up dialog box");
            mLocationManager = (LocationManager) requireContext().getSystemService(Context.LOCATION_SERVICE);
            
            if (!mLocationManager.isProviderEnabled (LocationManager.GPS_PROVIDER)) {
                Log.w(TAG, "GPS not enabled in system settings!");
                Toast.makeText(requireContext(), "Please enable GPS in system settings!", Toast.LENGTH_LONG).show();
                return;
            }

            // Start listening for GPS updates
           if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED && ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
               mLocationPermission.launch(
                       new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION});
               return;
           }
           mLocationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L,1.0f, this);

           LinearLayout container = new LinearLayout(requireContext());
           container.setOrientation(LinearLayout.VERTICAL);
           int paddingPx = (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 24,
                    getResources().getDisplayMetrics());
           container.setPadding(paddingPx, paddingPx, paddingPx, paddingPx);

           mProgressText = new TextView(requireContext());
           mProgressText.setText(getString(R.string.getting_gps_fix));
           container.addView(mProgressText, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

           mProgressBar = new ProgressBar(requireContext());
           mProgressBar.setIndeterminate(true);
           container.addView(mProgressBar, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

           mProgressDialog = new AlertDialog.Builder(requireContext())
                    .setView(container)
                    .setCancelable(true)
                    .create();
           mProgressDialog.show();
           mProgressDialog.setOnCancelListener (new DialogInterface.OnCancelListener() {
                @Override
                public void onCancel(DialogInterface arg0) {
                    Toast.makeText(requireContext(), "Cancelled Get location", Toast.LENGTH_SHORT).show();
                    mLocationManager.removeUpdates(LogTrigFragment.this);
                }});
        }
        

    
    @Override
    public void onLocationChanged(Location location) {
        // Found GPS location, so cancel dialog, update the GUI, and stop listening for locations

        LatLon ll = new LatLon(location);
        mGridref.setText(ll.getOSGB10());
        checkDistance();
        
        stopGettingLocation();
        Toast.makeText(requireContext(), "GPS location added", Toast.LENGTH_SHORT).show();
    }

    private void stopGettingLocation() {
        if (mProgressDialog != null) {
            mProgressDialog.dismiss();
            mLocationManager.removeUpdates(this);
        }
    }

    @Override
    public void onProviderDisabled(String provider) {
        Log.i(TAG, "GPS provider disabled");
        mProgressDialog.cancel();
    }

    @Override
    public void onProviderEnabled(String provider) {
        Log.i(TAG, "GPS provider enabled");
    }

    @Override
    public void onSynced(int status) {
        if (status == SyncTask.SUCCESS) {
            showAddLogButton();
        }
    }
}
