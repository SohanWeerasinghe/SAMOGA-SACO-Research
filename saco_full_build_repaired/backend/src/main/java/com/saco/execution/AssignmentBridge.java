package com.saco.execution;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.*;

public class AssignmentBridge {
    public static class Output {
        public String bridgeVersion="samoga-fixed-assignment-v1";
        public String durationAssumption;
        public String sourceJobId;
        public JsonNode sourceRecord;
        public JsonNode cpuAndArrivalAssumptions;
        public CapacityEvaluator.Request executionRequest;
        public CapacityEvaluator.Result executionResult;
        public Double optimizerMakespanSeconds;
    }
    private static void require(boolean condition,String message){if(!condition)throw new IllegalArgumentException(message);}
    private static String id(JsonNode item){require(item!=null && item.path("id").isTextual() && !item.path("id").asText().isBlank(),"Every source task and VM needs an explicit ID");return item.path("id").asText();}
    private static double number(JsonNode item,String name){JsonNode v=item.get(name);require(v!=null && v.isNumber() && Double.isFinite(v.asDouble()),"Missing or invalid number: "+name);return v.asDouble();}
    private static double mapped(JsonNode map,String key){require(map!=null && map.isObject(),"Explicit CPU maps are required");return number(map,key);}
    public static Output convert(JsonNode body){
        require(body!=null && body.isObject(),"Request object required");
        JsonNode record=body.path("optimizationRecord"),request=record.path("request"),result=record.path("result");
        require(record.path("formatVersion").asInt(-1)==1,"Unsupported optimization export version");
        require(result.path("status").asText().equals("COMPLETE"),"Import a completed optimization record");
        JsonNode tasks=request.path("tasks"),vms=request.path("vms"),schedule=result.path("schedule");
        require(tasks.isArray() && vms.isArray() && schedule.isArray(),"Source tasks, VMs and schedule must be arrays");
        require(tasks.size()>0 && tasks.size()<=1000 && vms.size()>0 && vms.size()<=100,"Import limit: 1000 tasks, 100 VMs");
        require(schedule.size()==tasks.size(),"Schedule must bind every task exactly once");
        String mode=body.path("durationMode").asText();
        require(mode.equals("serialMiMipsEstimate") || mode.equals("explicitSeconds"),"Choose serialMiMipsEstimate or explicitSeconds durationMode");
        Map<String,Integer> assignments=new HashMap<>();
        for(JsonNode binding:schedule){
            require(binding.path("taskId").isTextual() && binding.path("vmIndex").isIntegralNumber() && binding.path("vmIndex").canConvertToInt(),"Invalid task binding");
            String task=binding.path("taskId").asText();int v=binding.path("vmIndex").asInt();
            require(v>=0 && v<vms.size(),"Assignment index outside VM list");
            require(binding.path("vmId").asText().equals(id(vms.get(v))),"Binding VM ID/index mismatch");
            require(assignments.put(task,v)==null,"Duplicate schedule task binding");
        }
        var q=new CapacityEvaluator.Request();q.tasks=new ArrayList<>();q.vms=new ArrayList<>();
        Set<String> ids=new HashSet<>();
        for(JsonNode source:vms){String key=id(source);require(ids.add(key),"Duplicate VM ID");var vm=new CapacityEvaluator.Vm();vm.id=key;vm.cpuCores=mapped(body.get("vmCpuCores"),key);vm.ramMb=number(source,"ramMb");vm.storageMb=number(source,"storageMb");vm.bandwidthMbps=number(source,"bandwidthMbps");q.vms.add(vm);}
        ids.clear();
        for(JsonNode source:tasks){
            String key=id(source);require(ids.add(key),"Duplicate task ID");Integer v=assignments.remove(key);require(v!=null,"Missing task binding: "+key);
            var task=new CapacityEvaluator.Task();task.id=key;task.assignedVmIndex=v;task.cpuCores=mapped(body.get("taskCpuCores"),key);task.ramMb=number(source,"ramMb");task.storageMb=number(source,"storageMb");task.bandwidthMbps=number(source,"bandwidthMbps");
            task.arrivalSeconds=mapped(body.get("arrivalSeconds"),key);
            if(mode.equals("explicitSeconds"))task.durationSeconds=mapped(body.get("durationSeconds"),key);
            else{double mi=number(source,"lengthMI"),mips=number(vms.get(v),"mips");require(mi>0 && mips>0,"MI and VM MIPS must be positive");task.durationSeconds=mi/mips;}
            q.tasks.add(task);
        }
        require(assignments.isEmpty(),"Schedule contains unknown tasks");
        Output out=new Output();out.sourceRecord=record.deepCopy();out.cpuAndArrivalAssumptions=body.deepCopy();out.sourceJobId=result.path("jobId").asText();out.executionRequest=q;out.executionResult=CapacityEvaluator.evaluate(q);
        out.durationAssumption=mode.equals("explicitSeconds")?"User-supplied fixed durations; reservations do not alter duration":"Task MI / assigned VM MIPS; full-VM-speed serial-model estimate retained as fixed duration even when tasks overlap. Not a CPU-sharing prediction.";
        JsonNode makespan=result.path("metrics").get("makespan");if(makespan!=null && makespan.isNumber() && Double.isFinite(makespan.asDouble()))out.optimizerMakespanSeconds=makespan.asDouble();
        return out;
    }
}
