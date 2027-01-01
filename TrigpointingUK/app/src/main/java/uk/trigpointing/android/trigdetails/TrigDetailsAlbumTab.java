package uk.trigpointing.android.trigdetails;

import java.util.ArrayList;

import android.content.Intent;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;
import androidx.recyclerview.widget.GridLayoutManager;
import android.widget.TextView;
import android.widget.Toast;
import uk.trigpointing.android.api.TrigApiClient;

import uk.trigpointing.android.R;
import uk.trigpointing.android.common.DisplayBitmapActivity;
import uk.trigpointing.android.types.TrigPhoto;

public class TrigDetailsAlbumTab extends TrigTabFragment {
    private long mTrigId;
    private static final String TAG="TrigDetailsAlbumTab";
    private ArrayList<TrigPhoto>     mTrigPhotos;
    private TrigDetailsAlbumGridAdapter mGridAdapter;
    private TextView                 mEmptyView;
    private TrigApiClient trigApiClient;

    public TrigDetailsAlbumTab() {
        super(R.layout.trigalbum);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        mTrigId = getTrigId();
        Log.i(TAG, "Trig_id = "+mTrigId);

        trigApiClient = new TrigApiClient(requireContext());

        // Set up grid RecyclerView similar to OS Map tab
        RecyclerView recycler = view.findViewById(R.id.trigalbum_recycler);
        mEmptyView = view.findViewById(android.R.id.empty);
        mTrigPhotos = new ArrayList<TrigPhoto>();
        mGridAdapter = new TrigDetailsAlbumGridAdapter(requireContext(), mTrigPhotos);
        
        int screenWidth = getResources().getDisplayMetrics().widthPixels;
        int columns = Math.max(2, Math.min(3, screenWidth / 500));
        recycler.setLayoutManager(new GridLayoutManager(requireContext(), columns));
        recycler.setNestedScrollingEnabled(false);
        recycler.setAdapter(mGridAdapter);
        int spacingPx = dpToPx(16);
        recycler.addItemDecoration(new GridSpacingItemDecoration(columns, spacingPx, false));

        mGridAdapter.setOnItemClickListener(new TrigDetailsAlbumGridAdapter.OnItemClickListener() {
            @Override
            public void onItemClick(int position) {
                String url = mTrigPhotos.get(position).getPhotoURL();
                Intent i = new Intent(requireContext(), DisplayBitmapActivity.class);
                i.putExtra("URL", url);
                Log.i(TAG, "Clicked photo at URL: " + url);
                startActivity(i);
            }
        });

        // get list of photos
        populatePhotos(false);        
    }

    private void populatePhotos(boolean refresh) {
        mEmptyView.setText(R.string.downloadingPhotos);
        mTrigPhotos.clear();
        mGridAdapter.notifyDataSetChanged();
        fetchTrigPhotosPage(null);
    }

    private void fetchTrigPhotosPage(String nextLink) {
        trigApiClient.listTrigPhotos(mTrigId, 100, nextLink, new TrigApiClient.ApiCallback<TrigApiClient.TrigPhotoPage>() {
            @Override
            public void onSuccess(TrigApiClient.TrigPhotoPage result) {
                runIfOpen(() -> {
                    if (result != null && result.items != null) {
                        for (TrigApiClient.TrigPhotoItem item : result.items) {
                            TrigPhoto tp = new TrigPhoto(
                                    item.name != null ? item.name : "",
                                    item.text_desc != null ? item.text_desc : "",
                                    item.photo_url,
                                    item.icon_url,
                                    item.user_name,
                                    item.log_date
                            );
                            tp.setSubject(item.type);
                            tp.setIspublic("Y".equalsIgnoreCase(item.public_ind));
                            tp.setLogID(item.log_id);
                            mTrigPhotos.add(tp);
                        }
                        mGridAdapter.notifyDataSetChanged();
                        if (result.pagination != null && result.pagination.total > 0) {
                            mEmptyView.setVisibility(View.GONE);
                        } else {
                            mEmptyView.setVisibility(View.VISIBLE);
                            mEmptyView.setText(R.string.noPhotos);
                        }
                        if (result.links != null && result.links.next != null && !result.links.next.isEmpty()) {
                            fetchTrigPhotosPage(result.links.next);
                        }
                    } else {
                        mEmptyView.setVisibility(View.VISIBLE);
                        mEmptyView.setText(R.string.noPhotos);
                    }
                });
            }

            @Override
            public void onError(String errorMessage) {
                runIfOpen(() -> {
                    Log.e(TAG, "Failed to load trig photos: " + errorMessage);
                    Toast.makeText(requireContext(), getString(R.string.error_loading_photos, errorMessage), Toast.LENGTH_LONG).show();
                    if (mTrigPhotos.isEmpty()) {
                        mEmptyView.setVisibility(View.VISIBLE);
                        mEmptyView.setText(R.string.noPhotos);
                    }
                });
            }
        });
    }

    public void refreshAlbum() {
        try {
            if (mGridAdapter != null) {
                mGridAdapter.clearImageCaches();
            }
        } catch (Exception e) {
            Log.w(TAG, "Failed to clear image cache", e);
        }

        // Recreate adapter to clear any in-memory caches
        RecyclerView recycler = requireView().findViewById(R.id.trigalbum_recycler);
        if (recycler != null) {
            mGridAdapter = new TrigDetailsAlbumGridAdapter(requireContext(), mTrigPhotos);
            recycler.setAdapter(mGridAdapter);
            mGridAdapter.setOnItemClickListener(new TrigDetailsAlbumGridAdapter.OnItemClickListener() {
                @Override
                public void onItemClick(int position) {
                    String url = mTrigPhotos.get(position).getPhotoURL();
                    Intent i = new Intent(requireContext(), DisplayBitmapActivity.class);
                    i.putExtra("URL", url);
                    Log.i(TAG, "Clicked photo at URL: " + url);
                    startActivity(i);
                }
            });
        }

        // Force reload of photo list and thumbnails
        populatePhotos(true);
    }



    private int dpToPx(int dp) {
        float density = getResources().getDisplayMetrics().density;
        return Math.round(dp * density);
    }

    // Even grid spacing decoration similar to OS Map tab
    private static class GridSpacingItemDecoration extends RecyclerView.ItemDecoration {
        private final int spanCount;
        private final int spacing;
        private final boolean includeEdge;

        GridSpacingItemDecoration(int spanCount, int spacing, boolean includeEdge) {
            this.spanCount = spanCount;
            this.spacing = spacing;
            this.includeEdge = includeEdge;
        }

        @Override
        public void getItemOffsets(android.graphics.Rect outRect, android.view.View view,
                RecyclerView parent, RecyclerView.State state) {
            int position = parent.getChildAdapterPosition(view);
            int column = position % spanCount;
            if (includeEdge) {
                outRect.left = spacing - column * spacing / spanCount;
                outRect.right = (column + 1) * spacing / spanCount;
                if (position < spanCount) {
                    outRect.top = spacing;
                }
                outRect.bottom = spacing;
            } else {
                outRect.left = column * spacing / spanCount;
                outRect.right = spacing - (column + 1) * spacing / spanCount;
                if (position >= spanCount) {
                    outRect.top = spacing;
                }
            }
        }
    }
}
