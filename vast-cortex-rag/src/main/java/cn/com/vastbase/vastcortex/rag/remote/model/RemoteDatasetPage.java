package cn.com.vastbase.vastcortex.rag.remote.model;


import java.util.ArrayList;
import java.util.List;

public class RemoteDatasetPage {

    private List<RemoteDataset> items = new ArrayList<>();
    private int total;

    public List<RemoteDataset> getItems() {
        return items;
    }

    public void setItems(List<RemoteDataset> items) {
        if (items == null) {
            this.items = new ArrayList<>();
            return;
        }
        this.items = items;
    }

    public int getTotal() {
        return total;
    }

    public void setTotal(int total) {
        this.total = total;
    }
}
