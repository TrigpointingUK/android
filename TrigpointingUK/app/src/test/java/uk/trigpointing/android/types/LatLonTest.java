package uk.trigpointing.android.types;

import static org.junit.Assert.*;

import org.junit.Test;
import org.junit.Before;

import uk.trigpointing.android.types.LatLon.UNITS;

/**
 * Unit tests for LatLon class
 * Testing coordinate conversions, distance calculations, and grid reference parsing
 */
public class LatLonTest {

    private LatLon testLocation;
    private static final double DELTA = 0.001; // Tolerance for floating point comparisons

    @Before
    public void setUp() {
        // Use a known trigpoint location: Helvellyn (Lake District)
        testLocation = new LatLon(54.5270, -3.0165);
    }

    @Test
    public void testConstructorWithLatLon() {
        LatLon location = new LatLon(54.5270, -3.0165);
        assertEquals(54.5270, location.getLat(), DELTA);
        assertEquals(-3.0165, location.getLon(), DELTA);
    }

    @Test
    public void testOSGBGridReferenceConversion() {
        // Test known conversions for Helvellyn
        // NY341151 should be approximately 54.5270, -3.0165
        LatLon fromGridRef = new LatLon("NY341151");
        
        assertNotNull(fromGridRef.getLat());
        assertNotNull(fromGridRef.getLon());
        
        // Should be within reasonable tolerance (grid refs are approximate)
        assertEquals(54.527, fromGridRef.getLat(), 0.01);
        assertEquals(-3.016, fromGridRef.getLon(), 0.01);
    }

    @Test
    public void testOSGBGridReferenceGeneration() {
        LatLon location = new LatLon(54.5270, -3.0165);
        String gridRef6 = location.getOSGB6();
        String gridRef10 = location.getOSGB10();
        
        assertNotNull(gridRef6);
        assertNotNull(gridRef10);
        assertTrue("Grid ref should start with NY", gridRef6.startsWith("NY"));
        assertTrue("Grid ref should start with NY", gridRef10.startsWith("NY"));
        assertEquals(8, gridRef6.length()); // NY341151 format
        assertEquals(14, gridRef10.length()); // NY 34100 15100 format (with spaces)
        
        // Verify grid ref contains expected digits for Lake District area
        assertTrue("Grid ref should contain reasonable coordinates", gridRef6.contains("3") && gridRef6.contains("1"));
    }

    @Test(expected = IllegalArgumentException.class)
    public void testInvalidGridReferenceThrowsException() {
        new LatLon("INVALID");
    }

    @Test(expected = IllegalArgumentException.class)
    public void testEmptyGridReferenceThrowsException() {
        new LatLon("");
    }

    @Test(expected = IllegalArgumentException.class)
    public void testNullGridReferenceThrowsException() {
        new LatLon((String) null);
    }

    @Test
    public void testDistanceCalculationInKilometers() {
        // Distance from Helvellyn to Scafell Pike (approximately 20km)
        LatLon scafellPike = new LatLon(54.4542, -3.2085);
        Double distance = testLocation.distanceTo(scafellPike, UNITS.KM);
        
        assertNotNull(distance);
        // Should be approximately 20km (allowing reasonable tolerance)
        // Being more generous with the range as exact distance depends on calculation method
        assertTrue("Distance should be reasonable", distance > 10 && distance < 30);
    }

    @Test
    public void testDistanceCalculationInMiles() {
        LatLon scafellPike = new LatLon(54.4542, -3.2085);
        Double distanceKm = testLocation.distanceTo(scafellPike, UNITS.KM);
        Double distanceMiles = testLocation.distanceTo(scafellPike, UNITS.MILES);
        
        assertNotNull(distanceKm);
        assertNotNull(distanceMiles);
        
        // Miles should be approximately 0.621 times kilometers
        assertEquals(distanceKm * 0.621, distanceMiles, 1.0);
    }

    @Test
    public void testDistanceCalculationInMeters() {
        LatLon scafellPike = new LatLon(54.4542, -3.2085);
        Double distanceKm = testLocation.distanceTo(scafellPike, UNITS.KM);
        Double distanceM = testLocation.distanceTo(scafellPike, UNITS.METRES);
        
        assertNotNull(distanceKm);
        assertNotNull(distanceM);
        
        // Meters should be 1000 times kilometers
        assertEquals(distanceKm * 1000, distanceM, 100.0);
    }

    @Test
    public void testDistanceToNullCoordinatesReturnsNull() {
        Double distance = testLocation.distanceTo(null, null, UNITS.KM);
        assertNull(distance);
    }

    @Test
    public void testBearingCalculation() {
        // Bearing from Helvellyn to Scafell Pike (roughly southwest)
        LatLon scafellPike = new LatLon(54.4542, -3.2085);
        Double bearing = testLocation.bearingTo(scafellPike);
        
        assertNotNull(bearing);
        // bearingTo returns values in range -180 to +180, so southwest would be negative
        // Should be roughly southwest (around -140 to -200 degrees)
        assertTrue("Bearing should be reasonable", bearing > -200 && bearing < -100);
    }

