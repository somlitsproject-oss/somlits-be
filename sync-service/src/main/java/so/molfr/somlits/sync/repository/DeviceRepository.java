package so.molfr.somlits.sync.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import so.molfr.somlits.sync.model.Device;
import so.molfr.somlits.sync.model.DeviceStatus;
import so.molfr.somlits.sync.model.LateDevice;
import so.molfr.somlits.sync.util.DbTime;

@Repository
public class DeviceRepository {
    private static final String SELECT = "SELECT number, serial, model, status, officer_id, district, app_version, "
            + "waiting, last_sync_at, public_key FROM sync.device ";

    private final JdbcTemplate jdbc;

    public DeviceRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Device find(String number) {
        return first(jdbc.query(SELECT + "WHERE number = ?", (row, index) -> map(row, index), number));
    }

    /** Locks the row so two administrators cannot change one tablet at once. */
    public Device lock(String number) {
        return first(jdbc.query(SELECT + "WHERE number = ? FOR UPDATE", (row, index) -> map(row, index), number));
    }

    public boolean serialExists(String serial) {
        return !jdbc.queryForList("SELECT 1 FROM sync.device WHERE serial = ?", serial).isEmpty();
    }

    public void add(String number, String serial, String model, Instant now) {
        jdbc.update("INSERT INTO sync.device (number, serial, model, status, added_at) VALUES (?, ?, ?, 'RECEIVED', ?)",
                number, serial, model, DbTime.toDb(now));
    }

    public List<Device> page(String after, int limit) {
        return jdbc.query(SELECT + "WHERE number > ? ORDER BY number LIMIT ?", (row, index) -> map(row, index), after, limit);
    }

    public void setStatus(String number, String status) {
        jdbc.update("UPDATE sync.device SET status = ? WHERE number = ?", status, number);
    }

    public void assign(String number, UUID officerId, String district) {
        jdbc.update("UPDATE sync.device SET status = 'ENROLLED', officer_id = ?, district = ?, public_key = NULL, "
                + "last_sync_at = NULL, late_alerted_at = NULL WHERE number = ?", officerId, district, number);
    }

    public void setKey(String number, String publicKey, Instant now) {
        jdbc.update("UPDATE sync.device SET status = 'ACTIVE', public_key = ?, last_sync_at = ? WHERE number = ?",
                publicKey, DbTime.toDb(now), number);
    }

    public void synced(String number, Instant now) {
        jdbc.update("UPDATE sync.device SET last_sync_at = ?, late_alerted_at = NULL WHERE number = ?",
                DbTime.toDb(now), number);
    }

    public void reported(String number, int appVersion, int waiting) {
        jdbc.update("UPDATE sync.device SET app_version = ?, waiting = ? WHERE number = ?", appVersion, waiting, number);
    }

    /** Marks the late tablets as reported and returns them; two copies of the job cannot take the same one. */
    public List<LateDevice> takeLate(Instant before, Instant now, int limit) {
        return jdbc.query("UPDATE sync.device SET late_alerted_at = ? WHERE number IN (SELECT number FROM sync.device "
                        + "WHERE status = 'ACTIVE' AND late_alerted_at IS NULL AND last_sync_at < ? LIMIT ? "
                        + "FOR UPDATE SKIP LOCKED) RETURNING number, officer_id, district, last_sync_at",
                (row, count) -> new LateDevice(row.getString("number"), row.getObject("officer_id", UUID.class),
                        row.getString("district"), DbTime.read(row, "last_sync_at")),
                DbTime.toDb(now), DbTime.toDb(before), limit);
    }

    public List<DeviceStatus> status(String district, String after, Instant lateBefore, int limit) {
        String where = "WHERE d.number > ? ";
        List<Object> values = new ArrayList<>();
        values.add(after);
        if (district != null) {
            where += "AND d.district = ? ";
            values.add(district);
        }
        values.add(limit);
        return jdbc.query("SELECT d.number, d.district, d.officer_id, d.last_sync_at, d.waiting, "
                        + "(SELECT count(*) FROM sync.queue q WHERE q.device = d.number) AS processing, "
                        + "(SELECT count(*) FROM sync.receipt r WHERE r.device = d.number "
                        + "AND r.status IN ('FAILED', 'CONFLICT')) AS refused, d.status "
                        + "FROM sync.device d " + where + "ORDER BY d.number LIMIT ?",
                (row, count) -> {
                    Instant last = DbTime.read(row, "last_sync_at");
                    boolean late = row.getString("status").equals("ACTIVE") && last != null
                            && last.isBefore(lateBefore);
                    return new DeviceStatus(row.getString("number"), row.getString("district"),
                            row.getObject("officer_id", UUID.class), last, row.getInt("waiting"),
                            row.getInt("processing"), row.getInt("refused"), late);
                }, values.toArray());
    }

    /** The district the tablet was in when it was last given to this officer; null if it never was. */
    public String districtWhenHeldBy(String number, UUID officerId) {
        List<String> found = jdbc.queryForList("SELECT district FROM sync.device_history WHERE device = ? "
                + "AND officer_id = ? AND event = 'ASSIGNED' ORDER BY history_id DESC LIMIT 1", String.class,
                number, officerId);
        if (found.isEmpty()) {
            return null;
        }
        return found.get(0);
    }

    public void history(String number, String event, UUID officerId, String district, UUID actorId, Instant now) {
        jdbc.update("INSERT INTO sync.device_history (device, event, officer_id, district, actor_id, at) "
                + "VALUES (?, ?, ?, ?, ?, ?)", number, event, officerId, district, actorId, DbTime.toDb(now));
    }

    private static Device first(List<Device> found) {
        if (found.isEmpty()) {
            return null;
        }
        return found.get(0);
    }

    private static Device map(ResultSet row, int number) throws SQLException {
        return new Device(row.getString("number"), row.getString("serial"), row.getString("model"),
                row.getString("status"), row.getObject("officer_id", UUID.class), row.getString("district"),
                row.getInt("app_version"), row.getInt("waiting"), DbTime.read(row, "last_sync_at"),
                row.getString("public_key"));
    }
}
