package so.molfr.somlits.audit;

import java.util.regex.Pattern;

/** Audit rows can never be changed, so personal values and secrets must never get in. */
public final class PersonalData {
    private static final Pattern FORBIDDEN = Pattern.compile(
            "\"(phone|mobile|nin|nationalId|fullName|photo|pin|otp|password|token|secret)\"\\s*:|\\+\\d{8,15}",
            Pattern.CASE_INSENSITIVE);

    // Free text only: record ids and values may hold long numbers. 15 digits is an ear tag, so it passes.
    private static final Pattern LOCAL_NUMBER = Pattern.compile("(?<![\\w-])\\d(?: ?\\d){8,13}(?![\\w-])");

    private PersonalData() {}

    /** A reason someone typed: also refuses phone and ID numbers written without a "+". */
    public static void refuseInText(String text) {
        if (text != null && LOCAL_NUMBER.matcher(text).find()) {
            throw new IllegalArgumentException("Do not put phone or ID numbers in a reason");
        }
    }

    public static void refuse(String... values) {
        for (String v : values) {
            if (v != null && FORBIDDEN.matcher(v).find()) {
                throw new IllegalArgumentException("Personal data or a secret must not be audited; name the field only");
            }
        }
    }
}