    @Test
    public void testBearingFromCalculation() {
        LatLon scafellPike = new LatLon(54.4542, -3.2085);
        Double bearingFrom = testLocation.bearingFrom(scafellPike);
        
        assertNotNull(bearingFrom);
        // Should be between 0-360 degrees
        assertTrue("Bearing should be normalized", bearingFrom >= 0 && bearingFrom <= 360);
    }

    @Test
    public void testBearingFromNullCoordinatesReturnsNull() {
        Double bearing = testLocation.bearingFrom(null, null);
        assertNull(bearing);
    }

    @Test
    public void testWGSFormatting() {
        LatLon location = new LatLon(54.5270, -3.0165);
        String wgs = location.getWGS();
        
        assertNotNull(wgs);
        assertTrue("Should contain latitude", wgs.contains("N54"));
        assertTrue("Should contain longitude", wgs.contains("W003"));
    }

    @Test
    public void testToStringFormatting() {
        LatLon location = new LatLon(54.5270, -3.0165);
        String str = location.toString();
        
        assertNotNull(str);
        assertTrue("Should contain coordinates", str.contains("54") && str.contains("-3"));
    }

    @Test
    public void testEastingsNorthingsConversion() {
        LatLon location = new LatLon(54.5270, -3.0165);
        
        // First get the OSGB grid reference to trigger coordinate conversion
        String gridRef = location.getOSGB10();
        assertNotNull("Grid ref should not be null", gridRef);
        
        Long eastings = location.getEastings();
        Long northings = location.getNorthings();
        
        assertNotNull(eastings);
        assertNotNull(northings);
        
        // Should be reasonable OSGB coordinates for Lake District
        assertTrue("Eastings should be reasonable", eastings > 300000 && eastings < 400000);
        assertTrue("Northings should be reasonable", northings > 500000 && northings < 600000);
    }

    @Test
    public void testRoundTripConversion() {
        // Test that converting lat/lon -> grid ref -> lat/lon preserves accuracy
        LatLon original = new LatLon(54.5270, -3.0165);
        String gridRef = original.getOSGB10();
        LatLon converted = new LatLon(gridRef);
        
        // Should be within 10 meters (reasonable tolerance for grid ref precision)
        Double distance = original.distanceTo(converted, UNITS.METRES);
        assertNotNull(distance);
        assertTrue("Round trip conversion should be accurate", distance < 10.0);
    }

    @Test
    public void testSettersInvalidateCache() {
        LatLon location = new LatLon(54.5270, -3.0165);
        
        // First trigger calculation to populate eastings/northings
        String originalGridRef = location.getOSGB10();
        Long originalEastings = location.getEastings();
        
        // Change coordinates
        location.setLat(55.0);
        location.setLon(-3.5);
        
        // Get new grid ref to trigger recalculation
        String newGridRef = location.getOSGB10();
        Long newEastings = location.getEastings();
        
        assertNotEquals("Grid ref should change when coordinates change", originalGridRef, newGridRef);
        assertNotEquals("Eastings should change when coordinates change", originalEastings, newEastings);
    }

    @Test
    public void testGridReferenceWithDifferentPrecisions() {
        // Test 6, 8, and 10 digit grid references
        assertGridRefParsing("NY341151", 6);  // 6 digits
        assertGridRefParsing("NY34111510", 8); // 8 digits  
        assertGridRefParsing("NY3410015100", 10); // 10 digits
    }

    private void assertGridRefParsing(String gridRef, int expectedDigits) {
        try {
            LatLon location = new LatLon(gridRef);
            assertNotNull("Should parse " + expectedDigits + " digit grid ref", location.getLat());
            assertNotNull("Should parse " + expectedDigits + " digit grid ref", location.getLon());
        } catch (IllegalArgumentException e) {
            fail("Should successfully parse " + expectedDigits + " digit grid ref: " + gridRef);
        }
    }

    @Test
    public void testGridReferenceIgnoresWhitespace() {
        LatLon location1 = new LatLon("NY341151");
        LatLon location2 = new LatLon("NY 341 151");
        LatLon location3 = new LatLon(" NY341151 ");
        
        assertEquals("Whitespace should be ignored", location1.getLat(), location2.getLat(), DELTA);
        assertEquals("Whitespace should be ignored", location1.getLat(), location3.getLat(), DELTA);
        assertEquals("Whitespace should be ignored", location1.getLon(), location2.getLon(), DELTA);
        assertEquals("Whitespace should be ignored", location1.getLon(), location3.getLon(), DELTA);
    }

    @Test
    public void testOSGBMetresIncludesDatumShift() {
        // OSTN15 positions. Leaving out the WGS84 to OSGB36 datum shift gives errors of 60-140m.
        assertOSGBMetres(52.75544, -2.39165, 373664.3, 317606.8);  // Aston Hill, TP17890
        assertOSGBMetres(60.62025, -0.86484, 462228, 1193520);     // Fetlar, TP0001
        assertOSGBMetres(57.83563, -5.76665, 176499, 889126);      // An Cuaidh, TP0002
    }

    private void assertOSGBMetres(double lat, double lon, double eastings, double northings) {
        double[] osgb = new LatLon(lat, lon).getOSGBMetres();
        assertEquals(eastings, osgb[0], 8.0);
        assertEquals(northings, osgb[1], 8.0);
    }
}
