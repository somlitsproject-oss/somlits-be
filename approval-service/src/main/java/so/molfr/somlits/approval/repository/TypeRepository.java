package so.molfr.somlits.approval.repository;

import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;
import so.molfr.somlits.approval.model.ApprovalType;
import so.molfr.somlits.approval.model.Choice;
import so.molfr.somlits.approval.model.Route;
import so.molfr.somlits.security.ScopeLevel;

/** Approval types, their choices and who approves them. */
@Repository
public class TypeRepository {
    private static final RowMapper<ApprovalType> TYPE = (row, number) -> new ApprovalType(row.getString("type_code"),
            row.getString("name"), row.getString("owner_service"), row.getInt("target_days"),
            row.getBoolean("same_day"), row.getInt("reminder_days"), row.getBoolean("can_switch_off"));
    private static final RowMapper<Route> ROUTE = (row, number) -> new Route(row.getString("type_code"),
            row.getString("tier"), row.getString("role_code"), ScopeLevel.valueOf(row.getString("scope_level")),
            row.getObject("account_id", UUID.class));

    private final JdbcTemplate jdbc;

    public TypeRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Returns null when there is no such type. */
    public ApprovalType find(String typeCode) {
        List<ApprovalType> types = jdbc.query("SELECT * FROM approval.approval_type WHERE type_code = ?", TYPE, typeCode);
        if (types.isEmpty()) {
            return null;
        }
        return types.get(0);
    }

    public List<ApprovalType> findAll() {
        return jdbc.query("SELECT * FROM approval.approval_type ORDER BY type_code", TYPE);
    }

    public List<Choice> findChoices(String typeCode) {
        return jdbc.query("SELECT * FROM approval.type_choice WHERE type_code = ?",
                (row, number) -> new Choice(row.getString("choice_code"), row.getString("result"),
                        row.getBoolean("reason_required")), typeCode);
    }

    public List<Route> findRoutes(String typeCode) {
        return jdbc.query("SELECT * FROM approval.route WHERE type_code = ? ORDER BY tier", ROUTE, typeCode);
    }

    public List<Route> findAllRoutes() {
        return jdbc.query("SELECT * FROM approval.route ORDER BY type_code, tier", ROUTE);
    }

    public void saveRoute(Route route) {
        jdbc.update("INSERT INTO approval.route (type_code, tier, role_code, scope_level, account_id) "
                + "VALUES (?, ?, ?, ?, ?) ON CONFLICT (type_code, tier) DO UPDATE SET role_code = EXCLUDED.role_code, "
                + "scope_level = EXCLUDED.scope_level, account_id = EXCLUDED.account_id",
                route.getTypeCode(), route.getTier(), route.getRoleCode(), route.getScopeLevel().name(),
                route.getAccountId());
    }
}
