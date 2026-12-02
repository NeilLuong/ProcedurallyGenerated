package levelGenerators.project4;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

import engine.core.MarioTimer;

/**
 * Search-based half of the hybrid generator: a generational genetic algorithm over Genomes.
 * Tournament selection, one-point crossover, per-gene mutation, elitism. Fully seeded -> reproducible.
 */
public class Evolver {
    public static class Individual {
        public Genome genome;
        public LevelBuilder.Result build;
        public LevelEvaluator.Metrics metrics;
    }

    public int populationSize = 48;
    public int generations = 60;
    public int elites = 2;
    public double crossoverProb = 0.8;
    public double geneMutationProb = 0.12;

    private final int width, height;
    private final LevelEvaluator.Shape shape;
    private final double tau;
    private final Random rnd;

    /** best fitness per generation, kept for the experiments / plots */
    public LevelEvaluator.Metrics initialBestMetrics;
    public final List<Double> bestHistory = new ArrayList<Double>();
    public final List<Double> meanHistory = new ArrayList<Double>();

    public Evolver(int width, int height, LevelEvaluator.Shape shape, double tau, Random rnd) {
        this.width = width;
        this.height = height;
        this.shape = shape;
        this.tau = tau;
        this.rnd = rnd;
    }

    private Individual evaluate(Genome g) {
        Individual ind = new Individual();
        ind.genome = g;
        ind.build = LevelBuilder.build(g, width, height); // normalises g in place
        ind.metrics = LevelEvaluator.evaluate(ind.build, shape, tau);
        return ind;
    }

    private Individual tournament(List<Individual> pop, int k) {
        Individual best = null;
        for (int i = 0; i < k; i++) {
            Individual c = pop.get(rnd.nextInt(pop.size()));
            if (best == null || c.metrics.fitness > best.metrics.fitness) best = c;
        }
        return best;
    }

    private Genome crossover(Genome a, Genome b) {
        Genome c = a.copy();
        int cut = 1 + rnd.nextInt(Genome.N - 1);
        for (int i = cut; i < Genome.N; i++) {
            c.type[i] = b.type[i];
            c.diff[i] = b.diff[i];
            c.len[i] = b.len[i];
            c.detail[i] = b.detail[i];
        }
        return c;
    }

    private void mutate(Genome g) {
        for (int i = 0; i < Genome.N; i++) {
            if (rnd.nextDouble() >= geneMutationProb) continue;
            double r = rnd.nextDouble();
            if (r < 0.25) {
                g.type[i] = rnd.nextInt(SegmentType.COUNT);
            } else if (r < 0.65) {
                g.diff[i] = Math.max(0, Math.min(1, g.diff[i] + rnd.nextGaussian() * 0.2));
            } else if (r < 0.85) {
                g.len[i] = Math.max(Genome.MIN_LEN, Math.min(Genome.MAX_LEN, g.len[i] + rnd.nextInt(7) - 3));
            } else if (r < 0.95) {
                g.detail[i] = rnd.nextInt(Integer.MAX_VALUE);
            } else if (i + 1 < Genome.N) { // swap with neighbour (re-orders the pacing)
                int t = g.type[i]; g.type[i] = g.type[i + 1]; g.type[i + 1] = t;
                double d = g.diff[i]; g.diff[i] = g.diff[i + 1]; g.diff[i + 1] = d;
            }
        }
    }

    /** Run the GA and return the final population sorted by fitness (best first). */
    public List<Individual> run(MarioTimer timer) {
        List<Individual> pop = new ArrayList<Individual>();
        for (int i = 0; i < populationSize; i++) pop.add(evaluate(Genome.random(rnd)));
        Comparator<Individual> byFit = new Comparator<Individual>() {
            public int compare(Individual a, Individual b) {
                return Double.compare(b.metrics.fitness, a.metrics.fitness);
            }
        };
        Collections.sort(pop, byFit);
        initialBestMetrics = pop.get(0).metrics;
        record(pop);
        for (int gen = 0; gen < generations; gen++) {
            if (timer != null && timer.getRemainingTime() < 2000) break;
            List<Individual> next = new ArrayList<Individual>();
            for (int e = 0; e < elites; e++) next.add(pop.get(e));
            while (next.size() < populationSize) {
                Genome child = tournament(pop, 3).genome.copy();
                if (rnd.nextDouble() < crossoverProb) child = crossover(child, tournament(pop, 3).genome);
                mutate(child);
                next.add(evaluate(child));
            }
            pop = next;
            Collections.sort(pop, byFit);
            record(pop);
        }
        return pop;
    }

    private void record(List<Individual> pop) {
        double sum = 0;
        for (Individual i : pop) sum += i.metrics.fitness;
        bestHistory.add(pop.get(0).metrics.fitness);
        meanHistory.add(sum / pop.size());
    }

    /** Rebuild/evaluate a (possibly edited) genome, used by the repair step. */
    public Individual reevaluate(Genome g) {
        return evaluate(g);
    }
}
