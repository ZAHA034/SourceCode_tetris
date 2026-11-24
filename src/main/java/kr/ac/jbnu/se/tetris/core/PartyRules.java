package kr.ac.jbnu.se.tetris.core;

/** Optional special rules. All mutations run on the game's simulation thread. */
public final class PartyRules {
    public static final int SAFE_TOP = Grid.HIDDEN_ROWS + 6;
    public static final int OBSTACLE_COOLDOWN_MS = 15000;
    public static final int EVENT_PERIOD_MS = 30000;
    public static final int EVENT_LENGTH_MS = 5000;
    public static final int CLEAR_DELAY_MS = 800;

    private final long[] obstacleReady = {OBSTACLE_COOLDOWN_MS, OBSTACLE_COOLDOWN_MS};
    private boolean changed;
    private boolean humanDelay=true, aiAttack=true;
    public void configureDifficulty(int level) { humanDelay=level!=1; aiAttack=level>=3; }
    private String message = "B: 방해 공격 · 드래그 이동 / 우클릭 회전";

    public String message() { return message; }
    public boolean changed() { return changed; }
    public long cooldown(int player, long now) {
        return Math.max(0,obstacleReady[player]-now);
    }
    public static long suddenWarningRemaining(long now) {
        if (now < 0 || sudden(now)) return 0;
        long remaining=EVENT_PERIOD_MS-now%EVENT_PERIOD_MS;
        return remaining<=3000 ? remaining : 0;
    }
    public static boolean sudden(long now) {
        return now >= EVENT_PERIOD_MS && now % EVENT_PERIOD_MS < EVENT_LENGTH_MS;
    }
    public static boolean safe(TimedPlayer p) {
        if (p.game().isOver() || p.clearing()) return false;
        for (int row = 0; row < SAFE_TOP; row++)
            for (int col = 0; col < Grid.WIDTH; col++)
                if (p.game().cell(row, col) != Grid.EMPTY) return false;
        return true;
    }
    private static String who(int player) { return player == 0 ? "나" : "AI"; }




    /** Apply the current event delay to each player. */






    public boolean update(TimedMatch match) {
        for(int i=0;i<match.size();i++) match.player(i).setClearDelay(sudden(match.time()) && (i!=0 || humanDelay) ? CLEAR_DELAY_MS : 0);
        return false;
    }
    public boolean auto(TimedMatch match,int player) {
        return match.size()==2 && !match.isOver() && match.time()%1000==0 && requestObstacle(match,player);
    }
    public boolean requestObstacle(TimedMatch match, int player) {
        if (match.size() != 2 || match.isOver() || player < 0 || player > 1 || player==1 && !aiAttack) return false;
        if (cooldown(player, match.time()) > 0) { message = "방해 블록 재사용 대기 중"; return false; }
        // Separate deterministic stream: do not consume the piece/garbage random sequence.
        int column = Math.floorMod(match.time() / OBSTACLE_COOLDOWN_MS + player * 3L, Grid.WIDTH);
        if (!obstruct(match.player(1-player), column)) {
            message = "방해 블록 취소: 안전하게 놓을 자리가 없거나 줄 삭제 대기 중";
            return false;
        }
        obstacleReady[player] = match.time() + OBSTACLE_COOLDOWN_MS;
        message = who(player) + ": 상대에게 장애물 1칸";
        changed = true;
        return true;
    }
    public static boolean obstruct(TimedPlayer target, int column) {
        if (!safe(target)) return false;
        Grid grid = target.game().gridView();
        for (int offset = 0; offset < Grid.WIDTH; offset++) {
            int col = Math.floorMod(column + offset, Grid.WIDTH);
            for (int row = Grid.HEIGHT - 1; row >= SAFE_TOP; row--) {
                if (grid.get(row, col) != Grid.EMPTY) continue;
                if (row < Grid.HEIGHT - 1 && grid.get(row + 1, col) == Grid.EMPTY) continue;
                boolean occupied = false;
                for (int[] cell : target.piece().cells())
                    if (cell[0] == row && cell[1] == col) occupied = true;
                int empty = 0;
                for (int c = 0; c < Grid.WIDTH; c++) if (grid.get(row, c) == Grid.EMPTY) empty++;
                if (occupied || empty <= 1) continue;
                grid.set(row, col, Grid.GARBAGE);
                target.boardChanged();
                return true;
            }
        }
        return false;
    }
    /** Simple visible-state strategy; AI has the same cooldowns and safety conditions. */


}
