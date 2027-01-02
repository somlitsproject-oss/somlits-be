package so.molfr.somlits.sync.model;

import java.util.List;

public class Receipts {
    private List<Receipt> receipts;

    public Receipts() {
    }

    public Receipts(List<Receipt> receipts) {
        this.receipts = receipts;
    }

    public List<Receipt> getReceipts() {
        return receipts;
    }

    public void setReceipts(List<Receipt> receipts) {
        this.receipts = receipts;
    }
}
