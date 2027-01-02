package so.molfr.somlits.auth.repository;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import so.molfr.somlits.auth.model.NewStaff;
import so.molfr.somlits.auth.model.StaffDetails;
import so.molfr.somlits.auth.model.StaffRole;
import so.molfr.somlits.auth.model.StaffSummary;
import so.molfr.somlits.auth.util.DbTime;

/** The staff_profile table. */
@Repository
public class StaffRepository {
    private final JdbcTemplate jdbc;

    public StaffRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void insert(UUID accountId, String staffNumber, NewStaff staff, UUID createdBy, Instant now) {
        jdbc.update("INSERT INTO auth.staff_profile "
                + "(account_id, staff_number, full_name, national_id, phone, office, job, created_by, created_at) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                accountId, staffNumber, staff.getFullName(), staff.getNationalId(), staff.getPhone(),
                staff.getOffice(), staff.getJob(), createdBy, DbTime.toTimestamp(now));
    }

    public boolean exists(UUID accountId) {
        return count("SELECT count(*) FROM auth.staff_profile WHERE account_id = ?", accountId) > 0;
    }

    public boolean nationalIdExists(String nationalId) {
        return count("SELECT count(*) FROM auth.staff_profile WHERE national_id = ?", nationalId) > 0;
    }

    public boolean nationalIdTakenByOther(String nationalId, UUID except) {
        return count("SELECT count(*) FROM auth.staff_profile WHERE national_id = ? AND account_id <> ?",
                nationalId, except) > 0;
    }

    public boolean phoneExists(String phone) {
        return count("SELECT count(*) FROM auth.staff_profile WHERE phone = ?", phone) > 0;
    }

    public void keepOldDetails(UUID accountId, UUID changedBy, Instant now) {
        jdbc.update("INSERT INTO auth.account_history "
                + "(account_id, full_name, national_id, phone, office, job, changed_by, changed_at) "
                + "SELECT account_id, full_name, national_id, phone, office, job, ?, ? "
                + "FROM auth.staff_profile WHERE account_id = ?",
                changedBy, DbTime.toTimestamp(now), accountId);
    }

    public void update(UUID accountId, String fullName, String nationalId, String phone, String office, String job) {
        jdbc.update("UPDATE auth.staff_profile SET full_name = ?, national_id = ?, phone = ?, office = ?, job = ? "
                + "WHERE account_id = ?", fullName, nationalId, phone, office, job, accountId);
    }

    /** Account and staff details together, or null when there is no such account. */
    public StaffDetails findDetails(UUID accountId, List<StaffRole> roles) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT a.kind, a.status, s.staff_number, s.full_name, s.national_id, "
                + "coalesce(s.phone, a.phone) AS phone, s.office, s.job "
                + "FROM auth.auth_account a LEFT JOIN auth.staff_profile s USING (account_id) "
                + "WHERE a.account_id = ?", accountId);
        if (rows.isEmpty()) {
            return null;
        }
        Map<String, Object> row = rows.get(0);
        return new StaffDetails(accountId, (String) row.get("kind"), (String) row.get("status"),
                (String) row.get("staff_number"), (String) row.get("full_name"), (String) row.get("national_id"),
                (String) row.get("phone"), (String) row.get("office"), (String) row.get("job"), roles);
    }

    /** Staff accounts in staff number order, starting after the given number. */
    public List<StaffSummary> findPage(String after, int size) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT a.account_id, a.status, s.staff_number, s.full_name, s.office, s.job "
                + "FROM auth.staff_profile s JOIN auth.auth_account a USING (account_id) "
                + "WHERE s.staff_number > ? ORDER BY s.staff_number LIMIT ?", after, size);
        List<StaffSummary> page = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            page.add(new StaffSummary((UUID) row.get("account_id"), (String) row.get("status"),
                    (String) row.get("staff_number"), (String) row.get("full_name"), (String) row.get("office"),
                    (String) row.get("job")));
        }
        return page;
    }

    private long count(String sql, Object... params) {
        return jdbc.queryForObject(sql, Long.class, params);
    }
}
