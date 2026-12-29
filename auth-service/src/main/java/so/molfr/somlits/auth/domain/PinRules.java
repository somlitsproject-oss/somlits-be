package so.molfr.somlits.auth.domain;

public final class PinRules {
    private PinRules() {}

    /** 4 to 6 digits, not all the same and not a straight run such as 1234 or 4321. */
    public static boolean strong(String pin) {
        if (pin == null || !pin.matches("\\d{4,6}")) return false;
        int step = pin.charAt(1) - pin.charAt(0);
        if (Math.abs(step) > 1) return true;
        for (int i = 2; i < pin.length(); i++) {
            if (pin.charAt(i) - pin.charAt(i - 1) != step) return true;
        }
        return false;
    }
}
