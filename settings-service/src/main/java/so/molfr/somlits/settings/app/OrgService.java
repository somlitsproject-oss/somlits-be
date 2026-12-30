package so.molfr.somlits.settings.app;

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

    OrgService(JdbcClient db, Clock clock, AuditClient audit) {
        this.db = db;
        this.clock = clock;
        this.audit = audit;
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

    /** The loader for the client's state, region and district file. Parents must come before children. */
    @Transactional
    public void addUnits(List<OrgUnit> units) {
        for (OrgUnit u : units) {
            String code = u.code() == null ? "" : u.code();
            boolean ok = u.name() != null && !u.name().isBlank() && u.level() != null && switch (u.level()) {
                case "STATE" -> code.matches("[A-Z0-9]{1,6}") && u.parentCode() == null;
                case "REGION" -> code.matches("\\d{2}") && hasUnit(u.parentCode(), "STATE");
                case "DISTRICT" -> code.matches("\\d{4}") && u.parentCode() != null
                        && code.startsWith(u.parentCode()) && hasUnit(u.parentCode(), "REGION");
                default -> false;
            };
            if (!ok) throw new ApiException("BAD_VALUE", 422, "Refused org unit " + code + ": check name, level, code and parent");
            db.sql("""
                    INSERT INTO platform.org_unit (code, level, name, parent_code, active) VALUES (?, ?, ?, ?, true)
                    ON CONFLICT (code) DO UPDATE SET name = excluded.name""")
                    .params(java.util.Arrays.asList(code, u.level(), u.name(), u.parentCode())).update();
            audit.record(AuditEvent.of("ORG_UNIT_SAVED").record("ORG_UNIT", code).build());
        }
    }

    private boolean hasUnit(String code, String level) {
        return code != null && db.sql("SELECT count(*) FROM platform.org_unit WHERE code = ? AND level = ?")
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
        if (name == null || name.isBlank() || level == null || !ministry && !hasUnit(orgUnitCode, level)) {
            throw new ApiException("BAD_VALUE", 422, "An office needs a name and an existing area of its level");
        }
        UUID id = UUID.randomUUID();
        db.sql("INSERT INTO platform.office (office_id, name, level, org_unit_code, contact, active) VALUES (?, ?, ?, ?, ?, true)")
                .params(java.util.Arrays.asList(id, name, level, orgUnitCode, contact)).update();
        audit.record(AuditEvent.of("OFFICE_REGISTERED").record("OFFICE", id).build());
        return id;
    }

    /** One office per district at a time; the old link is closed and kept. */
    @Transactional
    public void assignOffice(String districtCode, UUID officeId, String reason) {
        if (reason == null || reason.isBlank()) throw new ApiException("REASON_REQUIRED", 422, "Give a reason");
        boolean officeOk = db.sql("SELECT count(*) FROM platform.office WHERE office_id = ? AND active")
                .param(officeId).query(Long.class).single() == 1;
        if (!hasUnit(districtCode, "DISTRICT") || !officeOk) {
            throw new ApiException("BAD_VALUE", 422, "Unknown district or office");
        }
        String before = officeFor(districtCode).map(UUID::toString).orElse(null);
        Timestamp now = Timestamp.from(clock.instant());
        db.sql("UPDATE platform.office_coverage SET valid_to = ? WHERE district_code = ? AND valid_to IS NULL")
                .params(now, districtCode).update();
        db.sql("INSERT INTO platform.office_coverage (district_code, office_id, valid_from) VALUES (?, ?, ?)")
                .params(districtCode, officeId, now).update();
        audit.record(AuditEvent.of("OFFICE_ASSIGNED").record("DISTRICT", districtCode).district(districtCode)
                .change(before, officeId.toString()).reason(reason).build());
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
