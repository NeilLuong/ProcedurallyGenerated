package levelGenerators.project4;

import engine.core.MarioLevelModel;

import java.util.ArrayList;
import java.util.List;

public class LevelValidator {
    public static final int MAX_PIT = 5;
    public static final int MAX_RISE = 3;
    public static final int MAX_RISE_JUMP = 2;
    public static final int RUNWAY = 3;
    public static final int SAFE_START = 8, SAFE_END = 6, SAFE_GAP = 2;

    private static boolean solid(char c) {
        for (char b : MarioLevelModel.getBlockTiles()) if (b == c) return true;
        return false;
    }

    private static boolean isEnemy(char c) {
        for (char e : MarioLevelModel.getEnemyCharacters()) if (e == c) return true;
        return false;
    }

    static int surface(MarioLevelModel m, int x) {
        int H = m.getHeight();
        int y = H - 1;
        if (solid(m.getBlock(x,y))) {
            while (y - 1 >= 0 && solid(m.getBlock(x, y - 1))) y--;
            return y;
        }
        for (int yy = 0; yy < H; yy++) {
            if (m.getBlock(x ,yy) == MarioLevelModel.PLATFORM) return yy;
        }
        return -1;
    }

    private static boolean isPlatformSurface(MarioLevelModel m, int x) {
        return !solid(m.getBlock(x, m.getHeight() - 1)) && surface(m, x) >= 0;
    }

    public static List<String> check(MarioLevelModel m) {
        List<String> v = new ArrayList<String>();
        int W = m.getWidth(), H = m.getHeight();
        int[] s = new int[W];
        for (int x = 0; x < W; x++) s[x] = surface(m, x);

        boolean hasStart = false, hasExit = false;
        for (int x = 0; x < W; x++) {
            for (int y = 0; y < H; y++) {
                char c = m.getBlock(x, y);
                if (c == MarioLevelModel.MARIO_START) hasStart = true;
                if (c == MarioLevelModel.MARIO_EXIT) hasExit = true;
            }
        }
        if (!hasStart) v.add("missing Mario start");
        if (!hasExit) v.add("missing exit");

        // walk the surfaces left to right
        int last = -1; // last surfaced column
        for (int x = 0; x < W; x++) {
            if (s[x] < 0) continue;
            if (last >= 0) {
                int pit = x - last - 1;
                if (pit > MAX_PIT) v.add("pit too wide at x=" + last + " (" + pit + ")");
                int rise = s[last] - s[x]; // positive = going up
                int allowed = pit == 0 ? MAX_RISE : MAX_RISE_JUMP;
                if (rise > allowed) v.add("step too high at x=" + x + " (rise " + rise + ", pit " + pit + ")");
                // runway before a pit: previous RUNWAY columns must be flat ground
                if (pit > 0 && !isPlatformSurface(m, last)) {
                    for (int k = 0; k < RUNWAY; k++) {
                        int cx = last - k;
                        if (cx < 0 || s[cx] != s[last] || isPlatformSurface(m, cx)) {
                            v.add("no runway before pit at x=" + (last + 1));
                            break;
                        }
                    }
                }
                // landing after a pit
                if (pit > 0 && !isPlatformSurface(m, x)) {
                    for (int k = 0; k < RUNWAY; k++) {
                        int cx = x + k;
                        if (cx >= W || s[cx] != s[x]) {
                            v.add("no landing after pit at x=" + x);
                            break;
                        }
                    }
                }
            }
            last = x;
        }

        // enemy safety
        for (int x = 0; x < W; x++) {
            for (int y = 0; y < H; y++) {
                if (!isEnemy(m.getBlock(x, y))) continue;
                if (x < SAFE_START || x > W - 1 - SAFE_END) {
                    v.add("enemy in safe zone at x=" + x);
                }
                for (int dx = -SAFE_GAP; dx <= SAFE_GAP; dx++) {
                    int cx = x + dx;
                    if (cx >= 0 && cx < W && s[cx] < 0) {
                        v.add("enemy next to a pit at x=" + x);
                        break;
                    }
                }
            }
        }
        return v;
    }
}
