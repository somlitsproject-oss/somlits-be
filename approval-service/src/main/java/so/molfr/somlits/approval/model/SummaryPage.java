package so.molfr.somlits.approval.model;

import java.util.List;

public class SummaryPage {
    private List<SummaryItem> items;
    private String next;

    public SummaryPage() {
    }

    public SummaryPage(List<SummaryItem> items, String next) {
        this.items = items;
        this.next = next;
    }

    public List<SummaryItem> getItems() {
        return items;
    }

    public void setItems(List<SummaryItem> items) {
        this.items = items;
    }

    public String getNext() {
        return next;
    }

    public void setNext(String next) {
        this.next = next;
    }
}
