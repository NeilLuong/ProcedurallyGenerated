package levelGenerators.project4;

import java.util.Random;

/**
 * Genotype of a level: a fixed-size list of segment genes. Each gene holds
 * (segment type, difficulty parameter, requested length, detail seed).
 * The detail seed drives all small random choices inside a segment, so mutating one gene
 * never reshuffles the content of the other segments (locality of variation).
 */
public class Genome {
    public static final int N = 16;
    public static final int MIN_LEN = 8, MAX_LEN = 22;

    public int[] type = new int[N];
    public double[] diff = new double[N];
    public int[] len = new int[N];
    public int[] detail = new int[N];

    public Genome copy() {
        Genome g = new Genome();
        System.arraycopy(type, 0, g.type, 0, N);
        System.arraycopy(diff, 0, g.diff, 0, N);
        System.arraycopy(len, 0, g.len, 0, N);
        System.arraycopy(detail, 0, g.detail, 0, N);
        return g;
    }

    public static Genome random(Random r) {
        Genome g = new Genome();
        for (int i = 0; i < N; i++) g.randomizeGene(i, r);
        return g;
    }

    public void randomizeGene(int i, Random r) {
        type[i] = r.nextInt(SegmentType.COUNT);
        diff[i] = r.nextDouble();
        len[i] = MIN_LEN + r.nextInt(MAX_LEN - MIN_LEN + 1);
        detail[i] = r.nextInt(Integer.MAX_VALUE);
    }
}
