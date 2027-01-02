package so.molfr.somlits.sync.model;

import java.util.List;

public class ResultPage {
    private List<SyncResult> items;
    private long next;

    public ResultPage() {
    }

    public ResultPage(List<SyncResult> items, long next) {
        this.items = items;
        this.next = next;
    }

    public List<SyncResult> getItems() {
        return items;
    }

    public void setItems(List<SyncResult> items) {
        this.items = items;
    }

    public long getNext() {
        return next;
    }

    public void setNext(long next) {
        this.next = next;
    }
}
