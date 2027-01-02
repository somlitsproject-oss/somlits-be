package so.molfr.somlits.approval;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import so.molfr.somlits.common.Req;

class PartitionTest extends ApprovalTestBase {
    @Test
    @Req("NFR-03")
    void rowsLandInTheirMonth() throws Exception {
        String id = create("A3", "k1");
        assertEquals("approval.request_2027_01", admin().queryForObject(
                "SELECT tableoid::regclass::text FROM approval.request WHERE request_id = ?::uuid", String.class, id));
        assertEquals("approval.history_2027_01", admin().queryForObject(
                "SELECT tableoid::regclass::text FROM approval.history WHERE request_id = ?::uuid", String.class, id));
        // Looking up by id and its time touches one month only.
        String plan = String.join("\n", admin().queryForList("EXPLAIN SELECT * FROM approval.request "
                + "WHERE request_id = '" + id + "' AND request_created_at = '2027-01-07T07:00:00Z'", String.class));
        assertEquals(false, plan.contains("request_2027_02"), plan);
        assertEquals(true, count("SELECT count(*) FROM pg_inherits WHERE inhparent = 'approval.request'::regclass") >= 12);
    }
}
