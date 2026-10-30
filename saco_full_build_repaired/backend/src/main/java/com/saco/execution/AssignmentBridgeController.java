package com.saco.execution;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.util.Map;
@RestController
@RequestMapping("/api/v1/execution")
public class AssignmentBridgeController {
 @PostMapping("/import-samoga")
 public ResponseEntity<?> importSchedule(@RequestBody JsonNode body){
  try{return ResponseEntity.ok(AssignmentBridge.convert(body));}
  catch(IllegalArgumentException error){return ResponseEntity.badRequest().body(Map.of("error",error.getMessage()));}
 }
}
