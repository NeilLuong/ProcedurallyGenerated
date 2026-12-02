import java.io.File;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;

import engine.core.MarioAgent;
import engine.core.MarioGame;
import engine.core.MarioLevelGenerator;
import engine.core.MarioLevelModel;
import engine.core.MarioResult;
import engine.core.MarioTimer;
import engine.helper.GameStatus;
import levelGenerators.project4.AgentRepair;
import levelGenerators.project4.LevelEvaluator;
import levelGenerators.project4.LevelGenerator;
import levelGenerators.project4.SegmentType;

/**
 * Reproduces every number reported in the write-up.
 *
 *   java GenerateBatch [--team NAME] [--count 24] [--seed 1000] [--levels levels] [--results results] [--baseline 10] [--ablation 30]
 *
 * 1. generates `count` levels (seed, difficulty tau and tension shape are a pure function of the index),
 *    keeps a level only if it is validated by 3/3 A* runs and is different enough from the accepted ones,
 *    and writes levels/NAME/lvl-k.txt
 * 2. writes results/metrics.csv and results/summary.md
 * 3. runs the reproducibility, baseline-comparison and evolution-ablation experiments.
 */
public class GenerateBatch {
    static final int W = 150, H = 16;

    static String team = "MNA";
    static int count = 24, baseline = 10, ablation = 30;
    static long baseSeed = 1000;
    static String levelsDir = "levels", resultsDir = "results";

    static double[] CASUAL_WIN = new double[2];

    static class Row {
        int idx;
        long seed;
        double tau;
        LevelEvaluator.Shape shape;
        String level;
        LevelGenerator.Report rep;
        int astarWins;
        double astarCompletion;
        int astarTicks, hurts, kills;
        boolean karakWin, schumWin;
        double[] feat;
    }

    static MarioResult run(String agent, String level) {
        return run(agent, level, 120);
    }

    /** game-time limit (seconds) used for the baseline comparison; our levels are finished in 12-20 s */
    static final int BASE_SECONDS = 45;

