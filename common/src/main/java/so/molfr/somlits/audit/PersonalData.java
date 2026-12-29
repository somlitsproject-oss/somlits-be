package so.molfr.somlits.audit;

import java.util.regex.Pattern;

/** Audit rows can never be changed, so personal values and secrets must never get in. */
public final class PersonalData {
    private static final Pattern FORBIDDEN = Pattern.compile(
            "\"(phone|mobile|nin|nationalId|fullName|photo|pin|otp|password|token|secret)\"\\s*:|\\+\\d{8,15}",
            Pattern.CASE_INSENSITIVE);

    private PersonalData() {}

    public static void refuse(String... values) {
        for (String v : values) {
            if (v != null && FORBIDDEN.matcher(v).find()) {
                throw new IllegalArgumentException("Personal data or a secret must not be audited; name the field only");
            }
        }
    }
}
