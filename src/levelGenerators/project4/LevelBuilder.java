package levelGenerators.project4;

import java.util.Random;

import engine.core.MarioLevelModel;

/**
 * Constructive half of the hybrid generator: expands a Genome into a tile map using a
 * small segment grammar with built-in fairness / pacing rules:
 *
 *   Level   -> Start Body End
 *   Body    -> Segment Segment ...            (genes are consumed left to right)
 *   Segment -> FLAT | REWARD | STAIRS | HILL | PIPES | ENEMIES | BULLET | GAP | BRIDGE
 *
 * Rules enforced while expanding (the genome is rewritten with the normalised result):
 *   R1 rest rule:     a segment with difficulty > REST_THRESHOLD must be followed by a calm segment.
 *   R2 spacing rule:  two gap-like segments never touch.
 *   R3 runway rule:   every pit has a flat run-up of >= 3 tiles and a landing of >= 3 tiles.
 *   R4 jump limits:   pit widths <= 5 (or <= 3 per hop when bridged), vertical steps <= 3 tiles.
 *   R5 safe zones:    no enemies in the first 10 / last 10 tiles nor within 3 tiles of a segment border.
 */
public class LevelBuilder {
    public static final int START_LEN = 10;
    public static final int END_LEN = 10;
    public static final double REST_THRESHOLD = 0.55;
    public static final double CALM_THRESHOLD = 0.30;

    public static class Result {
        public MarioLevelModel model;
        public int[] segType = new int[Genome.N];
        public int[] segStart = new int[Genome.N];
        public int[] segLen = new int[Genome.N];
        public double[] segDiff = new double[Genome.N];
        public int placed = 0;
        public int bodyStart, bodyEnd;
    }

    private final int W, H, G; // G = row index of the top ground row
    private MarioLevelModel m;
    private Random rnd;

    private LevelBuilder(int w, int h) {
        this.W = w;
        this.H = h;
        this.G = h - 2;
    }

    /** Build the level and normalise the genome in place (Lamarckian repair). */
    public static Result build(Genome g, int width, int height) {
        return new LevelBuilder(width, height).run(g);
    }

    private static double clamp01(double v) {
        return Math.max(0, Math.min(1, v));
    }

    private int minLen(SegmentType t, double d) {
        switch (t) {
            case FLAT:
                return 6;
            case REWARD:
                return 9;
            case STAIRS: {
                int h = 2 + (int) Math.round(d * 2);
                return 2 * h + 2 + 6;
            }
            case HILL:
                return 14;
            case PIPES:
                return 4 + 6 * (1 + (int) Math.round(d * 2));
            case ENEMIES:
                return 6 + 3 * (1 + (int) Math.round(d * 4));
            case BULLET:
                return 12;
            case GAP:
                return 3 + (2 + (int) Math.round(d * 3)) + 3;
            case BRIDGE:
                return 3 + (6 + (int) Math.round(d * 3)) + 3;
            default:
                return 6;
        }
    }

    private Result run(Genome g) {
        Result res = new Result();
        m = new MarioLevelModel(W, H);
        m.clearMap();
        res.model = m;
        for (int x = 0; x < W; x++) {
            m.setBlock(x, G, MarioLevelModel.GROUND);
            m.setBlock(x, G + 1, MarioLevelModel.GROUND);
        }

        res.bodyStart = START_LEN;
        res.bodyEnd = W - END_LEN;
        int x = res.bodyStart;
        double prevDiff = 0;
        boolean prevGapLike = false;

        for (int i = 0; i < Genome.N; i++) {
            if (res.bodyEnd - x < 6) {
                break;
            }
            this.rnd = new Random(g.detail[i] * 31L + 17);
            SegmentType t = SegmentType.values()[g.type[i]];
            double d = clamp01(g.diff[i]);

            // R1: rest rule
            if (prevDiff > REST_THRESHOLD && t.difficulty(d) > CALM_THRESHOLD) {
                t = (g.detail[i] % 2 == 0) ? SegmentType.FLAT : SegmentType.REWARD;
            }
            // R2: spacing rule
            if (prevGapLike && t.gapLike) {
                t = SegmentType.FLAT;
            }

            int len = Math.max(g.len[i], minLen(t, d));
            len = Math.min(len, res.bodyEnd - x);
            if (res.bodyEnd - (x + len) < 8) {
                len = res.bodyEnd - x; // absorb a too-small tail
            }
            if (len < minLen(t, d)) {
                t = SegmentType.FLAT;
            }

            switch (t) {
                case FLAT:
                    flat(x, len);
                    break;
                case REWARD:
                    reward(x, len, d);
                    break;
                case STAIRS:
                    stairs(x, len, d);
                    break;
                case HILL:
                    hill(x, len, d);
                    break;
                case PIPES:
                    pipes(x, len, d);
                    break;
                case ENEMIES:
                    enemies(x, len, d);
                    break;
                case BULLET:
                    bullet(x, len, d);
                    break;
                case GAP:
                    gap(x, len, d);
                    break;
                case BRIDGE:
                    bridge(x, len, d);
                    break;
            }

            double sd = t.difficulty(d);
            res.segType[i] = t.ordinal();
            res.segStart[i] = x;
            res.segLen[i] = len;
            res.segDiff[i] = sd;
            res.placed = i + 1;
            g.type[i] = t.ordinal();
            g.len[i] = len;
            prevDiff = sd;
            prevGapLike = t.gapLike;
            x += len;
        }

        endZone();
        m.setBlock(2, G - 1, MarioLevelModel.MARIO_START);
        return res;
    }

