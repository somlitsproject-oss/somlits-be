package so.molfr.somlits.id.util;

public final class CheckDigit {
    private CheckDigit() {
    }

    public static int of(String digits) {
        int sum = 0;
        boolean doubleIt = true;
        // Walk from right to left, doubling every second digit.
        for (int i = digits.length() - 1; i >= 0; i--) {
            int digit = digits.charAt(i) - '0';
            if (digit < 0 || digit > 9) {
                throw new IllegalArgumentException("Not a digit: " + digits);
            }
            if (doubleIt) {
                digit = digit * 2;
                if (digit > 9) {
                    digit = digit - 9;
                }
            }
            sum = sum + digit;
            doubleIt = !doubleIt;
        }
        return (10 - sum % 10) % 10;
    }
}
