package com.samoga.parser;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class AlibabaTraceParserTest {

    @TempDir
    Path tempDir;

    private Path createCsv(String... rows) throws IOException {
        Path file = tempDir.resolve("batch_task.csv");
        Files.write(file, List.of(rows));
        return file;
    }

    @Test
    void convertsTraceResourcesUsingDocumentedAssumptions()
            throws IOException {

        Path file = createCsv(
                "R2_1,1,j_2,1,Terminated,100,110,50,0.2"
        );

        List<AlibabaTraceParser.TaskSpec> tasks =
                new AlibabaTraceParser().parse(file, 1, 42L);

        assertEquals(1, tasks.size());

        AlibabaTraceParser.TaskSpec task = tasks.get(0);

        assertEquals("R2_1", task.taskName);
        assertEquals("j_2", task.jobName);
        assertEquals(0.5, task.cpuCores, 1e-9);
        assertEquals(10L, task.durationSeconds);
        assertEquals(500.0, task.mips, 1e-9);
        assertEquals(262.144, task.ramMb, 1e-6);
        assertEquals(631.072, task.storageMb, 1e-6);
        assertEquals(60.0, task.bwMbps, 1e-9);
        assertEquals(5000L, task.lengthMI);
    }

    @Test
    void filtersInvalidRecords() throws IOException {

        Path file = createCsv(
                "a,2,j_1,1,Terminated,100,110,50,0.2",
                "b,1,j_1,1,Failed,100,110,50,0.2",
                "c,1,j_1,1,Terminated,100,100,50,0.2",
                "d,1,j_1,1,Terminated,100,110,-1,0.2",
                "e,1,j_1,1,Terminated,100,110,50,101",
                "f,1,j_1,1,Terminated,100,110,NaN,0.2",
                "valid,1,j_1,1,Terminated,100,110,100,1"
        );

        List<AlibabaTraceParser.TaskSpec> tasks =
                new AlibabaTraceParser().parse(file, 1, 42L);

        assertEquals(1, tasks.size());
        assertEquals("valid", tasks.get(0).taskName);
    }

    @Test
    void samplingIsReproducible() throws IOException {

        Path file = createCsv(
                "a,1,j_1,1,Terminated,100,110,50,0.2",
                "b,1,j_1,1,Terminated,100,120,60,0.3",
                "c,1,j_1,1,Terminated,100,130,70,0.4",
                "d,1,j_1,1,Terminated,100,140,80,0.5",
                "e,1,j_1,1,Terminated,100,150,90,0.6"
        );

        AlibabaTraceParser parser = new AlibabaTraceParser();

        List<AlibabaTraceParser.TaskSpec> first =
                parser.parse(file, 3, 123L);

        List<AlibabaTraceParser.TaskSpec> second =
                parser.parse(file, 3, 123L);

        assertEquals(3, first.size());

        for (int i = 0; i < first.size(); i++) {
            assertEquals(first.get(i).sourceRow, second.get(i).sourceRow);
            assertEquals(first.get(i).lengthMI, second.get(i).lengthMI);
        }
    }

    @Test
    void extractsResourceArrays() throws IOException {

        Path file = createCsv(
                "a,1,j_1,1,Terminated,100,110,50,0.2"
        );

        List<AlibabaTraceParser.TaskSpec> tasks =
                new AlibabaTraceParser().parse(file, 1, 42L);

        assertArrayEquals(
                new double[]{500.0},
                AlibabaTraceParser.extractMips(tasks),
                1e-9
        );

        assertArrayEquals(
                new double[]{262.144},
                AlibabaTraceParser.extractRamMb(tasks),
                1e-6
        );

        assertArrayEquals(
                new double[]{631.072},
                AlibabaTraceParser.extractStorageMb(tasks),
                1e-6
        );

        assertArrayEquals(
                new double[]{60.0},
                AlibabaTraceParser.extractBwMbps(tasks),
                1e-9
        );

        assertArrayEquals(
                new long[]{5000L},
                AlibabaTraceParser.extractLengthsMI(tasks)
        );
    }

    @Test
    void cachedSampleIsIdenticalToFreshParse() throws IOException {
        Path file = createCsv(
                "t1,1,j_1,1,Terminated,100,110,50,0.2",
                "t2,1,j_1,1,Terminated,100,137,30,1.7",
                "t3,1,j_2,1,Terminated,5,9,250,3.33",
                "t4,1,j_3,1,Terminated,7,70,95,0.01",
                "t5,1,j_3,1,Terminated,1,2,100,2.5");
        Path cache = tempDir.resolve("cache/sample.csv");
        AlibabaTraceParser parser = new AlibabaTraceParser();

        List<AlibabaTraceParser.TaskSpec> fresh = parser.parse(file, 3, 9L);
        List<AlibabaTraceParser.TaskSpec> first = parser.parseWithCache(file, 3, 9L, cache);
        assertTrue(Files.isRegularFile(cache));
        List<AlibabaTraceParser.TaskSpec> cached = parser.parseWithCache(file, 3, 9L, cache);

        for (List<AlibabaTraceParser.TaskSpec> other : List.of(first, cached)) {
            assertEquals(fresh.size(), other.size());
            for (int i = 0; i < fresh.size(); i++) {
                AlibabaTraceParser.TaskSpec a = fresh.get(i), b = other.get(i);
                assertEquals(a.taskName, b.taskName);
                assertEquals(a.sourceRow, b.sourceRow);
                assertEquals(a.cpuCores, b.cpuCores, 0.0);
                assertEquals(a.ramMb, b.ramMb, 0.0);
                assertEquals(a.storageMb, b.storageMb, 0.0);
                assertEquals(a.bwMbps, b.bwMbps, 0.0);
                assertEquals(a.lengthMI, b.lengthMI);
            }
        }

        // A different sample seed must not reuse the cache.
        List<AlibabaTraceParser.TaskSpec> otherSeed = parser.parseWithCache(file, 3, 10L, cache);
        List<AlibabaTraceParser.TaskSpec> otherFresh = parser.parse(file, 3, 10L);
        for (int i = 0; i < 3; i++) {
            assertEquals(otherFresh.get(i).sourceRow, otherSeed.get(i).sourceRow);
        }
    }
}
