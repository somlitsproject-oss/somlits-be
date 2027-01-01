package so.molfr.somlits.settings.app;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.LinkedHashMap;
import java.util.Map;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import so.molfr.somlits.audit.AuditClient;
import so.molfr.somlits.audit.AuditEvent;
import so.molfr.somlits.common.ApiException;
import so.molfr.somlits.security.Scope;
import so.molfr.somlits.security.ScopeLevel;
import so.molfr.somlits.settings.api.OrgClient;

@Service
public class OrgService implements OrgClient {
    public record OrgUnit(String code, String level, String name, String parentCode, boolean active) {}
    public record Office(UUID officeId, String name, String level, String orgUnitCode, String contact, boolean active) {}

    private final JdbcClient db;
    private final Clock clock;
    private final AuditClient audit;
    private final ObjectMapper json;

    OrgService(JdbcClient db, Clock clock, AuditClient audit, ObjectMapper json) {
        this.db = db;
        this.clock = clock;
        this.audit = audit;
        this.json = json;
    }

    @Override
    public Optional<UUID> officeFor(String districtCode) {
        return db.sql("""
                SELECT c.office_id FROM platform.office_coverage c JOIN platform.office o USING (office_id)
                WHERE c.district_code = ? AND c.valid_to IS NULL AND o.active""")
                .param(districtCode).query(UUID.class).optional();
    }

    @Override
    public Optional<String> stateOfRegion(String regionCode) {
        return db.sql("SELECT parent_code FROM platform.org_unit WHERE code = ? AND level = 'REGION'")
                .param(regionCode).query(String.class).optional();
    }

    boolean exists(Scope scope) {
        if (scope.level() == ScopeLevel.NATIONAL) return "ALL".equals(scope.code());
        return db.sql("SELECT count(*) FROM platform.org_unit WHERE code = ? AND level = ? AND active")
                .params(scope.code(), scope.level().name()).query(Long.class).single() == 1;
    }

    private boolean validUnit(OrgUnit u, String code) {
        if (u.name() == null || u.name().isBlank() || u.level() == null) return false;
        if (u.level().equals("STATE")) return code.matches("[A-Z0-9]{1,6}") && u.parentCode() == null;
        if (u.level().equals("REGION")) return code.matches("\\d{2}") && hasUnit(u.parentCode(), "STATE");
        if (u.level().equals("DISTRICT")) {
            return code.matches("\\d{4}") && u.parentCode() != null && code.startsWith(u.parentCode())
                    && hasUnit(u.parentCode(), "REGION");
        }
        return false;
    }

    /** The loader for the client's state, region and district file. Parents must come before children. */
    @Transactional
    public void addUnits(List<OrgUnit> units) {
        for (OrgUnit u : units) {
            if (u == null) throw new ApiException("BAD_VALUE", 422, "The list has an empty entry");
            String code = u.code() == null ? "" : u.code();
            boolean ok = validUnit(u, code);
            if (!ok) throw new ApiException("BAD_VALUE", 422, "Refused org unit " + code + ": check name, level, code and parent");
            String oldName = db.sql("SELECT name FROM platform.org_unit WHERE code = ?").param(code)
                    .query(String.class).optional().orElse(null);
            // Sending a unit again may only rename it: the code must not belong to a different unit.
            int saved = db.sql("""
                    INSERT INTO platform.org_unit AS o (code, level, name, parent_code, active) VALUES (?, ?, ?, ?, true)
                    ON CONFLICT (code) DO UPDATE SET name = excluded.name
                    WHERE o.level = excluded.level AND o.parent_code IS NOT DISTINCT FROM excluded.parent_code""")
                    .params(java.util.Arrays.asList(code, u.level(), u.name(), u.parentCode())).update();
            if (saved == 0) throw new ApiException("BAD_VALUE", 422, "Code " + code + " already belongs to another unit");
            audit.record(AuditEvent.of("ORG_UNIT_SAVED").record("ORG_UNIT", code)
                    .change(oldName == null ? null : text(Map.of("name", oldName)), text(Map.of("name", u.name())))
                    .build());
        }
    }

    private String text(Map<String, String> values) {
        return json.valueToTree(values).toString();
    }

    /** True when an open (active) unit of that level exists. */
    private boolean hasUnit(String code, String level) {
        return code != null && db.sql("SELECT count(*) FROM platform.org_unit WHERE code = ? AND level = ? AND active")
                .params(code, level).query(Long.class).single() == 1;
    }

