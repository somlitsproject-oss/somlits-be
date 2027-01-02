package so.molfr.somlits.approval.model;

import java.util.List;

public class TaskPage {
    private List<TaskItem> items;
    private String next;

    public TaskPage() {
    }

    public TaskPage(List<TaskItem> items, String next) {
        this.items = items;
        this.next = next;
    }

    public List<TaskItem> getItems() {
        return items;
    }

    public void setItems(List<TaskItem> items) {
        this.items = items;
    }

    public String getNext() {
        return next;
    }

    public void setNext(String next) {
        this.next = next;
    }
}
