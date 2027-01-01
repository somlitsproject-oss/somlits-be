package so.molfr.somlits.id.domain;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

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
    public final int width;
    public final Counter counter;

    IdKind(String regex, int width, Counter counter) {
        this.pattern = Pattern.compile(regex);
        this.width = width;
        this.counter = counter;
    }

    public boolean issuable() { return counter != null; }

    public long max() { return (long) Math.pow(10, width) - 1; }

    public boolean isValid(String value) {
        if (value == null) return false;
        Matcher m = pattern.matcher(value);
        if (!m.matches()) return false;
        if (this != OWNER && this != KEEPER && this != PIN) return true;
        return CheckDigit.of(m.group(1) + m.group(2)) == Integer.parseInt(m.group(3));
    }

    public String format(IdScope s, int year, long seq) {
        String n = String.format("%0" + width + "d", seq);
        switch (this) {
            case OWNER:
                return "SO-" + s.region() + "-" + n + "-" + CheckDigit.of(s.region() + n);
            case KEEPER:
                return "KP-" + s.region() + "-" + n + "-" + CheckDigit.of(s.region() + n);
            case PIN:
                String digits = s.region() + s.district() + n;
                return digits + CheckDigit.of(digits);
            case BUSINESS:
                return "SOB-" + n;
            case LICENCE:
                return "TRD-" + s.region() + "-" + n;
            case STAFF:
                return "STF-" + n;
            case TABLET:
                return "TAB-" + n;
            case IMPORT_AUTHORITY:
                return "IA-" + n + "-" + s.country();
            case HELPDESK:
                return "HDA-" + n;
            case SOC:
                return "SOCA-" + n;
            case HERD:
                return "HRD-" + s.region() + "-" + n;
            case PERMIT:
                return "MP-" + s.region() + "-" + year + "-" + n;
            case TRANSFER:
                return "TR-" + String.format("%02d", year % 100) + "-" + n;
            case CONSIGNMENT:
                return "CNS-" + year + "-" + n;
            case EXPORT_CERT:
                return "SO-" + s.country() + "-" + year + "-" + n;
            default:
                throw new IllegalStateException(name() + " is not issued here");
        }
    }
}
