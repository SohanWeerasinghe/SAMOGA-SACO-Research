package com.saco.model;

import com.saco.model.Models.OptimizeRequest;
import java.util.ArrayList;
import java.util.List;

/** Data of the teaching mode: everything that happens in one generation. */
public class LessonModels {

    /** POST /api/v1/lessons */
    public static class LessonRequest {
        /** Tasks, VMs, weights, algorithm, population size and seed. The evaluation budget is not used. */
        public OptimizeRequest workload;
        /** The generation to explain, counted from 1. */
        public int generation = 1;
    }

    public static class Lesson {
        public String algorithm;
        public int generation;
        public int lastGeneration;
        public long seed;
        public List<String> tasks = new ArrayList<>();
        public List<String> vms = new ArrayList<>();
        public double[][] seconds;      // [task][vm]: running time of a task on a VM
        public List<Term> terms = new ArrayList<>();
        /** The population before this generation. */
        public List<Schedule> population = new ArrayList<>();
        /** Positions in population that are copied unchanged. */
        public List<Integer> kept = new ArrayList<>();
        public List<Child> children = new ArrayList<>();
        /** The population after this generation: the kept schedules, then one per child. */
        public List<Schedule> next = new ArrayList<>();
        public double bestBefore;
        public double bestAfter;
        public double meanBefore;
        public double meanAfter;
        public Memory memory;           // SHADE only
        /** Best fitness so far: at the start, then after each generation. */
        public List<Double> history = new ArrayList<>();
        /** Schedules compared with the SAMOGA engine. All of them were the same. */
        public int checkedSchedules;
    }

    /** One part of the fitness and its weight. */
    public static class Term {
        public String name;
        public double weight;

        public Term() { }

        public Term(String name, double weight) {
            this.name = name;
            this.weight = weight;
        }
    }

    public static class Schedule {
        public int[] vms;               // the VM of every task
        public double fitness;
        public double[] parts;          // in the order of Lesson.terms, before weighting
    }

    public static class Child {
        public int[] drawnA;            // positions in population
        public int parentA;
        public int[] drawnB;
        public int parentB;
        public double cr;
        public double mr;
        public Integer crSlot;          // SHADE only: the memory slots the rates came from
        public Integer mrSlot;
        public boolean crossed;
        public boolean[] fromB;         // null when there was no crossover
        public int[] afterCrossover;
        public List<Mutation> mutations = new ArrayList<>();
        /** Tasks moved because their VM was too small for them. */
        public List<Mutation> repairs = new ArrayList<>();
        public Schedule result;
        public boolean better;          // better than parent A, so it takes its place
    }

    public static class Mutation {
        public int task;
        public int from;
        public int to;

        public Mutation() { }

        public Mutation(int task, int from, int to) {
            this.task = task;
            this.from = from;
            this.to = to;
        }
    }

    /** The SHADE memory of successful rates. */
    public static class Memory {
        public double[] crBefore;
        public double[] mrBefore;
        public double[] crAfter;
        public double[] mrAfter;
        public Integer slot;            // the slot that was rewritten, null when no child was better
    }
}
