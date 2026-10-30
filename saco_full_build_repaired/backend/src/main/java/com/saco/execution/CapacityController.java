package com.saco.execution;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/execution")
public class CapacityController {
    @PostMapping("/validate")
    public ResponseEntity<?> validate(@RequestBody CapacityEvaluator.Request request) {
        try { return ResponseEntity.ok(CapacityEvaluator.evaluate(request)); }
        catch(IllegalArgumentException error) { return ResponseEntity.badRequest().body(Map.of("error",error.getMessage())); }
    }
}
