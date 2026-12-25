package lol.stag.ob.runtime;

import java.math.BigDecimal;

final class Coordinates {
    private Coordinates() {}

    static Double parse(String value, double limit) {
        if (value == null || value.length() > 64) return null;
        String input = value.trim().replace('\u2212', '-').replace(',', '.');
        if (!input.matches("[+-]?(?:[0-9]{1,3}(?:\\.[0-9]{0,15})?|\\.[0-9]{1,15})")) return null;
        BigDecimal parsed = new BigDecimal(input);
        return parsed.abs().compareTo(BigDecimal.valueOf(limit)) <= 0 ? parsed.doubleValue() : null;
    }
}
