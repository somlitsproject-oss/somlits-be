package so.molfr.somlits.auth.model;

import java.util.UUID;

/** What the approval service says happened to a request. */
public class ApprovalStatus {
    private final String typeCode;
    private final String subjectId;
    private final String status;
    private final int round;
    private final String reason;
    private final UUID decidedBy;

    public ApprovalStatus(String typeCode, String subjectId, String status, int round, String reason,
                          UUID decidedBy) {
        this.typeCode = typeCode;
        this.subjectId = subjectId;
        this.status = status;
        this.round = round;
        this.reason = reason;
        this.decidedBy = decidedBy;
    }

    public String getTypeCode() {
        return typeCode;
    }

    public String getSubjectId() {
        return subjectId;
    }

    public String getStatus() {
        return status;
    }

    public int getRound() {
        return round;
    }

    public String getReason() {
        return reason;
    }

    public UUID getDecidedBy() {
        return decidedBy;
    }
}
