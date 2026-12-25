package lol.stag.ob.runtime;

final class Coordinates {
    private Coordinates() {}

    static Double parse(String value, double limit) {
        String input = value.trim().replace('\u2212', '-').replace(',', '.');
        if (!input.matches("[+-]?(?:[0-9]{1,3}(?:\\.[0-9]{0,15})?|\\.[0-9]{1,15})")) return null;
        double parsed = Double.parseDouble(input);
        return parsed >= -limit && parsed <= limit ? parsed : null;
    }
}
