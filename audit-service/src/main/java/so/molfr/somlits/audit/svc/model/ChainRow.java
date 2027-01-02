package so.molfr.somlits.audit.svc.model;

import java.util.List;

/** A sealed row with the fields of its entry. */
public class ChainRow {
    private final long chainNo;
    private final byte[] previous;
    private final byte[] hash;
    private final List<String> fields;

    public ChainRow(long chainNo, byte[] previous, byte[] hash, List<String> fields) {
        this.chainNo = chainNo;
        this.previous = previous;
        this.hash = hash;
        this.fields = fields;
    }

    public long getChainNo() {
        return chainNo;
    }

    public byte[] getPrevious() {
        return previous;
    }

    public byte[] getHash() {
        return hash;
    }

    public List<String> getFields() {
        return fields;
    }
}