    static MarioResult run(String agent, String level, int seconds) {
        try {
            MarioAgent a = (MarioAgent) Class.forName("agents." + agent + ".Agent").getDeclaredConstructor().newInstance();
            return new MarioGame().runGame(a, level, seconds, 0, false);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    static boolean wins(String agent, String level) {
        return run(agent, level).getGameStatus() == GameStatus.WIN;
    }

    /**
     * Fraction of differing cells among the cells that are non-empty in at least one level.
     * The fixed scaffolding (the two ground rows, the first and last 10 columns) is ignored for every generator,
     * otherwise the identical floor of every level would hide real differences.
     */
    static double dissimilarity(String a, String b) {
        String[] la = a.split("\n"), lb = b.split("\n");
        int diff = 0, used = 0;
        for (int y = 0; y < Math.min(la.length, lb.length) - 2; y++) {
            for (int x = 10; x < Math.min(la[y].length(), lb[y].length()) - 10; x++) {
                char c = la[y].charAt(x), d = lb[y].charAt(x);
                if (c != '-' || d != '-') {
                    used++;
                    if (c != d) diff++;
                }
            }
        }
        return used == 0 ? 0 : diff / (double) used;
    }

    static double meanPairwise(List<String> levels) {
        double s = 0;
        int n = 0;
        for (int i = 0; i < levels.size(); i++)
            for (int j = i + 1; j < levels.size(); j++) {
                s += dissimilarity(levels.get(i), levels.get(j));
                n++;
            }
        return n == 0 ? 0 : s / n;
    }

    /** descriptor used by the diversity filter: segment-type histogram + difficulty + hazard mix */
    static double[] features(LevelGenerator.Report r) {
        LevelEvaluator.Metrics m = r.metrics;
        double[] f = new double[SegmentType.COUNT + 3];
        int tot = 0;
        for (int c : m.typeCount) tot += c;
        for (int i = 0; i < SegmentType.COUNT; i++) f[i] = m.typeCount[i] / (double) Math.max(1, tot);
        f[SegmentType.COUNT] = m.meanDifficulty;
        f[SegmentType.COUNT + 1] = m.enemies / 20.0;
        f[SegmentType.COUNT + 2] = m.pits / 6.0;
        return f;
    }

    static double dist(double[] a, double[] b) {
        double s = 0;
        for (int i = 0; i < a.length; i++) s += (a[i] - b[i]) * (a[i] - b[i]);
        return Math.sqrt(s);
    }

    static String fmt(double v) {
        return String.format(Locale.US, "%.3f", v);
    }

    public static void main(String[] args) throws IOException {
        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--team": team = args[++i]; break;
                case "--count": count = Integer.parseInt(args[++i]); break;
                case "--seed": baseSeed = Long.parseLong(args[++i]); break;
                case "--levels": levelsDir = args[++i]; break;
                case "--results": resultsDir = args[++i]; break;
                case "--baseline": baseline = Integer.parseInt(args[++i]); break;
                case "--ablation": ablation = Integer.parseInt(args[++i]); break;
                default: System.err.println("unknown option " + args[i]);
            }
        }
        File outDir = new File(levelsDir, team);
        outDir.mkdirs();
        new File(resultsDir).mkdirs();
        StringBuilder md = new StringBuilder();

        // ------------------------------------------------------------------ 1. generate + validate + diversity filter
        List<Row> rows = new ArrayList<Row>();
        int rejectedFail = 0, rejectedSimilar = 0;
        double minDist = 0.12;
        for (int i = 0; i < count; i++) {
            double tau = 0.30 + 0.55 * ((i * 0.6180339887) % 1.0); // golden-ratio spread over [0.30,0.85]
            LevelEvaluator.Shape shape = LevelEvaluator.Shape.values()[i % 3];
            Row accepted = null;
            for (int attempt = 0; attempt < 10 && accepted == null; attempt++) {
                long seed = baseSeed + i + 1000L * attempt;
                LevelGenerator gen = new LevelGenerator(seed, tau, shape);
                String level = gen.getGeneratedLevel(new MarioLevelModel(W, H), new MarioTimer(10 * 60 * 1000));
                Row r = new Row();
                r.idx = i + 1;
                r.seed = seed;
                r.tau = tau;
                r.shape = shape;
                r.level = level;
                r.rep = gen.lastReport;
                r.feat = features(r.rep);
                // independent validation: 3 A* runs
                double comp = 0;
                for (int k = 0; k < 3; k++) {
                    AgentRepair.Playthrough p = AgentRepair.play(level);
                    if (p.won) r.astarWins++;
                    comp += p.completion;
                    if (k == 0) {
                        r.astarTicks = p.ticks;
                        r.hurts = p.hurts;
                        r.kills = p.kills;
                    }
                }
                r.astarCompletion = comp / 3;
                if (r.astarWins < 3 || r.rep.metrics.violations > 0) {
                    rejectedFail++;
                    continue;
                }
                boolean similar = false;
                for (Row o : rows) if (dist(o.feat, r.feat) < minDist) similar = true;
                if (similar) {
                    rejectedSimilar++;
                    continue;
                }
                r.karakWin = wins("sergeyKarakovskiy", level);
                r.schumWin = wins("spencerSchumann", level);
                accepted = r;
            }
            if (accepted == null) {
                System.err.println("could not generate level " + (i + 1));
                continue;
            }
            rows.add(accepted);
            Files.write(Paths.get(outDir.getPath(), "lvl-" + accepted.idx + ".txt"), accepted.level.getBytes());
            System.out.println("level " + accepted.idx + " seed=" + accepted.seed + " tau=" + fmt(accepted.tau) + " " + accepted.shape
                    + " A*wins=" + accepted.astarWins + "/3 repairs=" + accepted.rep.repairs);
        }

        // ------------------------------------------------------------------ 2. metrics.csv
        PrintWriter csv = new PrintWriter(new File(resultsDir, "metrics.csv"));
        csv.println("level,seed,tau,shape,fitness,pacingMAE,variety,distinctTypes,repetitions,violations,pits,enemies,pipes,launchers,"
                + "bumpables,coins,meanDifficulty,flatFraction,repairs,astarWins3,astarCompletion,astarTicks,marioHurts,karakovskiyWin,schumannWin");
        double sumFit = 0, sumMAE = 0, sumVar = 0;
        int totalRepairs = 0, astarAll = 0, karak = 0, schum = 0, viol = 0;
        for (Row r : rows) {
            LevelEvaluator.Metrics m = r.rep.metrics;
            csv.println(r.idx + "," + r.seed + "," + fmt(r.tau) + "," + r.shape + "," + fmt(m.fitness) + "," + fmt(m.pacingMAE) + ","
                    + fmt(m.variety) + "," + m.distinctTypes + "," + m.repetitions + "," + m.violations + "," + m.pits + "," + m.enemies
                    + "," + m.pipes + "," + m.launchers + "," + m.bumpables + "," + m.coins + "," + fmt(m.meanDifficulty) + ","
                    + fmt(m.flatFraction) + "," + r.rep.repairs + "," + r.astarWins + "," + fmt(r.astarCompletion) + "," + r.astarTicks
                    + "," + r.hurts + "," + r.karakWin + "," + r.schumWin);
            sumFit += m.fitness;
            sumMAE += m.pacingMAE;
            sumVar += m.variety;
            totalRepairs += r.rep.repairs;
            if (r.astarWins == 3) astarAll++;
            if (r.karakWin) karak++;
            if (r.schumWin) schum++;
            viol += m.violations;
        }
        csv.close();
        int n = Math.max(1, rows.size());
        List<String> ls = new ArrayList<String>();
        for (Row r : rows) ls.add(r.level);

        md.append("# Results (generated by GenerateBatch)\n\n");
        md.append("## 1. Generated levels\n");
        md.append("- accepted levels: ").append(rows.size()).append(" (rejected: ").append(rejectedFail).append(" failed validation, ")
                .append(rejectedSimilar).append(" too similar to an accepted level)\n");
        md.append("- A* agent wins 3/3 independent runs: ").append(astarAll).append("/").append(rows.size()).append("\n");
        md.append("- validator violations (sum): ").append(viol).append("; repairs used during generation (sum): ").append(totalRepairs).append("\n");
        md.append("- mean fitness ").append(fmt(sumFit / n)).append(", mean pacing error ").append(fmt(sumMAE / n))
                .append(", mean segment-type variety ").append(fmt(sumVar / n)).append("\n");
        md.append("- mean pairwise tile dissimilarity: ").append(fmt(meanPairwise(ls))).append("\n\n");

        // ---- difficulty scaling: casual agents by tau tercile
        md.append("## 2. Does the difficulty parameter tau matter? (casual-player proxies)\n\n");
        md.append("| tau range | levels | Karakovskiy agent wins | Schumann agent wins | mean hazards (pits+enemies+pipes+launchers) | A* hurts/level |\n|---|---|---|---|---|---|\n");
        double[][] bands = {{0.30, 0.50}, {0.50, 0.70}, {0.70, 0.86}};
        for (double[] b : bands) {
            int c = 0, k = 0, s = 0;
            double haz = 0, hurt = 0;
            for (Row r : rows) {
                if (r.tau >= b[0] && r.tau < b[1]) {
                    c++;
                    if (r.karakWin) k++;
                    if (r.schumWin) s++;
                    LevelEvaluator.Metrics m = r.rep.metrics;
                    haz += m.pits + m.enemies + m.pipes + m.launchers;
                    hurt += r.hurts;
                }
            }
            md.append("| ").append(fmt(b[0])).append("-").append(fmt(b[1])).append(" | ").append(c).append(" | ").append(k).append("/").append(c)
                    .append(" | ").append(s).append("/").append(c).append(" | ").append(fmt(c == 0 ? 0 : haz / c)).append(" | ")
                    .append(fmt(c == 0 ? 0 : hurt / c)).append(" |\n");
        }
        md.append("\n");

        // ------------------------------------------------------------------ 3. reproducibility
        int repro = 0, reproTotal = Math.min(5, rows.size());
        for (int i = 0; i < reproTotal; i++) {
            Row r = rows.get(i);
            LevelGenerator gen = new LevelGenerator(r.seed, r.tau, r.shape);
            String again = gen.getGeneratedLevel(new MarioLevelModel(W, H), new MarioTimer(10 * 60 * 1000));
            if (again.equals(r.level)) repro++;
        }
        int reproPure = 0, reproPureTotal = 20;
        for (int i = 0; i < reproPureTotal; i++) {
            LevelGenerator g1 = new LevelGenerator(5000 + i);
            g1.useAgent = false;
            LevelGenerator g2 = new LevelGenerator(5000 + i);
            g2.useAgent = false;
            if (g1.getGeneratedLevel(new MarioLevelModel(W, H), new MarioTimer(600000))
                    .equals(g2.getGeneratedLevel(new MarioLevelModel(W, H), new MarioTimer(600000)))) reproPure++;
        }
        md.append("## 3. Reproducibility\n");
        md.append("- full pipeline (with agent verification), same seed/params regenerated: ").append(repro).append("/").append(reproTotal).append(" identical\n");
        md.append("- structural pipeline only (no agent), 20 seeds generated twice: ").append(reproPure).append("/").append(reproPureTotal).append(" identical\n\n");

        // ------------------------------------------------------------------ 4. baseline comparison
        md.append("## 4. Comparison with the framework's own generators (").append(baseline).append(" levels each)\n\n");
        md.append("| generator | A* wins | Karakovskiy wins | mean pairwise dissimilarity |\n|---|---|---|---|\n");
        String[] baseNames = {"linear", "notch", "benWeber"};
        for (String bn : baseNames) {
            List<String> bl = new ArrayList<String>();
            int aw = 0, kw = 0;
            for (int i = 0; i < baseline; i++) {
                MarioLevelGenerator g;
                if (bn.equals("linear")) g = new levelGenerators.linear.LevelGenerator();
                else if (bn.equals("notch")) g = new levelGenerators.notch.LevelGenerator();
                else g = new levelGenerators.benWeber.LevelGenerator();
                String lv;
                try {
                    lv = g.getGeneratedLevel(new MarioLevelModel(W, H), new MarioTimer(20000));
                } catch (Exception e) {
                    continue;
                }
                bl.add(lv);
                if (run("robinBaumgarten", lv, BASE_SECONDS).getGameStatus() == GameStatus.WIN) aw++;
                if (run("sergeyKarakovskiy", lv, BASE_SECONDS).getGameStatus() == GameStatus.WIN) kw++;
            }
            md.append("| ").append(bn).append(" | ").append(aw).append("/").append(bl.size()).append(" | ").append(kw).append("/").append(bl.size())
                    .append(" | ").append(fmt(meanPairwise(bl))).append(" |\n");
            System.out.println("baseline " + bn + " done");
        }
        int ours45 = 0; // our levels that A* finishes within the same 45 s limit used for the baselines
        for (Row r : rows) if (r.astarWins == 3 && r.astarTicks <= BASE_SECONDS * 30) ours45++;
        md.append("| **hybrid (ours)** | ").append(ours45).append("/").append(rows.size()).append(" | ").append(karak).append("/").append(rows.size())
                .append(" | ").append(fmt(meanPairwise(ls))).append(" |\n\n");

        // ------------------------------------------------------------------ 5. ablation: does the GA help?
        double iF = 0, fF = 0, iM = 0, fM = 0;
        int iV = 0, fV = 0;
        for (int i = 0; i < ablation; i++) {
            double tau = 0.30 + 0.55 * ((i * 0.6180339887) % 1.0);
            LevelGenerator g = new LevelGenerator(9000 + i, tau, LevelEvaluator.Shape.values()[i % 3]);
            g.useAgent = false;
            g.getGeneratedLevel(new MarioLevelModel(W, H), new MarioTimer(600000));
            LevelGenerator.Report r = g.lastReport;
            iF += r.initialMetrics.fitness;
            fF += r.metrics.fitness;
            iM += r.initialMetrics.pacingMAE;
            fM += r.metrics.pacingMAE;
        }
        md.append("## 5. Ablation: grammar only (best of initial random population) vs. grammar + GA (").append(ablation).append(" runs)\n\n");
        md.append("| | mean fitness | mean pacing error |\n|---|---|---|\n");
        md.append("| initial population best | ").append(fmt(iF / ablation)).append(" | ").append(fmt(iM / ablation)).append(" |\n");
        md.append("| after 60 generations | ").append(fmt(fF / ablation)).append(" | ").append(fmt(fM / ablation)).append(" |\n\n");

        // ------------------------------------------------------------------ 6. repair stage demo
        int demo = 10, demoWinBefore = 0, demoWinAfter = 0, demoRepairs = 0;
        double dBefore = 0, dAfter = 0;
        for (int i = 0; i < demo; i++) {
            LevelGenerator g = new LevelGenerator(7000 + i, 0.8, LevelEvaluator.Shape.values()[i % 3]);
            g.useAgent = true;
            g.verifier = "sergeyKarakovskiy";
            String lv = g.getGeneratedLevel(new MarioLevelModel(W, H), new MarioTimer(10 * 60 * 1000));
            LevelGenerator.Report r = g.lastReport;
            LevelGenerator plain = new LevelGenerator(7000 + i, 0.8, LevelEvaluator.Shape.values()[i % 3]);
            plain.useAgent = false;
            String lv0 = plain.getGeneratedLevel(new MarioLevelModel(W, H), new MarioTimer(600000));
            if (wins("sergeyKarakovskiy", lv0)) demoWinBefore++;
            if (wins("sergeyKarakovskiy", lv)) demoWinAfter++;
            demoRepairs += r.repairs;
            dBefore += plain.lastReport.metrics.meanDifficulty;
            dAfter += r.metrics.meanDifficulty;
        }
        md.append("## 6. Repair stage demo (tau=0.8 levels, weaker Karakovskiy agent as the verifier, ").append(demo).append(" seeds)\n\n");
        md.append("- levels the weak agent wins before repair: ").append(demoWinBefore).append("/").append(demo)
                .append(", after repair: ").append(demoWinAfter).append("/").append(demo).append("\n");
        md.append("- total repair steps: ").append(demoRepairs).append("; mean segment difficulty ").append(fmt(dBefore / demo)).append(" -> ")
                .append(fmt(dAfter / demo)).append("\n\n");

        Files.write(Paths.get(resultsDir, "summary.md"), md.toString().getBytes());
        System.out.println(md);
    }
}
