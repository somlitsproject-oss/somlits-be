package so.molfr.somlits.auth.service;

import so.molfr.somlits.auth.exception.AuthException;
import so.molfr.somlits.security.Scope;
import so.molfr.somlits.security.ScopeLevel;

/** Checks on values that come from outside, used by several services. */
final class InputRules {
    private InputRules() {
    }

    static String phone(String phone) {
        if (phone == null || !phone.matches("\\+\\d{8,15}")) {
            throw new AuthException("BAD_VALUE", 422, "Give the phone number as +252...");
        }
        return phone;
    }

    /** A required piece of text, up to 200 characters, without spaces around it. */
    static String text(String value, String name) {
        if (value == null || value.isBlank() || value.length() > 200) {
            throw new AuthException("BAD_VALUE", 422, "Give the " + name + ", up to 200 characters");
        }
        return value.strip();
    }

    /** Region codes are 2 digits and district codes 4. The other code lists are not agreed yet. */
    static void requireArea(Scope scope) {
        String pattern;
        if (scope.level() == ScopeLevel.NATIONAL) {
            pattern = "ALL";
        } else if (scope.level() == ScopeLevel.STATE) {
            pattern = "[A-Z]{2,5}";
        } else if (scope.level() == ScopeLevel.REGION) {
            pattern = "\\d{2}";
        } else if (scope.level() == ScopeLevel.DISTRICT) {
            pattern = "\\d{4}";
        } else {
            pattern = "[A-Za-z0-9-]{1,40}";
        }
        if (!scope.code().matches(pattern)) {
            throw new AuthException("BAD_VALUE", 422, "Unknown area code");
        }
    }
}
