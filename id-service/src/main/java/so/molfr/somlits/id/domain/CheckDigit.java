package so.molfr.somlits.id.domain;

/** Luhn check digit, as on bank cards. */
public final class CheckDigit {
    private CheckDigit() {}

    public static int of(String digits) {
        int sum = 0;
        boolean dbl = true;
        for (int i = digits.length() - 1; i >= 0; i--, dbl = !dbl) {
            int d = digits.charAt(i) - '0';
            if (d < 0 || d > 9) throw new IllegalArgumentException("Not a digit: " + digits);
            if (dbl) d = d > 4 ? d * 2 - 9 : d * 2;
            sum += d;
        }
        return (10 - sum % 10) % 10;
    }
}
