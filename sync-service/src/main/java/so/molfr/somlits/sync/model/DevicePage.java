package so.molfr.somlits.sync.model;

import java.util.List;

public class DevicePage {
    private List<Device> items;
    private String next;

    public DevicePage() {
    }

    public DevicePage(List<Device> items, String next) {
        this.items = items;
        this.next = next;
    }

    public List<Device> getItems() {
        return items;
    }

    public void setItems(List<Device> items) {
        this.items = items;
    }

    public String getNext() {
        return next;
    }

    public void setNext(String next) {
        this.next = next;
    }
}
