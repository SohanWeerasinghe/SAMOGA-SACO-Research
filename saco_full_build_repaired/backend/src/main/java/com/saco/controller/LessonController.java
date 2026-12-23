package com.saco.controller;

import com.saco.model.LessonModels.Lesson;
import com.saco.model.LessonModels.LessonRequest;
import com.saco.service.LessonService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

/** POST /api/v1/lessons - everything that happens in one generation, for the teaching mode. */
@RestController
@RequestMapping("/api/v1/lessons")
@CrossOrigin(origins = {"http://localhost:3000", "http://localhost:5173"})
public class LessonController {

    @Autowired
    private LessonService lessonService;

    @PostMapping
    public Lesson lesson(@RequestBody LessonRequest req) {
        if (req.workload == null || req.workload.tasks == null || req.workload.tasks.isEmpty()
                || req.workload.vms == null || req.workload.vms.isEmpty())
            throw new IllegalArgumentException("A workload with tasks and VMs is required");
        String error = OptimizeController.validateResearchRequest(req.workload);
        if (error != null) throw new IllegalArgumentException(error);
        return lessonService.explain(req);
    }
}
