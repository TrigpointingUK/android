package uk.trigpointing.android.common;

import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import androidx.appcompat.app.AppCompatActivity;
import androidx.coordinatorlayout.widget.CoordinatorLayout;
import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import com.google.android.material.appbar.AppBarLayout;

import uk.trigpointing.android.R;

/**
 * Base activity that properly handles content positioning below the action bar.
 * All activities should extend this instead of AppCompatActivity directly.
 */
public abstract class BaseActivity extends AppCompatActivity {
    
    @Override
    public void setContentView(int layoutResID) {
        // Inflate the original layout
        View originalView = getLayoutInflater().inflate(layoutResID, null);
        
        // Create a CoordinatorLayout as the root
        CoordinatorLayout coordinatorLayout = new CoordinatorLayout(this);
        coordinatorLayout.setLayoutParams(new ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ));
        coordinatorLayout.setFitsSystemWindows(true);
        
        // Create a FrameLayout to hold the content below the action bar
        FrameLayout contentFrame = new FrameLayout(this);
        CoordinatorLayout.LayoutParams contentParams = new CoordinatorLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        );
        
        // This is the key: set the behavior to position below the app bar
        contentParams.setBehavior(new AppBarLayout.ScrollingViewBehavior());
        contentFrame.setLayoutParams(contentParams);
        
        // Add the original view to the content frame
        contentFrame.addView(originalView, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ));
        
        // Add the content frame to the coordinator layout
        coordinatorLayout.addView(contentFrame);
        
        // Set the coordinator layout as the content view
        super.setContentView(coordinatorLayout);
        addStatusBarBackground();
    }
    
    @Override
    public void setContentView(View view) {
        // Handle direct view setting
        CoordinatorLayout coordinatorLayout = new CoordinatorLayout(this);
        coordinatorLayout.setLayoutParams(new ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ));
        coordinatorLayout.setFitsSystemWindows(true);
        
        FrameLayout contentFrame = new FrameLayout(this);
        CoordinatorLayout.LayoutParams contentParams = new CoordinatorLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        );
        contentParams.setBehavior(new AppBarLayout.ScrollingViewBehavior());
        contentFrame.setLayoutParams(contentParams);
        
        contentFrame.addView(view, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ));
        
        coordinatorLayout.addView(contentFrame);
        super.setContentView(coordinatorLayout);
        addStatusBarBackground();
    }

    /**
     * From Android 15 the system ignores the theme's status bar colour and shows the window behind
     * the bar, which left white icons on white. Draw the colour here instead.
     */
    private void addStatusBarBackground() {
        ViewGroup decorView = (ViewGroup) getWindow().getDecorView();
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM
                || decorView.findViewById(R.id.status_bar_background) != null) {
            return;
        }
        View background = new View(this);
        background.setId(R.id.status_bar_background);
        background.setBackgroundColor(ContextCompat.getColor(this, R.color.colorPrimaryDark));
        ViewCompat.setOnApplyWindowInsetsListener(background, (view, insets) -> {
            ViewGroup.LayoutParams params = view.getLayoutParams();
            params.height = insets.getInsets(WindowInsetsCompat.Type.statusBars()).top;
            view.setLayoutParams(params);
            return insets;
        });
        decorView.addView(background, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, Gravity.TOP));
    }
}
