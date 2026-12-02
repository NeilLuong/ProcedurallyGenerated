import engine.core.MarioGame;
import engine.core.MarioLevelModel;
import engine.core.MarioResult;
import engine.core.MarioTimer;
import levelGenerators.project4.LevelEvaluator;
import levelGenerators.project4.LevelGenerator;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Paths;

public class GenerateProjectLevel {
    public static void main(String[] args) throws IOException {
        long seed = System.nanoTime();
        double tau = -1;
        LevelEvaluator.Shape shape = null;
        boolean agent = true, play = false, trace = false;
        String out = null, verifier = null;
        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--seed": seed = Long.parseLong(args[++i]); break;
                case "--tau": tau = Double.parseDouble(args[++i]); break;
                case "--shape": shape = LevelEvaluator.Shape.valueOf(args[++i].toUpperCase()); break;
                case "--no-agent": agent = false; break;
                case "--out": out = args[++i]; break;
                case "--trace": trace = true; break;
                case "--play": play = true; break;
                case "--verifier": verifier = args[++i]; break;
                default: System.err.println("unknown option " + args[i]);
            }
        }
        LevelGenerator gen = new LevelGenerator(seed, tau, shape);
        gen.useAgent = agent;
        if (trace) gen.trace = System.err;
        if (verifier != null) gen.verifier = verifier;
        String level = gen.getGeneratedLevel(new MarioLevelModel(150, 16), new MarioTimer(5 * 60 * 1000));
        LevelGenerator.Report r = gen.lastReport;
        System.out.println(level);
        System.out.printf("seed=%d tau=%.2f shape=%s fitness=%.2f pacingMAE=%.3f violations=%d repairs=%d agentVerified=%b%n",
                r.seed, r.tau, r.shape, r.metrics.fitness, r.metrics.pacingMAE, r.metrics.violations, r.repairs, r.agentVerified);
        if (out != null) {
            Files.write(Paths.get(out), level.getBytes());
            System.out.println("written " + out);
        }
        if (play) {
            MarioResult res = new MarioGame().runGame(new agents.robinBaumgarten.Agent(), level, 120, 0, true);
            System.out.println("status " + res.getGameStatus() + " completion " + res.getCompletionPercentage());
        }
    }
}