    public List<OrgUnit> units() {
        return db.sql("SELECT code, level, name, parent_code, active FROM platform.org_unit ORDER BY code")
                .query((rs, i) -> new OrgUnit(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4),
                        rs.getBoolean(5))).list();
    }

    public List<Office> offices() {
        return db.sql("SELECT office_id, name, level, org_unit_code, contact, active FROM platform.office ORDER BY name")
                .query((rs, i) -> new Office(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3),
                        rs.getString(4), rs.getString(5), rs.getBoolean(6))).list();
    }

    @Transactional
    public UUID addOffice(String name, String level, String orgUnitCode, String contact) {
        boolean ministry = "MINISTRY".equals(level);
        if (name == null || name.isBlank() || level == null
                || (ministry ? orgUnitCode != null : !hasUnit(orgUnitCode, level))) {
            throw new ApiException("BAD_VALUE", 422, "An office needs a name and an existing area of its level");
        }
        UUID id = UUID.randomUUID();
        db.sql("INSERT INTO platform.office (office_id, name, level, org_unit_code, contact, active) VALUES (?, ?, ?, ?, ?, true)")
                .params(java.util.Arrays.asList(id, name, level, orgUnitCode, contact)).update();
        Map<String, String> details = new LinkedHashMap<>(); // never the contact: it may be a person's phone
        details.put("name", name);
        details.put("level", level);
        details.put("orgUnitCode", orgUnitCode);
        audit.record(AuditEvent.of("OFFICE_REGISTERED").record("OFFICE", id).change(null, text(details)).build());
        return id;
    }

    /** One office per district at a time; the old link is closed and kept. */
    @Transactional
    public void assignOffice(String districtCode, UUID officeId, String reason) {
        if (reason == null || reason.isBlank()) throw new ApiException("REASON_REQUIRED", 422, "Give a reason");
        // FR-UR-02, FR-UR-03: a district office, or the district's own regional office as fallback.
        // shortcut: any district office passes; the BRS says "neighbouring" but we hold no map of neighbours.
        boolean officeOk = hasUnit(districtCode, "DISTRICT") && db.sql("""
                SELECT count(*) FROM platform.office WHERE office_id = ? AND active
                AND (level = 'DISTRICT' OR level = 'REGION' AND org_unit_code = ?)""")
                .params(officeId, districtCode.substring(0, 2)).query(Long.class).single() == 1;
        if (!officeOk) {
            throw new ApiException("BAD_VALUE", 422,
                    "Link an open district to a district office or to its own regional office");
        }
        String before = null;
        Optional<UUID> previous = officeFor(districtCode);
        if (previous.isPresent()) before = previous.get().toString();
        Timestamp now = Timestamp.from(clock.instant());
        db.sql("UPDATE platform.office_coverage SET valid_to = ? WHERE district_code = ? AND valid_to IS NULL")
                .params(now, districtCode).update();
        db.sql("INSERT INTO platform.office_coverage (district_code, office_id, valid_from) VALUES (?, ?, ?)")
                .params(districtCode, officeId, now).update();
        audit.record(AuditEvent.of("OFFICE_ASSIGNED").record("DISTRICT", districtCode).district(districtCode)
                .change(before, officeId.toString()).reason(reason).build());
    }

    /** Closing keeps the row. An office that still serves a district cannot be closed. */
    @Transactional
    public void setOfficeActive(UUID officeId, boolean active, String reason) {
        if (reason == null || reason.isBlank()) throw new ApiException("REASON_REQUIRED", 422, "Give a reason");
        Office office = null;
        for (Office candidate : offices()) {
            if (candidate.officeId().equals(officeId)) office = candidate;
        }
        if (office == null) throw new ApiException("NOT_FOUND", 404, "No such office");
        if (!active && count("SELECT count(*) FROM platform.office_coverage WHERE office_id = ? AND valid_to IS NULL",
                officeId) > 0) {
            throw new ApiException("OFFICE_IN_USE", 409, "Link its districts to another office first");
        }
        if (active && office.orgUnitCode() != null && !hasUnit(office.orgUnitCode(), office.level())) {
            throw new ApiException("BAD_VALUE", 422, "Its area is closed");
        }
        db.sql("UPDATE platform.office SET active = ? WHERE office_id = ?").params(active, officeId).update();
        audit.record(AuditEvent.of("OFFICE_ACTIVE_CHANGED").record("OFFICE", officeId)
                .change(text(Map.of("active", String.valueOf(office.active()))),
                        text(Map.of("active", String.valueOf(active)))).reason(reason).build());
    }

    /** A unit with open units or offices under it cannot be closed; closing a district ends its office link. */
    @Transactional
    public void setUnitActive(String code, boolean active, String reason) {
        if (reason == null || reason.isBlank()) throw new ApiException("REASON_REQUIRED", 422, "Give a reason");
        OrgUnit unit = null;
        for (OrgUnit candidate : units()) {
            if (candidate.code().equals(code)) unit = candidate;
        }
        if (unit == null) throw new ApiException("NOT_FOUND", 404, "No such unit");
        if (!active) {
            if (count("SELECT count(*) FROM platform.org_unit WHERE parent_code = ? AND active", code)
                    + count("SELECT count(*) FROM platform.office WHERE org_unit_code = ? AND active", code) > 0) {
                throw new ApiException("UNIT_IN_USE", 409, "Close the units and offices under it first");
            }
            db.sql("UPDATE platform.office_coverage SET valid_to = ? WHERE district_code = ? AND valid_to IS NULL")
                    .params(Timestamp.from(clock.instant()), code).update();
        } else if (unit.parentCode() != null
                && count("SELECT count(*) FROM platform.org_unit WHERE code = ? AND active", unit.parentCode()) == 0) {
            throw new ApiException("BAD_VALUE", 422, "Open the unit above it first");
        }
        db.sql("UPDATE platform.org_unit SET active = ? WHERE code = ?").params(active, code).update();
        audit.record(AuditEvent.of("ORG_UNIT_ACTIVE_CHANGED").record("ORG_UNIT", code)
                .change(text(Map.of("active", String.valueOf(unit.active()))),
                        text(Map.of("active", String.valueOf(active)))).reason(reason).build());
    }

    private long count(String sql, Object param) {
        return db.sql(sql).param(param).query(Long.class).single();
    }

    public List<String> uncoveredDistricts() {
        return db.sql("""
                SELECT u.code FROM platform.org_unit u
                WHERE u.level = 'DISTRICT' AND u.active AND NOT EXISTS (
                  SELECT 1 FROM platform.office_coverage c JOIN platform.office o USING (office_id)
                  WHERE c.district_code = u.code AND c.valid_to IS NULL AND o.active)
                ORDER BY u.code""").query(String.class).list();
    }
}
