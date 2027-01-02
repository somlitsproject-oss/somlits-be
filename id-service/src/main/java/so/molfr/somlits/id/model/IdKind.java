package so.molfr.somlits.id.model;

import java.util.regex.Matcher;
import java.util.regex.Pattern;
import so.molfr.somlits.id.util.CheckDigit;

/** Every number format in one place: the pattern to check it and how to build it. */
public enum IdKind {
    OWNER("SO-(\\d{2})-(\\d{7})-(\\d)", 7, Counter.REGION),
    KEEPER("KP-(\\d{2})-(\\d{7})-(\\d)", 7, Counter.REGION),
    PIN("(\\d{4})(\\d{5})(\\d)", 5, Counter.DISTRICT),
    BUSINESS("SOB-\\d{9}", 9, Counter.ALL),
    LICENCE("TRD-\\d{2}-\\d{5}", 5, Counter.REGION),
    STAFF("STF-\\d{6}", 6, Counter.ALL),
    TABLET("TAB-\\d{4}", 4, Counter.ALL),
    IMPORT_AUTHORITY("IA-\\d{4}-[A-Z]{2}", 4, Counter.ALL),
    HELPDESK("HDA-\\d{4}", 4, Counter.ALL),
    SOC("SOCA-\\d{4}", 4, Counter.ALL),
    HERD("HRD-\\d{2}-\\d{6}", 6, Counter.REGION),
    PERMIT("MP-\\d{2}-\\d{4}-\\d{6}", 6, Counter.REGION_YEAR),
    TRANSFER("TR-\\d{2}-\\d{6}", 6, Counter.YEAR),
    CONSIGNMENT("CNS-\\d{4}-\\d{6}", 6, Counter.YEAR),
    EXPORT_CERT("SO-[A-Z]{2}-\\d{4}-\\d{6}", 6, Counter.COUNTRY_YEAR),
    // Checked here, never issued here.
    ANIMAL("706\\d{12}", 0, null),
    TMP("TMP-[A-Z0-9]+(-[A-Z0-9]+)*-\\d{6}", 0, null);

    /** What a running counter is counted per. */
    public enum Counter { ALL, REGION, DISTRICT, REGION_YEAR, YEAR, COUNTRY_YEAR }

    private final Pattern pattern;
    private final int width;      // how many digits the running number has
    private final Counter counter;

    IdKind(String regex, int width, Counter counter) {
        this.pattern = Pattern.compile(regex);
        this.width = width;
        this.counter = counter;
    }

    public Counter getCounter() {
        return counter;
    }

    public boolean isIssuable() {
        return counter != null;
    }

    /** The largest running number that fits, for example 9999 for 4 digits. */
    public long maxNumber() {
        long max = 0;
        for (int i = 0; i < width; i++) {
            max = max * 10 + 9;
        }
        return max;
    }

    public boolean isValid(String value) {
        if (value == null) {
            return false;
        }
        Matcher matcher = pattern.matcher(value);
        if (!matcher.matches()) {
            return false;
        }
        // Only these three kinds end with a check digit.
        if (this == OWNER || this == KEEPER || this == PIN) {
            int expected = CheckDigit.of(matcher.group(1) + matcher.group(2));
            int actual = Integer.parseInt(matcher.group(3));
            return expected == actual;
        }
        return true;
    }

    public String format(IdScope scope, int year, long sequence) {
        // Pad with leading zeros: 42 with width 4 becomes "0042".
        String number = String.format("%0" + width + "d", sequence);
        String region = scope.getRegion();
        switch (this) {
            case OWNER:
                return "SO-" + region + "-" + number + "-" + CheckDigit.of(region + number);
            case KEEPER:
                return "KP-" + region + "-" + number + "-" + CheckDigit.of(region + number);
            case PIN:
                String digits = region + scope.getDistrict() + number;
                return digits + CheckDigit.of(digits);
            case BUSINESS:
                return "SOB-" + number;
            case LICENCE:
                return "TRD-" + region + "-" + number;
            case STAFF:
                return "STF-" + number;
            case TABLET:
                return "TAB-" + number;
            case IMPORT_AUTHORITY:
                return "IA-" + number + "-" + scope.getCountry();
            case HELPDESK:
                return "HDA-" + number;
            case SOC:
                return "SOCA-" + number;
            case HERD:
                return "HRD-" + region + "-" + number;
            case PERMIT:
                return "MP-" + region + "-" + year + "-" + number;
            case TRANSFER:
                String shortYear = String.format("%02d", year % 100);
                return "TR-" + shortYear + "-" + number;
            case CONSIGNMENT:
                return "CNS-" + year + "-" + number;
            case EXPORT_CERT:
                return "SO-" + scope.getCountry() + "-" + year + "-" + number;
            default:
                throw new IllegalStateException(name() + " is not issued here");
        }
    }
}
