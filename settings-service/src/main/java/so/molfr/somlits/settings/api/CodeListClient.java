package so.molfr.somlits.settings.api;

import java.util.List;

public interface CodeListClient {
    record CodeItem(String code, String labelSo, String labelEn, String labelAr, boolean active, long revision) {}

    List<CodeItem> activeItems(String listName);

    boolean isActive(String listName, String code);
}
