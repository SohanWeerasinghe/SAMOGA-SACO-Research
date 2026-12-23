package com.saco.controller;

import com.saco.model.SensitivityModels.*;
import com.saco.service.SensitivityService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * How much each algorithm's result moves when its settings change.
 *
 *   POST   /api/v1/sensitivity        - start one, returns its id
 *   GET    /api/v1/sensitivity/{id}   - progress, and the result when complete
 *   DELETE /api/v1/sensitivity/{id}   - stop it
 */
@RestController
@RequestMapping("/api/v1/sensitivity")
@CrossOrigin(origins = {"http://localhost:3000", "http://localhost:5173"})
public class SensitivityController {

    @Autowired
    private SensitivityService sensitivityService;

    @PostMapping
    public ResponseEntity<?> start(@RequestBody SensitivityRequest req) {
        if (req.workload == null || req.workload.tasks == null || req.workload.tasks.isEmpty()
                || req.workload.vms == null || req.workload.vms.isEmpty())
            throw new IllegalArgumentException("A workload with tasks and VMs is required");
        String error = OptimizeController.validateResearchRequest(req.workload);
        if (error != null) throw new IllegalArgumentException(error);
        return ResponseEntity.accepted().body(Map.of("id", sensitivityService.submit(req)));
    }

    @GetMapping("/{id}")
    public ResponseEntity<SensitivityStatus> status(@PathVariable("id") String id) {
        SensitivityStatus status = sensitivityService.status(id);
        return status == null ? ResponseEntity.notFound().build() : ResponseEntity.ok(status);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> stop(@PathVariable("id") String id) {
        return sensitivityService.stop(id)
                ? ResponseEntity.noContent().build() : ResponseEntity.notFound().build();
    }
}
