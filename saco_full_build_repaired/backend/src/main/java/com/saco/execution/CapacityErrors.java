package com.saco.execution;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.ResponseEntity;
import java.util.Map;
@RestControllerAdvice(assignableTypes={com.saco.controller.OptimizeController.class,com.saco.controller.ComparisonController.class,com.saco.controller.SensitivityController.class, com.saco.controller.LessonController.class})
public class CapacityErrors {
    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<?> invalid(IllegalArgumentException error) {
        return ResponseEntity.badRequest().body(Map.of("error",error.getMessage()));
    }
}
