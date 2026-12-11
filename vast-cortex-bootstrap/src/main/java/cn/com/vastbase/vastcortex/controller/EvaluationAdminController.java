package cn.com.vastbase.vastcortex.controller;

import cn.com.vastbase.vastcortex.api.dto.EvaluationResponse;
import cn.com.vastbase.vastcortex.api.dto.EvaluationWriteRequest;
import cn.com.vastbase.vastcortex.evaluation.model.EvaluationConnection;
import cn.com.vastbase.vastcortex.evaluation.service.EvaluationService;
import cn.com.vastbase.vastcortex.auth.model.UserRole;
import cn.com.vastbase.vastcortex.interceptor.RequireRoles;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.List;

@RequireRoles({UserRole.ADMIN, UserRole.SUPERADMIN})
@RestController
@RequestMapping("/api/v1/admin/evaluation")
public class EvaluationAdminController {

    private static final String MASKED_SECRET = "****";

    private final EvaluationService evaluationService;

    public EvaluationAdminController(EvaluationService evaluationService) {
        this.evaluationService = evaluationService;
    }

    @GetMapping
    public List<EvaluationResponse> list() {
        List<EvaluationConnection> rows = evaluationService.list();
        List<EvaluationResponse> out = new ArrayList<>(rows.size());
        for (EvaluationConnection row : rows) {
            out.add(toResponse(row, true));
        }
        return out;
    }

    @GetMapping("/{id}")
    public EvaluationResponse get(@PathVariable String id) {
        return toResponse(evaluationService.get(id), false);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public EvaluationResponse create(@Valid @RequestBody EvaluationWriteRequest request) {
        return toResponse(evaluationService.create(toConnection(null, request)), false);
    }

    @PutMapping("/{id}")
    public EvaluationResponse update(@PathVariable String id,
                                     @Valid @RequestBody EvaluationWriteRequest request) {
        return toResponse(evaluationService.update(toConnection(id, request)), false);
    }

    @PostMapping("/{id}/probe")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void refreshProbe(@PathVariable String id) {
        evaluationService.refreshProbe(id);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable String id) {
        evaluationService.delete(id);
    }

    private static EvaluationConnection toConnection(String id, EvaluationWriteRequest request) {
        EvaluationConnection row = new EvaluationConnection();
        row.setId(id);
        row.setName(request.getName().trim());
        row.setType(request.getType());
        row.setBaseUrl(request.getBaseUrl().trim());
        row.setPublicKey(request.getPublicKey());
        row.setSecretKey(request.getSecretKey());
        Boolean enabled = request.getEnabled();
        row.setEnabled(enabled == null || enabled);
        row.setProjects(request.projectsOrEmpty());
        return row;
    }

    private static EvaluationResponse toResponse(EvaluationConnection row, boolean maskSecret) {
        String secretKey = row.getSecretKey();
        if (maskSecret && secretKey != null && !secretKey.isBlank()) {
            secretKey = MASKED_SECRET;
        }
        return EvaluationResponse.from(row, secretKey);
    }
}
