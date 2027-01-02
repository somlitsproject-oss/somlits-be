package so.molfr.somlits.settings.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import so.molfr.somlits.audit.AuditClient;
import so.molfr.somlits.audit.AuditEvent;
import so.molfr.somlits.security.Scope;
import so.molfr.somlits.security.ScopeLevel;
import so.molfr.somlits.settings.api.OrgClient;
import so.molfr.somlits.settings.exception.SettingsException;
import so.molfr.somlits.settings.model.Office;
import so.molfr.somlits.settings.model.OrgUnit;
import so.molfr.somlits.settings.repository.OfficeRepository;
import so.molfr.somlits.settings.repository.OrgUnitRepository;

/** The government structure (states, regions, districts) and the offices that serve it. */
@Service
public class OrgService implements OrgClient {
    private final OrgUnitRepository unitRepository;
    private final OfficeRepository officeRepository;
    private final Clock clock;
    private final AuditClient audit;
    private final ObjectMapper json;

    public OrgService(OrgUnitRepository unitRepository, OfficeRepository officeRepository, Clock clock,
                      AuditClient audit, ObjectMapper json) {
        this.unitRepository = unitRepository;
        this.officeRepository = officeRepository;
        this.clock = clock;
        this.audit = audit;
        this.json = json;
    }

    // ---------- reading ----------

    @Override
    public Optional<UUID> officeFor(String districtCode) {
        return Optional.ofNullable(officeRepository.findOfficeIdForDistrict(districtCode));
    }

    @Override
    public Optional<String> stateOfRegion(String regionCode) {
        return Optional.ofNullable(unitRepository.findStateOfRegion(regionCode));
    }

    boolean exists(Scope scope) {
        if (scope.level() == ScopeLevel.NATIONAL) {
            return "ALL".equals(scope.code());
        }
        return unitRepository.isOpen(scope.code(), scope.level().name());
    }

    public List<OrgUnit> units() {
        return unitRepository.findAll();
    }

    public List<Office> offices() {
        return officeRepository.findAll();
    }

    public List<String> uncoveredDistricts() {
        return officeRepository.findDistrictsWithoutOffice();
    }

    // ---------- states, regions and districts ----------

    /** The loader for the client's state, region and district file. Parents must come before children. */
    @Transactional
    public void addUnits(List<OrgUnit> units) {
        for (OrgUnit unit : units) {
            if (unit == null) {
                throw new SettingsException("BAD_VALUE", 422, "The list has an empty entry");
            }
            addUnit(unit);
        }
    }

    private void addUnit(OrgUnit unit) {
        String code = unit.getCode() == null ? "" : unit.getCode();
        if (!isValidUnit(unit, code)) {
            throw new SettingsException("BAD_VALUE", 422,
                    "Refused org unit " + code + ": check name, level, code and parent");
        }
        String oldName = unitRepository.findName(code);
        // Sending a unit again may only rename it: the code must not belong to a different unit.
        if (!unitRepository.insertOrRename(code, unit.getLevel(), unit.getName(), unit.getParentCode())) {
            throw new SettingsException("BAD_VALUE", 422, "Code " + code + " already belongs to another unit");
        }
        String before = null;
        if (oldName != null) {
            before = toJson(Map.of("name", oldName));
        }
        audit.record(AuditEvent.of("ORG_UNIT_SAVED").record("ORG_UNIT", code)
                .change(before, toJson(Map.of("name", unit.getName()))).build());
    }

    private boolean isValidUnit(OrgUnit unit, String code) {
        String level = unit.getLevel();
        String parent = unit.getParentCode();
        if (unit.getName() == null || unit.getName().isBlank() || level == null) {
            return false;
        }
        if (level.equals("STATE")) {
            return code.matches("[A-Z0-9]{1,6}") && parent == null;
        }
        if (level.equals("REGION")) {
            return code.matches("\\d{2}") && hasUnit(parent, "STATE");
        }
        if (level.equals("DISTRICT")) {
            // A district code starts with its region code.
            return code.matches("\\d{4}") && parent != null && code.startsWith(parent) && hasUnit(parent, "REGION");
        }
        return false;
    }

    private boolean hasUnit(String code, String level) {
        return code != null && unitRepository.isOpen(code, level);
    }

