package so.molfr.somlits.approval.model;

import java.time.Instant;
import java.util.UUID;

public class DecisionRecord {
    private int round;
    private String choice;
    private String result;
    private UUID decidedBy;
    private String tier;
    private Instant decidedAt;
    private String reason;
    private String note;
    private String overrideReason;

    public DecisionRecord() {
    }

    public DecisionRecord(int round, String choice, String result, UUID decidedBy, String tier, Instant decidedAt, String reason, String note, String overrideReason) {
        this.round = round;
        this.choice = choice;
        this.result = result;
        this.decidedBy = decidedBy;
        this.tier = tier;
        this.decidedAt = decidedAt;
        this.reason = reason;
        this.note = note;
        this.overrideReason = overrideReason;
    }

    public int getRound() {
        return round;
    }

    public void setRound(int round) {
        this.round = round;
    }

    public String getChoice() {
        return choice;
    }

    public void setChoice(String choice) {
        this.choice = choice;
    }

    public String getResult() {
        return result;
    }

    public void setResult(String result) {
        this.result = result;
    }

    public UUID getDecidedBy() {
        return decidedBy;
    }

    public void setDecidedBy(UUID decidedBy) {
        this.decidedBy = decidedBy;
    }

    public String getTier() {
        return tier;
    }

    public void setTier(String tier) {
        this.tier = tier;
    }

    public Instant getDecidedAt() {
        return decidedAt;
    }

    public void setDecidedAt(Instant decidedAt) {
        this.decidedAt = decidedAt;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }

    public String getNote() {
        return note;
    }

    public void setNote(String note) {
        this.note = note;
    }

    public String getOverrideReason() {
        return overrideReason;
    }

    public void setOverrideReason(String overrideReason) {
        this.overrideReason = overrideReason;
    }
}
