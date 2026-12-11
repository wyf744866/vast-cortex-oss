package cn.com.vastbase.vastcortex.controller;

import cn.com.vastbase.vastcortex.llm.service.SystemModelService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/v1/models")
public class ModelCatalogController {

    private final SystemModelService systemModelService;

    public ModelCatalogController(SystemModelService systemModelService) {
        this.systemModelService = systemModelService;
    }

    @GetMapping
    public Map<String, Object> list() {
        List<Map<String, String>> data = new ArrayList<>();
        for (String alias : systemModelService.aliases()) {
            Map<String, String> row = new LinkedHashMap<>();
            row.put("id", alias);
            row.put("object", "model");
            data.add(row);
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("object", "list");
        body.put("data", data);
        return body;
    }
}
