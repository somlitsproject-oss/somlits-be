package so.molfr.somlits.settings.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import so.molfr.somlits.settings.model.Office;

/** The office table, and office_coverage: which office serves which district. */
@Repository
public class OfficeRepository {
    private final JdbcTemplate jdbc;

    public OfficeRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** The active office serving the district, or null. */
    public UUID findOfficeIdForDistrict(String districtCode) {
        List<UUID> ids = jdbc.queryForList(
                "SELECT c.office_id FROM platform.office_coverage c JOIN platform.office o USING (office_id) "
                + "WHERE c.district_code = ? AND c.valid_to IS NULL AND o.active", UUID.class, districtCode);
        if (ids.isEmpty()) {
            return null;
        }
        return ids.get(0);
    }

    public List<Office> findAll() {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT office_id, name, level, org_unit_code, contact, active FROM platform.office ORDER BY name");
        List<Office> offices = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            offices.add(new Office((UUID) row.get("office_id"), (String) row.get("name"), (String) row.get("level"),
                    (String) row.get("org_unit_code"), (String) row.get("contact"), (Boolean) row.get("active")));
        }
        return offices;
    }

    public void insert(UUID id, String name, String level, String orgUnitCode, String contact) {
        jdbc.update("INSERT INTO platform.office (office_id, name, level, org_unit_code, contact, active) "
                + "VALUES (?, ?, ?, ?, ?, true)", id, name, level, orgUnitCode, contact);
    }

    /** True for an active district office, or the active regional office of the given region. */
    public boolean canServeDistrict(UUID officeId, String regionCode) {
        long offices = jdbc.queryForObject("SELECT count(*) FROM platform.office WHERE office_id = ? AND active "
                + "AND (level = 'DISTRICT' OR level = 'REGION' AND org_unit_code = ?)",
                Long.class, officeId, regionCode);
        return offices == 1;
    }

    public boolean hasActiveOffice(String orgUnitCode) {
        long offices = jdbc.queryForObject(
                "SELECT count(*) FROM platform.office WHERE org_unit_code = ? AND active", Long.class, orgUnitCode);
        return offices > 0;
    }

    public boolean servesADistrict(UUID officeId) {
        long districts = jdbc.queryForObject(
                "SELECT count(*) FROM platform.office_coverage WHERE office_id = ? AND valid_to IS NULL",
                Long.class, officeId);
        return districts > 0;
    }

    public void setActive(UUID officeId, boolean active) {
        jdbc.update("UPDATE platform.office SET active = ? WHERE office_id = ?", active, officeId);
    }

    /** Closes the district's current office link; the row is kept. */
    public void endCoverage(String districtCode, Instant now) {
        jdbc.update("UPDATE platform.office_coverage SET valid_to = ? WHERE district_code = ? AND valid_to IS NULL",
                Timestamp.from(now), districtCode);
    }

    public void startCoverage(String districtCode, UUID officeId, Instant now) {
        jdbc.update("INSERT INTO platform.office_coverage (district_code, office_id, valid_from) VALUES (?, ?, ?)",
                districtCode, officeId, Timestamp.from(now));
    }

    public List<String> findDistrictsWithoutOffice() {
        return jdbc.queryForList("SELECT u.code FROM platform.org_unit u "
                + "WHERE u.level = 'DISTRICT' AND u.active AND NOT EXISTS ("
                + "SELECT 1 FROM platform.office_coverage c JOIN platform.office o USING (office_id) "
                + "WHERE c.district_code = u.code AND c.valid_to IS NULL AND o.active) "
                + "ORDER BY u.code", String.class);
    }
}
