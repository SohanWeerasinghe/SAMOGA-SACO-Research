package com.samoga.parser;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class AlibabaTraceSmokeTest {

    @Test
    void loadsRealAlibabaDataset() throws Exception {
        Path file = Path.of(
                System.getProperty("user.home"),
                "Documents/SAMOGA-SACO-Research/datasets",
                "alibaba-2018/batch_task.csv"
        );

        assertTrue(java.nio.file.Files.isRegularFile(file),
                "Alibaba dataset not found: " + file);

        AlibabaTraceParser parser = new AlibabaTraceParser();

        long start = System.nanoTime();

        List<AlibabaTraceParser.TaskSpec> tasks =
                parser.parse(file, 100, 2026L);

        double seconds = (System.nanoTime() - start) / 1e9;

        assertEquals(100, tasks.size());

        for (AlibabaTraceParser.TaskSpec task : tasks) {
            assertTrue(task.mips > 0);
            assertTrue(task.ramMb > 0);
            assertTrue(task.storageMb > 0);
            assertTrue(task.bwMbps > 0);
            assertTrue(task.lengthMI > 0);
        }

        System.out.println("===== REAL ALIBABA TRACE =====");
        System.out.println("Tasks selected: " + tasks.size());
        System.out.printf("Parsing time: %.2f seconds%n", seconds);

        for (int i = 0; i < Math.min(5, tasks.size()); i++) {
            AlibabaTraceParser.TaskSpec t = tasks.get(i);
            System.out.printf(
                    "Task %d: row=%d, CPU=%.2f cores, RAM=%.2f MB, duration=%ds, MI=%d%n",
                    i + 1, t.sourceRow, t.cpuCores,
                    t.ramMb, t.durationSeconds, t.lengthMI
            );
        }
    }
}
