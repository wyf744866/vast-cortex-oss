package cn.com.vastbase.vastcortex.api.dto;

import cn.com.vastbase.vastcortex.rag.remote.model.RemoteDataset;
import cn.com.vastbase.vastcortex.rag.remote.model.RemoteDatasetPage;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.ArrayList;
import java.util.List;

@Schema(description = "远程知识数据集分页")
public class RemoteDatasetPageResponse {

    @Schema(description = "本页数据集")
    private List<RemoteDataset> items = new ArrayList<>();

    @Schema(description = "总数")
    private int total;

    public static RemoteDatasetPageResponse of(RemoteDatasetPage page) {
        RemoteDatasetPageResponse response = new RemoteDatasetPageResponse();
        if (page == null) {
            return response;
        }
        response.items = page.getItems() == null ? List.of() : page.getItems();
        response.total = page.getTotal();
        return response;
    }

    public List<RemoteDataset> getItems() {
        return items;
    }

    public int getTotal() {
        return total;
    }
}
