package so.molfr.somlits.sync.model;

import java.util.List;

public class StatusPage {
    private List<DeviceStatus> items;
    private String next;

    public StatusPage() {
    }

    public StatusPage(List<DeviceStatus> items, String next) {
        this.items = items;
        this.next = next;
    }

    public List<DeviceStatus> getItems() {
        return items;
    }

    public void setItems(List<DeviceStatus> items) {
        this.items = items;
    }

    public String getNext() {
        return next;
    }

    public void setNext(String next) {
        this.next = next;
    }
}
