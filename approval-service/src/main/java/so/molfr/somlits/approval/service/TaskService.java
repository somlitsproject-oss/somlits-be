package so.molfr.somlits.approval.service;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import so.molfr.somlits.approval.exception.ApprovalException;
import so.molfr.somlits.approval.model.TaskItem;
import so.molfr.somlits.approval.model.TaskPage;
import so.molfr.somlits.approval.model.TaskRow;
import so.molfr.somlits.approval.repository.AssignmentRepository;
import so.molfr.somlits.approval.util.Cursor;
import so.molfr.somlits.approval.util.Ids;
import so.molfr.somlits.security.Access;
import so.molfr.somlits.security.Caller;
import so.molfr.somlits.security.Grant;

/** One list of what is waiting for the signed-in user, paged by due date and id. */
@Service
public class TaskService {
    private static final int LARGEST_PAGE = 100;
    /** One request can reach a caller as primary, secondary and administration. */
    private static final int TIERS = 3;

    private final AssignmentRepository assignments;
    private final Clock clock;

    public TaskService(AssignmentRepository assignments, Clock clock) {
        this.assignments = assignments;
        this.clock = clock;
    }

    public TaskPage tasks(String typeCode, String cursor, int limit) {
        if (limit < 1 || limit > LARGEST_PAGE) {
            throw new ApprovalException("BAD_VALUE", 422, "limit is 1 to " + LARGEST_PAGE);
        }
        Instant afterDue = null;
        UUID afterId = null;
        Cursor after = Cursor.read(cursor);
        if (after != null) {
            afterDue = after.getTime();
            afterId = after.getId();
        }
        Access access = Caller.access();
        Instant now = clock.instant();
        Map<UUID, TaskItem> found = new HashMap<>();
        for (Grant grant : access.grants()) {
            List<TaskRow> rows = assignments.findTasks(grant, access.accountId(), typeCode, afterDue, afterId,
                    TIERS * (limit + 1));
            for (TaskRow row : rows) {
                add(found, row, access.accountId(), now);
            }
        }
        List<TaskItem> items = new ArrayList<>(found.values());
        Collections.sort(items, (first, second) -> {
            int byDue = first.getDueAt().compareTo(second.getDueAt());
            if (byDue != 0) {
                return byDue;
            }
            return first.getRequestId().compareTo(second.getRequestId());
        });
        String next = null;
        if (items.size() > limit) {
            items = new ArrayList<>(items.subList(0, limit));
            TaskItem last = items.get(limit - 1);
            next = Cursor.write(last.getDueAt(), last.getRequestId());
        }
        return new TaskPage(items, next);
    }

    private void add(Map<UUID, TaskItem> found, TaskRow row, UUID me, Instant now) {
        boolean canDecide = !row.getActiveFrom().isAfter(now) && !me.equals(row.getRequesterId())
                && !Ids.split(row.getExcluded()).contains(me);
        TaskItem item = found.get(row.getRequestId());
        if (item == null || canDecide && !item.isCanDecide()) {
            found.put(row.getRequestId(), new TaskItem(row.getRequestId(), row.getTypeCode(), row.getTier(),
                    row.getSubjectType(), row.getSubjectId(), row.getDueAt(), row.getRound(), canDecide));
        }
    }
}
