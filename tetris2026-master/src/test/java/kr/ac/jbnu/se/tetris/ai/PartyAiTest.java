package kr.ac.jbnu.se.tetris.ai;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
import kr.ac.jbnu.se.tetris.core.*;

class PartyAiTest {
    @Test void aiContinuesAfterExternalMutationWithPrefetchAndDeferredClears() {
        TimedPlayer player = new TimedPlayer(new GameModel(17,2,GameModel.Scheduler.NONE),0);
        AiController ai = new AiController(player, () -> Opponent.NONE,
            new Brain(new BaselineScorer(),0,null,new SplitMix64(17)),10,30);
        ai.prefetchWith(Runnable::run);
        player.setClearDelay(800);
        for(int tick=0; tick<5000 && !player.game().isOver(); tick++) {
            if(tick==1000) {
                assertTrue(PartyRules.obstruct(player,4));
                ai.boardChanged();
            }
            var input = ai.poll();
            if(player.clearing()) assertNull(input,"AI must not move a pending line-clear piece");
            player.tick(input);
        }
        assertTrue(player.game().pieces()>5);
        assertFalse(player.game().isOver());
    }
}