    // ------------------------------------------------------------------ helpers
    private boolean isEmpty(int x, int y) {
        return m.getBlock(x, y) == MarioLevelModel.EMPTY;
    }

    private void put(int x, int y, char c) {
        if (isEmpty(x, y)) m.setBlock(x, y, c);
    }

    private void endZone() {
        int s = W - END_LEN;
        // 4-step staircase up to a plateau, flag on top
        for (int k = 0; k < 4; k++) {
            m.setRectangle(s + k, G - 1 - k, 1, k + 1, MarioLevelModel.PYRAMID_BLOCK);
        }
        m.setRectangle(s + 4, G - 4, W - (s + 4), 4, MarioLevelModel.PYRAMID_BLOCK);
        m.setBlock(W - 3, G - 5, MarioLevelModel.MARIO_EXIT);
    }

    private boolean groundBelow(int x) {
        return m.getBlock(x, G) == MarioLevelModel.GROUND;
    }

    private void enemyAt(int x, double d, boolean allowWings) {
        if (!isEmpty(x, G - 1) || !groundBelow(x)) return;
        char[] plain = MarioLevelModel.getEnemyCharacters(false); // g r k y
        char c;
        double roll = rnd.nextDouble();
        if (d < 0.25) {
            c = MarioLevelModel.GOOMBA;
        } else if (d < 0.6) {
            c = roll < 0.5 ? MarioLevelModel.GOOMBA : (roll < 0.8 ? MarioLevelModel.GREEN_KOOPA : MarioLevelModel.RED_KOOPA);
        } else {
            c = plain[rnd.nextInt(plain.length)];
            if (c == MarioLevelModel.SPIKY && d < 0.7) c = MarioLevelModel.RED_KOOPA;
        }
        if (allowWings && d > 0.5 && rnd.nextDouble() < d * 0.5) {
            c = MarioLevelModel.getWingedEnemyVersion(c, true);
        }
        m.setBlock(x, G - 1, c);
    }

    private char bumpable(boolean preferPowerup) {
        double r = rnd.nextDouble();
        if (preferPowerup && r < 0.5) return MarioLevelModel.SPECIAL_QUESTION_BLOCK;
        if (r < 0.40) return MarioLevelModel.NORMAL_BRICK;
        if (r < 0.65) return MarioLevelModel.COIN_QUESTION_BLOCK;
        if (r < 0.80) return MarioLevelModel.SPECIAL_QUESTION_BLOCK;
        if (r < 0.90) return MarioLevelModel.COIN_BRICK;
        return MarioLevelModel.SPECIAL_BRICK;
    }

    // ------------------------------------------------------------------ segments
    private void flat(int x0, int len) {
        if (rnd.nextDouble() < 0.6) {
            int n = 3 + rnd.nextInt(3);
            int cx = x0 + 2 + rnd.nextInt(Math.max(1, len - n - 3));
            int cy = G - 3 - rnd.nextInt(2);
            for (int i = 0; i < n; i++) put(cx + i, cy, MarioLevelModel.COIN);
        }
    }

    private void reward(int x0, int len, double d) {
        int n = 3 + rnd.nextInt(Math.min(4, len - 6));
        int bx = x0 + 2 + rnd.nextInt(Math.max(1, len - n - 3));
        boolean power = rnd.nextDouble() < 0.7;
        for (int i = 0; i < n; i++) {
            m.setBlock(bx + i, G - 4, bumpable(power && i == n / 2));
        }
        if (power) m.setBlock(bx + n / 2, G - 4, MarioLevelModel.SPECIAL_QUESTION_BLOCK);
        // coins above the blocks
        if (rnd.nextDouble() < 0.6) {
            for (int i = 0; i < n; i++) put(bx + i, G - 6, MarioLevelModel.COIN);
        }
        // optional single goomba on the ground below
        if (d > 0.3 && rnd.nextDouble() < d) {
            enemyAt(x0 + len / 2 + rnd.nextInt(3) - 1, 0.1, false);
        }
    }

    private void stairs(int x0, int len, double d) {
        int h = 2 + (int) Math.round(d * 2); // 2..4
        int x = x0 + 3;
        for (int k = 0; k < h; k++) {
            m.setRectangle(x + k, G - 1 - k, 1, k + 1, MarioLevelModel.PYRAMID_BLOCK);
        }
        m.setRectangle(x + h, G - h, 2, h, MarioLevelModel.PYRAMID_BLOCK);
        for (int k = 0; k < h; k++) {
            int cx = x + h + 2 + k;
            m.setRectangle(cx, G - h + k, 1, h - k, MarioLevelModel.PYRAMID_BLOCK);
        }
        if (rnd.nextDouble() < 0.5) {
            put(x + h, G - h - 2, MarioLevelModel.COIN);
            put(x + h + 1, G - h - 2, MarioLevelModel.COIN);
        }
    }

