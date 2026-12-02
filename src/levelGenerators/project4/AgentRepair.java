package levelGenerators.project4;

import engine.core.MarioAgent;
import engine.core.MarioGame;
import engine.core.MarioResult;
import engine.helper.GameStatus;

/**
 * Agent-in-the-loop half of the hybrid generator. The level is played by the framework's A* agent
 * (Robin Baumgarten). On failure the place where Mario died is mapped back to the responsible segment,
 * whose difficulty is lowered (or which is replaced by a rest segment) and the level is rebuilt.
 */
public class AgentRepair {
    public static final int GAME_SECONDS = 120;

    public static class Playthrough {
        public boolean won;
        public float completion;
        public int ticks;
        public int kills, hurts, jumps;
    }

    public static final String DEFAULT_AGENT = "robinBaumgarten";

    public static MarioAgent newAgent(String name) {
        try {
            return (MarioAgent) Class.forName("agents." + name + ".Agent").getDeclaredConstructor().newInstance();
        } catch (Exception e) {
            throw new RuntimeException("cannot create agent " + name, e);
        }
    }

    public static Playthrough play(String level) {
        return play(level, DEFAULT_AGENT);
    }

    public static Playthrough play(String level, String agent) {
        MarioResult r = new MarioGame().runGame(newAgent(agent), level, GAME_SECONDS, 0, false);
        Playthrough p = new Playthrough();
        p.won = r.getGameStatus() == GameStatus.WIN;
        p.completion = r.getCompletionPercentage();
        p.ticks = r.getAgentEvents().size();
        p.kills = r.getKillsTotal();
        p.hurts = r.getMarioNumHurts();
        p.jumps = r.getNumJumps();
        return p;
    }

    /** Play twice before declaring failure: the A* agent is time-budgeted and can have an unlucky run. */
    public static Playthrough playConfirmed(String level, String agent) {
        Playthrough p = play(level, agent);
        if (p.won) return p;
        Playthrough q = play(level, agent);
        return q.won ? q : (q.completion < p.completion ? q : p);
    }

    /** Lower the difficulty of the segment responsible for a failure at tile column xFail. */
    public static boolean repair(Genome g, LevelBuilder.Result r, int xFail) {
        int best = -1;
        double bestDiff = -1;
        for (int i = 0; i < r.placed; i++) {
            int s = r.segStart[i], e = r.segStart[i] + r.segLen[i];
            // the hazard that killed Mario lies at or somewhat before the death position
            boolean near = (xFail >= s - 3 && xFail < e + 1) || (e > xFail - 8 && s <= xFail);
            if (near && r.segDiff[i] > bestDiff) {
                bestDiff = r.segDiff[i];
                best = i;
            }
        }
        if (best < 0 || bestDiff <= 0) return false;
        g.diff[best] = Math.max(0, g.diff[best] - 0.3);
        if (g.diff[best] < 0.1) {
            g.type[best] = SegmentType.FLAT.ordinal();
        }
        return true;
    }
}
