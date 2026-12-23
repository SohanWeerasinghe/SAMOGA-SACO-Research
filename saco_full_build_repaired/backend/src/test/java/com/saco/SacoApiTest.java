package com.saco;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.saco.model.Models.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.hamcrest.Matchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class SacoApiTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;

    @Test
    void environmentNamesTheAlgorithmVersion() throws Exception {
        mvc.perform(get("/api/v1/environment"))
           .andExpect(status().isOk())
           .andExpect(jsonPath("$.algorithms").value(org.hamcrest.Matchers.matchesPattern("[0-9a-f]{12}")))
           .andExpect(jsonPath("$.computer").isNotEmpty())
           .andExpect(jsonPath("$.java").isNotEmpty());
    }

    @Test
    void lessonWithATaskThatFitsNowhereIsExplained() throws Exception {
        mvc.perform(post("/api/v1/lessons").contentType(MediaType.APPLICATION_JSON).content("""
                {"generation": 1, "workload": {"seed": 1, "populationSize": 10, "capacityAware": true,
                 "tasks": [{"id": "big", "cpuCores": 99, "ramMb": 1, "storageMb": 1, "bandwidthMbps": 1, "lengthMI": 1000}],
                 "vms": [{"id": "vm", "mips": 1000, "cpuCores": 2, "ramMb": 1024, "storageMb": 1024, "bandwidthMbps": 10}]}}
                """))
           .andExpect(status().isBadRequest())
           .andExpect(content().string(containsString("no VM meets")));
    }

    @Test
    void healthEndpointReturnsUp() throws Exception {
        mvc.perform(get("/api/v1/health"))
           .andExpect(status().isOk())
           .andExpect(jsonPath("$.status").value("UP"));
    }

    @Test
    void optimizeSyncReturnSchedule() throws Exception {
        OptimizeRequest req = new OptimizeRequest();

        TaskPayload t1 = new TaskPayload();
        t1.id = "task-1"; t1.cpuRequest = 0.3; t1.ramMb = 2048; t1.lengthMI = 5000;
        TaskPayload t2 = new TaskPayload();
        t2.id = "task-2"; t2.cpuRequest = 0.7; t2.ramMb = 8192; t2.lengthMI = 10000;
        req.tasks = List.of(t1, t2);

        VmPayload vm1 = new VmPayload();
        vm1.id = "vm-1"; vm1.mips = 2000; vm1.ramMb = 32768;
        VmPayload vm2 = new VmPayload();
        vm2.id = "vm-2"; vm2.mips = 4000; vm2.ramMb = 65536;
        req.vms = List.of(vm1, vm2);

        req.maxGenerations = 10;
        req.mode = "sync";

        mvc.perform(post("/api/v1/optimize")
               .contentType(MediaType.APPLICATION_JSON)
               .content(mapper.writeValueAsString(req)))
           .andExpect(status().isOk())
           .andExpect(jsonPath("$.status").value("COMPLETE"))
           .andExpect(jsonPath("$.schedule", hasSize(2)))
           .andExpect(jsonPath("$.schedule[0].taskId").value("task-1"))
           .andExpect(jsonPath("$.metrics.compositeFitness").isNumber());
    }

    @Test
    void optimizeAsyncReturnsJobId() throws Exception {
        OptimizeRequest req = new OptimizeRequest();

        TaskPayload t = new TaskPayload();
        t.id = "task-async"; t.cpuRequest = 0.5; t.ramMb = 4096; t.lengthMI = 7000;
        req.tasks = List.of(t);

        VmPayload v = new VmPayload();
        v.id = "vm-async"; v.mips = 2000; v.ramMb = 32768;
        req.vms = List.of(v);

        req.maxGenerations = 5;
        req.mode = "async";

        mvc.perform(post("/api/v1/optimize")
               .contentType(MediaType.APPLICATION_JSON)
               .content(mapper.writeValueAsString(req)))
           .andExpect(status().isAccepted())
           .andExpect(jsonPath("$.jobId").exists())
           .andExpect(jsonPath("$.status").value("QUEUED"));
    }

    @Test
    void jobStatusNotFoundForUnknownId() throws Exception {
        mvc.perform(get("/api/v1/jobs/does-not-exist"))
           .andExpect(status().isNotFound());
    }

    @Test
    void jobResultNotFoundForUnknownId() throws Exception {
        mvc.perform(get("/api/v1/jobs/does-not-exist/result"))
           .andExpect(status().isNotFound());
    }

    @Test
    void failedJobReportsFailureInsteadOfStillRunning() throws Exception {
        OptimizeRequest req = new OptimizeRequest();
        TaskPayload t = new TaskPayload();
        t.id = "t"; t.cpuRequest = 0.2; t.ramMb = 512; t.lengthMI = 1000;
        VmPayload v = new VmPayload();
        v.id = "v"; v.mips = 2000; v.ramMb = 8192;
        req.tasks = List.of(t);
        req.vms = List.of(v);
        req.populationSize = 1;   // the engine needs at least 2, so the job fails
        req.mode = "async";

        String body = mvc.perform(post("/api/v1/optimize")
               .contentType(MediaType.APPLICATION_JSON)
               .content(mapper.writeValueAsString(req)))
           .andExpect(status().isAccepted())
           .andReturn().getResponse().getContentAsString();
        String id = mapper.readTree(body).get("jobId").asText();

        int code = 202;
        for (int i = 0; i < 100 && code == 202; i++) {
            Thread.sleep(50);
            code = mvc.perform(get("/api/v1/jobs/" + id + "/result"))
                      .andReturn().getResponse().getStatus();
        }
        mvc.perform(get("/api/v1/jobs/" + id + "/result"))
           .andExpect(status().isInternalServerError())
           .andExpect(jsonPath("$.status").value("FAILED"));
    }

    @Test
    void clusterStateReturnsSnapshot() throws Exception {
        mvc.perform(get("/api/v1/cluster/state"))
           .andExpect(status().isOk())
           .andExpect(jsonPath("$.totalNodes").isNumber());
    }

    @Test
    void batchTasksQueuesCorrectly() throws Exception {
        TaskPayload t = new TaskPayload();
        t.id = "batch-task"; t.cpuRequest = 0.2; t.ramMb = 1024;

        mvc.perform(post("/api/v1/tasks/batch")
               .contentType(MediaType.APPLICATION_JSON)
               .content(mapper.writeValueAsString(List.of(t))))
           .andExpect(status().isOk())
           .andExpect(jsonPath("$.queued").value(1));
    }

    @Test
    void emptyTaskListReturnsBadRequest() throws Exception {
        OptimizeRequest req = new OptimizeRequest();
        req.tasks = List.of();
        req.vms   = List.of();

        mvc.perform(post("/api/v1/optimize")
               .contentType(MediaType.APPLICATION_JSON)
               .content(mapper.writeValueAsString(req)))
           .andExpect(status().isBadRequest());
    }
}
