package uk.trigpointing.android.trigdetails;

import static org.junit.Assert.assertEquals;

import org.junit.After;
import org.junit.Test;

import java.util.Locale;

public class NavigationUriTest {
    private final Locale originalLocale = Locale.getDefault();

    @After
    public void tearDown() {
        Locale.setDefault(originalLocale);
    }

    @Test
    public void usesDecimalPointsInEveryLanguage() {
        Locale.setDefault(Locale.GERMANY);
        assertEquals("google.navigation:q=54.454200,-3.211600",
                TrigDetailsActivity.navigationUri(54.4542, -3.2116));
    }
}
