package so.molfr.somlits.approval.util;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** A short list of account ids kept in one text column. */
public final class Ids {
    private Ids() {
    }

    public static String join(List<UUID> ids) {
        StringBuilder text = new StringBuilder();
        if (ids != null) {
            for (UUID id : ids) {
                text.append(id).append(',');
            }
        }
        return text.toString();
    }

    public static List<UUID> split(String text) {
        List<UUID> ids = new ArrayList<>();
        for (String part : text.split(",")) {
            if (!part.isEmpty()) {
                ids.add(UUID.fromString(part));
            }
        }
        return ids;
    }
}
