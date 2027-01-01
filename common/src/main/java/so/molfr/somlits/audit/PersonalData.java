package so.molfr.somlits.audit;

import java.util.regex.Pattern;

/** Audit rows can never be changed, so personal values and secrets must never get in. */
public final class PersonalData {
    // Field names, numbers with a "+", and e-mail addresses. The address part starts only where a word
    // starts, so a long value is read once.
    private static final Pattern FORBIDDEN = Pattern.compile(
            "\"((phone|mobile)(_?(number|no))?|msisdn|e_?mail(_?address)?|nin"
                    + "|national_?(id|identification)(_?(number|no))?|(full|first|middle|last|mother_?s?)_?name"
                    + "|date_?of_?birth|dob|passport(_?(number|no))?|photo|pin|otp|password|token|secret)\"\\s*:"
                    + "|\\+\\d{8,15}"
                    + "|(?<![\\w.+-])[\\w.+-]++@[\\w-]++\\.[a-z]{2}",
            Pattern.CASE_INSENSITIVE);

    // Free text only: record ids and values may hold long numbers. 15 digits is an ear tag, so it passes.
    private static final Pattern LOCAL_NUMBER = Pattern.compile("(?<![\\w-])\\d(?: ?\\d){8,13}(?![\\w-])");

    private PersonalData() {}

    /** A reason someone typed: also refuses phone and ID numbers written without a "+". */
    public static void refuseInText(String text) {
        if (text != null && looksLikeNumber(text)) {
            throw new IllegalArgumentException("Do not put phone or ID numbers in a reason");
        }
    }

    /** A phone or ID number written without a "+". */
    public static boolean looksLikeNumber(String value) {
        return LOCAL_NUMBER.matcher(value).find();
    }

    public static void refuse(String... values) {
        for (String v : values) {
            if (v != null && FORBIDDEN.matcher(v).find()) {
                throw new IllegalArgumentException("Personal data or a secret must not be audited; name the field only");
            }
        }
    }
}