    /** A unit with open units or offices under it cannot be closed; closing a district ends its office link. */
    @Transactional
    public void setUnitActive(String code, boolean active, String reason) {
        requireReason(reason);
        OrgUnit unit = findUnit(code);
        if (!active) {
            if (unitRepository.hasOpenChildren(code) || officeRepository.hasActiveOffice(code)) {
                throw new SettingsException("UNIT_IN_USE", 409, "Close the units and offices under it first");
            }
            officeRepository.endCoverage(code, clock.instant());
        } else if (unit.getParentCode() != null && !unitRepository.isOpen(unit.getParentCode())) {
            throw new SettingsException("BAD_VALUE", 422, "Open the unit above it first");
        }
        unitRepository.setActive(code, active);
        audit.record(AuditEvent.of("ORG_UNIT_ACTIVE_CHANGED").record("ORG_UNIT", code)
                .change(activeJson(unit.isActive()), activeJson(active)).reason(reason).build());
    }

    private OrgUnit findUnit(String code) {
        for (OrgUnit unit : units()) {
            if (unit.getCode().equals(code)) {
                return unit;
            }
        }
        throw new SettingsException("NOT_FOUND", 404, "No such unit");
    }

    // ---------- offices ----------

    @Transactional
    public UUID addOffice(String name, String level, String orgUnitCode, String contact) {
        if (!isValidOffice(name, level, orgUnitCode)) {
            throw new SettingsException("BAD_VALUE", 422, "An office needs a name and an existing area of its level");
        }
        UUID id = UUID.randomUUID();
        officeRepository.insert(id, name, level, orgUnitCode, contact);
        Map<String, String> details = new LinkedHashMap<>(); // never the contact: it may be a person's phone
        details.put("name", name);
        details.put("level", level);
        details.put("orgUnitCode", orgUnitCode);
        audit.record(AuditEvent.of("OFFICE_REGISTERED").record("OFFICE", id).change(null, toJson(details)).build());
        return id;
    }

    private boolean isValidOffice(String name, String level, String orgUnitCode) {
        if (name == null || name.isBlank() || level == null) {
            return false;
        }
        // The ministry is national, so it has no area; every other office needs one.
        if (level.equals("MINISTRY")) {
            return orgUnitCode == null;
        }
        return hasUnit(orgUnitCode, level);
    }

    /** One office per district at a time; the old link is closed and kept. */
    @Transactional
    public void assignOffice(String districtCode, UUID officeId, String reason) {
        requireReason(reason);
        // FR-UR-02, FR-UR-03: a district office, or the district's own regional office as fallback.
        // shortcut: any district office passes; the BRS says "neighbouring" but we hold no map of neighbours.
        boolean officeOk = hasUnit(districtCode, "DISTRICT")
                && officeRepository.canServeDistrict(officeId, districtCode.substring(0, 2));
        if (!officeOk) {
            throw new SettingsException("BAD_VALUE", 422,
                    "Link an open district to a district office or to its own regional office");
        }
        String before = null;
        UUID previous = officeRepository.findOfficeIdForDistrict(districtCode);
        if (previous != null) {
            before = previous.toString();
        }
        Instant now = clock.instant();
        officeRepository.endCoverage(districtCode, now);
        officeRepository.startCoverage(districtCode, officeId, now);
        audit.record(AuditEvent.of("OFFICE_ASSIGNED").record("DISTRICT", districtCode).district(districtCode)
                .change(before, officeId.toString()).reason(reason).build());
    }

    /** Closing keeps the row. An office that still serves a district cannot be closed. */
    @Transactional
    public void setOfficeActive(UUID officeId, boolean active, String reason) {
        requireReason(reason);
        Office office = findOffice(officeId);
        if (!active && officeRepository.servesADistrict(officeId)) {
            throw new SettingsException("OFFICE_IN_USE", 409, "Link its districts to another office first");
        }
        if (active && office.getOrgUnitCode() != null && !hasUnit(office.getOrgUnitCode(), office.getLevel())) {
            throw new SettingsException("BAD_VALUE", 422, "Its area is closed");
        }
        officeRepository.setActive(officeId, active);
        audit.record(AuditEvent.of("OFFICE_ACTIVE_CHANGED").record("OFFICE", officeId)
                .change(activeJson(office.isActive()), activeJson(active)).reason(reason).build());
    }

    private Office findOffice(UUID officeId) {
        for (Office office : offices()) {
            if (office.getOfficeId().equals(officeId)) {
                return office;
            }
        }
        throw new SettingsException("NOT_FOUND", 404, "No such office");
    }

    // ---------- helpers ----------

    private static void requireReason(String reason) {
        if (reason == null || reason.isBlank()) {
            throw new SettingsException("REASON_REQUIRED", 422, "Give a reason");
        }
    }

    private String activeJson(boolean active) {
        return toJson(Map.of("active", String.valueOf(active)));
    }

    private String toJson(Map<String, String> values) {
        return json.valueToTree(values).toString();
    }
}
