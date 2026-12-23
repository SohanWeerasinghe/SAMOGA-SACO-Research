package com.saco.controller;

import com.saco.model.ComparisonModels.*;
import com.saco.service.ComparisonService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * Fair comparison of the GA modes.
 *
 *   POST   /api/v1/comparisons        - start one, returns its id
 *   GET    /api/v1/comparisons/{id}   - progress, and the result when complete
 *   DELETE /api/v1/comparisons/{id}   - stop it
 */
@RestController
@RequestMapping("/api/v1/comparisons")
@CrossOrigin(origins = {"http://localhost:3000", "http://localhost:5173"})
public class ComparisonController {

    @Autowired
    private ComparisonService comparisonService;

    @PostMapping
    public ResponseEntity<?> start(@RequestBody ComparisonRequest req) {
        if (req.workload == null || req.workload.tasks == null || req.workload.tasks.isEmpty()
                || req.workload.vms == null || req.workload.vms.isEmpty())
            throw new IllegalArgumentException("A workload with tasks and VMs is required");
        String error = OptimizeController.validateResearchRequest(req.workload);
        if (error != null) throw new IllegalArgumentException(error);
        return ResponseEntity.accepted().body(Map.of("id", comparisonService.submit(req)));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ComparisonStatus> status(@PathVariable("id") String id) {
        ComparisonStatus status = comparisonService.status(id);
        return status == null ? ResponseEntity.notFound().build() : ResponseEntity.ok(status);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> stop(@PathVariable("id") String id) {
        return comparisonService.stop(id)
                ? ResponseEntity.noContent().build() : ResponseEntity.notFound().build();
    }
}
