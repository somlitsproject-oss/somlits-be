package so.molfr.somlits.settings.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import so.molfr.somlits.audit.AuditClient;
import so.molfr.somlits.audit.AuditEvent;
import so.molfr.somlits.settings.exception.SettingsException;
import so.molfr.somlits.settings.model.CodeItem;
import so.molfr.somlits.settings.model.CodeLabels;
import so.molfr.somlits.settings.repository.CodeItemRepository;

/** Code lists such as species. Items are switched off, never deleted. */
@Service
public class CodeListService {
    private final CodeItemRepository repository;
    private final AuditClient audit;
    private final ObjectMapper json;

    public CodeListService(CodeItemRepository repository, AuditClient audit, ObjectMapper json) {
        this.repository = repository;
        this.audit = audit;
        this.json = json;
    }

    public List<CodeItem> activeItems(String listName) {
        return repository.findActive(listName);
    }

    /** Every item changed after the revision, including deactivated ones, so a tablet can catch up. */
    public List<CodeItem> changesSince(String listName, long revision) {
        return repository.findChangedSince(listName, revision);
    }

    public boolean isActive(String listName, String code) {
        for (CodeItem item : activeItems(listName)) {
            if (item.getCode().equals(code)) {
                return true;
            }
        }
        return false;
    }

    @Transactional
    public void save(String listName, String code, String so, String en, String ar, boolean active, String reason) {
        if (so == null || so.isBlank() || en == null || en.isBlank()) {
            throw new SettingsException("BAD_VALUE", 422, "A Somali and an English label are required");
        }
        if (reason == null || reason.isBlank()) {
            throw new SettingsException("REASON_REQUIRED", 422, "Give a reason");
        }
        repository.lockForWriting();
        // A new list comes with a migration, like a new setting: a mistyped name must not create one.
        if (!repository.listExists(listName)) {
            throw new SettingsException("UNKNOWN_LIST", 404, "No such list: " + listName);
        }
        String before = null;
        CodeItem old = repository.find(listName, code);
        if (old != null) {
            before = toJson(new CodeLabels(old.getLabelSo(), old.getLabelEn(), old.getLabelAr(), old.isActive()));
        }
        repository.save(listName, code, so, en, ar, active);
        String after = toJson(new CodeLabels(so, en, ar, active));
        audit.record(AuditEvent.of("CODE_ITEM_SAVED").record("CODE_ITEM", listName + ":" + code)
                .change(before, after).reason(reason).build());
    }

    private String toJson(CodeLabels labels) {
        return json.valueToTree(labels).toString();
    }
}
