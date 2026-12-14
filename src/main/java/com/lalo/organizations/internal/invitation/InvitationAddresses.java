package com.lalo.organizations.internal.invitation;

import com.lalo.shared.*;
import java.util.*;

/** TRD 12.7: validate and normalize, report errors by position, keep the first of each duplicate. */
final class InvitationAddresses {

    static List<String> normalize(List<String> raw) { // throws ApiException.validation(...)
        var violations = new ArrayList<FieldViolation>();
        var seen = new LinkedHashSet<String>();
        for (int i = 0; i < raw.size(); i++) {
            var address = trimAsciiSpaces(raw.get(i));
            if (!validAsciiAddress(address))
                violations.add(new FieldViolation("emails[" + i + "]", "INVALID_FORMAT", "Use a valid email address."));
            else seen.add(address.toLowerCase(Locale.ROOT));
        }
        if (!violations.isEmpty()) throw ApiException.validation(violations);
        return List.copyOf(seen);
    }

    private static String trimAsciiSpaces(String value) {
        int start = 0, end = value.length();
        while (start < end && value.charAt(start) == ' ') start++;
        while (end > start && value.charAt(end - 1) == ' ') end--;
        return value.substring(start, end);
    }

    private static boolean validAsciiAddress(String value) {
        int at = value.indexOf('@');
        if (value.length() > 254 || at < 1 || at > 64 || !value.matches("[!-~]+")) return false;
        String local = value.substring(0, at);
        if (!local.matches("[a-zA-Z0-9!#$%&'*+/=?^_`{|}~.-]+")
                || local.startsWith(".")
                || local.endsWith(".")
                || local.contains("..")) return false;
        String[] labels = value.substring(at + 1).split("\\.", -1);
        for (String label : labels) if (!label.matches("[a-zA-Z0-9](?:[a-zA-Z0-9-]{0,61}[a-zA-Z0-9])?")) return false;
        return labels.length >= 2;
    }
}