    private void hill(int x0, int len, double d) {
        int hh = d > 0.6 ? 3 : 2;
        int s = x0 + 3;
        int top = Math.max(4, len - 10);
        for (int k = 0; k < hh - 1; k++) {
            m.setRectangle(s + k, G - 1 - k, 1, k + 1, MarioLevelModel.GROUND);
        }
        int px = s + hh - 1;
        m.setRectangle(px, G - hh, top, hh, MarioLevelModel.GROUND);
        for (int k = 0; k < hh - 1; k++) {
            int cx = px + top + k;
            m.setRectangle(cx, G - hh + 1 + k, 1, hh - 1 - k, MarioLevelModel.GROUND);
        }
        // content on top of the plateau
        if (d > 0.35) {
            int n = 1 + (d > 0.7 ? 1 : 0);
            for (int i = 0; i < n; i++) {
                int ex = px + 1 + rnd.nextInt(Math.max(1, top - 2));
                int ey = G - hh - 1;
                if (isEmpty(ex, ey)) {
                    m.setBlock(ex, ey, d > 0.6 ? MarioLevelModel.RED_KOOPA : MarioLevelModel.GOOMBA);
                }
            }
        }
        if (rnd.nextDouble() < 0.5) {
            for (int i = 0; i < Math.min(4, top); i++) put(px + i, G - hh - 3, MarioLevelModel.COIN);
        }
    }

    private void pipes(int x0, int len, double d) {
        int n = 1 + (int) Math.round(d * 2);
        for (int i = 0; i < n; i++) {
            int x = x0 + 3 + 6 * i;
            int h = 2 + (rnd.nextDouble() < d ? 1 : 0);
            char type = (h >= 2 && rnd.nextDouble() < d * 0.5) ? MarioLevelModel.PIPE_FLOWER : MarioLevelModel.PIPE;
            m.setRectangle(x, G - h, 2, h, type);
        }
    }

    private void enemies(int x0, int len, double d) {
        int n = 1 + (int) Math.round(d * 4);
        int lo = x0 + 3, hi = x0 + len - 4;
        int slots = (hi - lo) / 3 + 1;
        n = Math.min(n, slots);
        // deterministic spread: pick n distinct slots
        boolean[] used = new boolean[slots];
        for (int i = 0; i < n; i++) {
            int s;
            int tries = 0;
            do {
                s = rnd.nextInt(slots);
                tries++;
            } while (used[s] && tries < 20);
            used[s] = true;
            enemyAt(lo + s * 3, d, true);
        }
        // optional coin/block reward above
        if (rnd.nextDouble() < 0.4) {
            put(lo + 2, G - 4, MarioLevelModel.COIN_QUESTION_BLOCK);
        }
    }

    private void bullet(int x0, int len, double d) {
        int count = d > 0.75 ? 2 : 1;
        for (int c = 0; c < count; c++) {
            int x = x0 + len / 2 - 3 + c * 6;
            int h = d < 0.5 ? 2 : 1; // low launcher: bill flies at head height of small Mario
            m.setRectangle(x, G - h, 1, h, MarioLevelModel.BULLET_BILL);
        }
    }

    private void gap(int x0, int len, double d) {
        int w = 2 + (int) Math.round(d * 3); // 2..5
        int lead = Math.max(3, (len - w) / 2);
        int gx = x0 + lead;
        m.setRectangle(gx, G, w, 2, MarioLevelModel.EMPTY);
        if (d < 0.8) { // coin arc shows the jump trajectory
            for (int i = 0; i < w; i++) put(gx + i, G - 3, MarioLevelModel.COIN);
            if (w >= 4) {
                put(gx, G - 2, MarioLevelModel.COIN);
                put(gx + w - 1, G - 2, MarioLevelModel.COIN);
                m.setBlock(gx, G - 3, MarioLevelModel.EMPTY);
                m.setBlock(gx + w - 1, G - 3, MarioLevelModel.EMPTY);
            }
        }
    }

    private void bridge(int x0, int len, double d) {
        int w = 6 + (int) Math.round(d * 3); // 6..9
        int lead = Math.max(3, (len - w) / 2);
        int gx = x0 + lead;
        m.setRectangle(gx, G, w, 2, MarioLevelModel.EMPTY);
        int sideL = (w - 3) / 2;
        int px = gx + sideL;
        m.setRectangle(px, G - 2, 3, 1, MarioLevelModel.PLATFORM);
        m.setBlock(px + 1, G - 1, MarioLevelModel.PLATFORM_BACKGROUND);
        m.setBlock(px + 1, G, MarioLevelModel.PLATFORM_BACKGROUND);
        if (rnd.nextDouble() < 0.7) {
            for (int i = 0; i < 3; i++) put(px + i, G - 5, MarioLevelModel.COIN);
        }
    }
}
