package so.molfr.somlits.audit.svc.model;

/** The last row of the chain. */
public class ChainTail {
    private final long chainNo;
    private final byte[] hash;

    public ChainTail(long chainNo, byte[] hash) {
        this.chainNo = chainNo;
        this.hash = hash;
    }

    public long getChainNo() {
        return chainNo;
    }

    public byte[] getHash() {
        return hash;
    }
}
