package uk.trigpointing.android.ar;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowCameraCharacteristics;

@RunWith(RobolectricTestRunner.class)
public class DistortionCorrectionTest {

    /**
     * The distortion correction fields were added in API 28, and the app supports API 27.
     * Using one there throws NoSuchFieldError, which crashed the AR view.
     */
    @Test
    @Config(sdk = 27)
    public void isSkippedOnAndroid81() {
        SensorARActivity.enableDistortionCorrection(
                null, ShadowCameraCharacteristics.newCameraCharacteristics());
    }
}
