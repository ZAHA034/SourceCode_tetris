package kr.ac.jbnu.se.tetris.core;

import java.util.ArrayDeque;
import kr.ac.jbnu.se.tetris.core.TimedPlayer.Input;

/** Runs ordinary movement inputs; a mouse click never teleports through occupied cells. */
public final class MousePlacement {
    private final ArrayDeque<Input> steps = new ArrayDeque<>();
    private int spawn;
    public void clear() { steps.clear(); }
    public boolean plan(TimedPlayer player, int column, boolean rotate) {
        clear();
        if (column < 0 || column >= Grid.WIDTH || player.clearing() || player.game().isOver()) return false;
        spawn = player.spawns();
        if (rotate) { steps.add(Input.CW); return true; }
        PieceState position = player.piece();
        int left = Grid.WIDTH;
        for (int[] cell : position.cells()) left = Math.min(left, cell[1]);
        int distance = column - left;
        Op op = distance < 0 ? Op.L : Op.R;
        Grid board = player.game().grid();
        for (int i = 0; i < Math.abs(distance); i++) {
            position = Movement.apply(board, position, op);
            if (position == null) { clear(); return false; }
            steps.add(distance < 0 ? Input.L : Input.R);
        }
        return true;
    }
    public Input next(TimedPlayer player, Input keyboard) {
        if (keyboard != null || spawn != player.spawns() || player.clearing() || player.game().isOver()) clear();
        if (keyboard != null || steps.isEmpty()) return keyboard;
        Input next = steps.removeFirst();
        if ((next == Input.L || next == Input.R) && Movement.apply(player.game().grid(), player.piece(),
                next == Input.L ? Op.L : Op.R) == null) {
            clear(); return null;
        }
        return next;
    }
}
