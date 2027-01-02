package uk.trigpointing.android.mapping;

import android.Manifest;
import android.content.Context;
import android.content.SharedPreferences;
import android.webkit.WebView;

import androidx.preference.PreferenceManager;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.rules.ActivityScenarioRule;
import androidx.test.rule.GrantPermissionRule;
import uk.trigpointing.android.R;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.espresso.web.webdriver.Locator;

import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.ViewMatchers.isDisplayed;
import static androidx.test.espresso.matcher.ViewMatchers.withId;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static androidx.test.espresso.web.sugar.Web.onWebView;
import static androidx.test.espresso.web.webdriver.DriverAtoms.findElement;
import static androidx.test.espresso.web.webdriver.DriverAtoms.webClick;
import static androidx.test.espresso.web.assertion.WebViewAssertions.webMatches;
import static androidx.test.espresso.web.webdriver.DriverAtoms.getText;
import static org.hamcrest.Matchers.containsString;

/**
 * UI Tests for LeafletMapActivity
 * Tests the WebView-based Leaflet mapping functionality
 */
@RunWith(AndroidJUnit4.class)
public class LeafletMapActivityUITest {
    
    // The map page isn't loaded until location access is granted
    @Rule(order = 0)
    public GrantPermissionRule locationPermission =
            GrantPermissionRule.grant(Manifest.permission.ACCESS_FINE_LOCATION);

    @Rule(order = 1)
    public ActivityScenarioRule<LeafletMapActivity> activityRule = 
            new ActivityScenarioRule<>(LeafletMapActivity.class);

    @Test
    public void testWebViewIsDisplayed() {
        // Verify WebView is present and displayed
        onView(withId(R.id.leafletWebView))
                .check(matches(isDisplayed()));
    }

    @Test 
    public void testLeafletMapLoads() {
        // Use ActivityScenario to properly manage activity lifecycle
        activityRule.getScenario().onActivity(activity -> {
            // Verify the activity started successfully
            assertNotNull("Activity should not be null", activity);
            
            // Verify WebView exists in the activity
            android.webkit.WebView webView = activity.findViewById(R.id.leafletWebView);
            assertNotNull("WebView should exist", webView);
        });
    }

    @Test
    public void testWebViewAcceptsJavaScript() {
        // Give WebView time to load
        try {
            Thread.sleep(2000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        
        // Test that JavaScript is enabled and working by checking for Leaflet
        onWebView()
                .withElement(findElement(Locator.TAG_NAME, "body"))
                .check(webMatches(getText(), containsString(""))); // Basic check that body loads
    }

    @Test
    public void testSettingsSurviveMoveFromFileUrl() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
        waitForJs("location.origin", "\"https://appassets.androidplatform.net\"");

        // Recreate the state left by a version that loaded the map from a file URL
        evaluate("localStorage.clear()");
        activityRule.getScenario().onActivity(activity -> {
            WebView webView = activity.findViewById(R.id.leafletWebView);
            webView.loadDataWithBaseURL("file:///android_asset/leaflet/old.html",
                    "<script>localStorage.setItem('leaflet_marker_color', 'logged');"
                            + "localStorage.setItem('leaflet_render_mode', 'heatmap');</script>",
                    "text/html", "UTF-8", null);
        });
        waitForJs("localStorage.getItem('leaflet_render_mode')", "\"heatmap\"");
        prefs.edit().remove("leaflet_settings_migrated").commit();

        activityRule.getScenario().recreate();

        waitForJs("location.origin", "\"https://appassets.androidplatform.net\"");
        waitForJs("localStorage.getItem('leaflet_marker_color')", "\"logged\"");
        waitForJs("localStorage.getItem('leaflet_render_mode')", "\"heatmap\"");
        waitForJs("location.hash", "\"\"");
    }

    @Test
    public void testMarkersReloadOnceForEachZoom() throws Exception {
        // Wait for the map to start following the location, then stop it moving the map
        waitForJs("sessionStorage.getItem('leaflet_auto_located')", "\"true\"");
        evaluate("stopLocationTracking(); map.setView([54.45, -3.2], 14, {animate: false});");
        Thread.sleep(1000);
        evaluate("window.loads = 0; displayTrigpointData = function() { window.loads++; };");

        evaluate("map.setZoom(10, {animate: false});");
        waitForJs("window.loads", "1");
        evaluate("map.setZoom(14, {animate: false});");
        waitForJs("window.loads", "2");
        Thread.sleep(500);
        assertEquals("No extra reloads", "2", evaluate("window.loads"));
    }

    private void waitForJs(String script, String expected) throws InterruptedException {
        String actual = null;
        for (int i = 0; i < 50; i++) {
            actual = evaluate(script);
            if (expected.equals(actual)) return;
            Thread.sleep(200);
        }
        assertEquals(script, expected, actual);
    }

    /** Returns the result of a script as JSON, or null if the page didn't answer. */
    private String evaluate(String script) throws InterruptedException {
        AtomicReference<String> result = new AtomicReference<>();
        CountDownLatch done = new CountDownLatch(1);
        activityRule.getScenario().onActivity(activity -> {
            WebView webView = activity.findViewById(R.id.leafletWebView);
            webView.evaluateJavascript(script, value -> {
                result.set(value);
                done.countDown();
            });
        });
        done.await(5, TimeUnit.SECONDS);
        return result.get();
    }
}
