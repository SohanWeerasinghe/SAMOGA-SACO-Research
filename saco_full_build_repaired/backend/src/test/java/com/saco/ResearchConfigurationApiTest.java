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

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class ResearchConfigurationApiTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;

    private OptimizeRequest validRequest() {
        OptimizeRequest req = new OptimizeRequest();

        TaskPayload t1 = new TaskPayload();
        t1.id = "research-task-1";
        t1.cpuRequest = 0.3;
        t1.ramMb = 2048;
        t1.lengthMI = 5000;

        TaskPayload t2 = new TaskPayload();
        t2.id = "research-task-2";
        t2.cpuRequest = 0.5;
        t2.ramMb = 4096;
        t2.lengthMI = 8000;

        VmPayload vm1 = new VmPayload();
        vm1.id = "research-vm-1";
        vm1.mips = 2000;
        vm1.ramMb = 32768;

        VmPayload vm2 = new VmPayload();
        vm2.id = "research-vm-2";
        vm2.mips = 4000;
        vm2.ramMb = 65536;

        req.tasks = List.of(t1, t2);
        req.vms = List.of(vm1, vm2);

        req.populationSize = 20;
        req.maxGenerations = 10;
        req.maxEvaluations = 200;
        req.seed = 77L;
        req.mode = "sync";
        req.measureRsi = false;

        return req;
    }

    private void expectBadRequest(OptimizeRequest req) throws Exception {
        mvc.perform(post("/api/v1/optimize")
                .contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsString(req)))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.error").isString());
    }

    @Test
    void shadeExecutes() throws Exception {
        OptimizeRequest req = validRequest();
        req.algorithmMode = "SHADE";

        expectCompleted(req);
    }

    @Test
    void fixedExecutes() throws Exception {
        OptimizeRequest req = validRequest();
        req.algorithmMode = "FIXED";
        req.fixedCr = 0.5;
        req.fixedMr = 0.05;

        expectCompleted(req);
    }

    @Test
    void fitnessAdaptiveExecutes() throws Exception {
        OptimizeRequest req = validRequest();
        req.algorithmMode = "FITNESS_ADAPTIVE";

        expectCompleted(req);
    }

    private void expectCompleted(OptimizeRequest req) throws Exception {
        mvc.perform(post("/api/v1/optimize")
                .contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsString(req)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("COMPLETE"))
            .andExpect(jsonPath("$.schedule.length()").value(2))
            .andExpect(jsonPath("$.metrics.compositeFitness").isNumber());
    }

    @Test
    void invalidAlgorithmRejected() throws Exception {
        OptimizeRequest req = validRequest();
        req.algorithmMode = "UNKNOWN";
        expectBadRequest(req);
    }

    @Test
    void negativeBudgetRejected() throws Exception {
        OptimizeRequest req = validRequest();
        req.maxEvaluations = -1;
        expectBadRequest(req);
    }

    @Test
    void insufficientBudgetRejected() throws Exception {
        OptimizeRequest req = validRequest();
        req.maxEvaluations = 10;
        expectBadRequest(req);
    }

    @Test
    void invalidWeightsRejected() throws Exception {
        OptimizeRequest req = validRequest();
        req.weights.cpu = 0.9;
        expectBadRequest(req);
    }

    @Test
    void negativeWeightRejected() throws Exception {
        OptimizeRequest req = validRequest();
        req.weights.ram = -0.1;
        expectBadRequest(req);
    }

    @Test
    void invalidCrossoverRejected() throws Exception {
        OptimizeRequest req = validRequest();
        req.fixedCr = 1.5;
        expectBadRequest(req);
    }

    @Test
    void invalidMutationRejected() throws Exception {
        OptimizeRequest req = validRequest();
        req.fixedMr = -0.1;
        expectBadRequest(req);
    }

    private static ObjectiveWeights proposalWeights() {
        ObjectiveWeights w = new ObjectiveWeights();
        w.cpu = 0.5;
        w.cpuBalance = w.ram = w.storage = w.bandwidth = 0.125;
        w.fairness = 0;
        return w;
    }

    @Test
    void proposalFormulaCountsCpuBalance() throws Exception {
        OptimizeRequest req = validRequest();
        req.weights = proposalWeights();
        req.balanceByVmSize = true;
        // One task on every VM would need 1 of 2 and 2 of 4 cores: perfectly even.
        for (int i = 0; i < 2; i++) {
            req.tasks.get(i).cpuCores = i + 1.0;
            req.vms.get(i).cpuCores = 2 * (i + 1.0);
            req.tasks.get(i).lengthMI = 8000 * (i + 1);
        }
        mvc.perform(post("/api/v1/optimize")
                .contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsString(req)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.schedule[0].vmIndex").value(0))
            .andExpect(jsonPath("$.schedule[1].vmIndex").value(1))
            .andExpect(jsonPath("$.metrics.cpuCv").value(0.0));
    }

    @Test
    void cpuBalanceNeedsCores() throws Exception {
        OptimizeRequest req = validRequest();
        req.weights = proposalWeights();
        expectBadRequest(req);
    }

    @Test
    void cpuBalanceIsLeftOutWithoutCores() throws Exception {
        mvc.perform(post("/api/v1/optimize")
                .contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsString(validRequest())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.metrics.cpuCv").isEmpty());
    }
}
