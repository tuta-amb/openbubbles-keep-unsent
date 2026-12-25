package lol.stag.ob.runtime;

public final class CoordinatesTest {
    private static void expect(String input, double limit, Double expected) {
        Double actual = Coordinates.parse(input, limit);
        if (!java.util.Objects.equals(actual, expected)) {
            throw new AssertionError("Coordinate parser returned " + actual + " for " + input + ", expected " + expected);
        }
    }

    public static void main(String[] args) {
        expect("  40.7128 ", 90, 40.7128);
        expect("−73,9857", 180, -73.9857);
        expect("+.25", 180, 0.25);
        expect("90.000", 90, 90.0);
        expect("-90.0", 90, -90.0);
        expect("-180.", 180, -180.0);
        expect("+180", 180, 180.0);
        expect("180.000000000000001", 180, null);
        expect("-90.000000000000001", 90, null);
        expect("181", 180, null);
        expect("40.71, -73.98", 90, null);
        expect("0.1.2", 180, null);
        expect("1e2", 180, null);
        expect("NaN", 90, null);
        expect("Infinity", 90, null);
        expect("", 90, null);
        expect(null, 90, null);
        System.out.println("17 coordinate cases passed");
    }
}
