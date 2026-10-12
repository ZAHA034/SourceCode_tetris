package kr.ac.jbnu.se.tetris.core;
import org.junit.jupiter.api.Test;
class PartyRulesTest {
    @Test void obstacles() { PartyRulesSmoke.obstacles(); }
    @Test void delayedClear() { PartyRulesSmoke.delayedClear(); }
    @Test void eventWindowActuallyAppliesDelay() {
        for(long at:new long[]{29999,30000,34999,35000,59999,60000}) {
            TimedMatch m=new TimedMatch(17,1,GameModel.Scheduler.NONE,0);
            for(int i=0;i<at;i++)m.tick((TimedPlayer.Input)null);
            PartyRules r=new PartyRules();r.update(m);
            TimedPlayer a=m.player(0);PieceState ghost=a.ghost();
            for(int c=0;c<10;c++)a.game().gridView().set(23,c,8);
            for(int[] cell:ghost.cells())a.game().gridView().set(cell[0],cell[1],0);
            a.tick(TimedPlayer.Input.HD);
            org.junit.jupiter.api.Assertions.assertEquals(PartyRules.sudden(at),a.clearing(),"event boundary "+at);
            if(a.clearing()) {
                for(int i=0;i<799;i++)a.tick(null);
                org.junit.jupiter.api.Assertions.assertTrue(a.clearing());
                a.tick(null);org.junit.jupiter.api.Assertions.assertFalse(a.clearing());
                org.junit.jupiter.api.Assertions.assertEquals(1,a.game().linesTotal());
            }
        }
    }
    @Test void warningStartsThreeSecondsBeforeEachEvent() {
        org.junit.jupiter.api.Assertions.assertEquals(0,PartyRules.suddenWarningRemaining(26999));
        org.junit.jupiter.api.Assertions.assertEquals(3000,PartyRules.suddenWarningRemaining(27000));
        org.junit.jupiter.api.Assertions.assertEquals(1,PartyRules.suddenWarningRemaining(29999));
        org.junit.jupiter.api.Assertions.assertEquals(0,PartyRules.suddenWarningRemaining(30000));
        org.junit.jupiter.api.Assertions.assertEquals(0,PartyRules.suddenWarningRemaining(35000));
        org.junit.jupiter.api.Assertions.assertEquals(3000,PartyRules.suddenWarningRemaining(57000));
    }
    @Test void difficultyPermissionsAndDelays() {
        for(int level=1;level<=5;level++) {
            TimedMatch m=new TimedMatch(17,2,GameModel.Scheduler.NONE,0);
            for(int i=0;i<30000;i++)m.tick(null,null);
            PartyRules rules=new PartyRules();rules.configureDifficulty(level);rules.update(m);
            for(int player=0;player<2;player++) {
                TimedPlayer p=m.player(player);PieceState ghost=p.ghost();
                for(int c=0;c<10;c++)p.game().gridView().set(23,c,8);
                for(int[] cell:ghost.cells())p.game().gridView().set(cell[0],cell[1],0);
                p.tick(TimedPlayer.Input.HD);
                org.junit.jupiter.api.Assertions.assertEquals(player==1 || level!=1,p.clearing(),"delay level "+level+" player "+player);
            }
            TimedMatch attacks=new TimedMatch(17,2,GameModel.Scheduler.NONE,0);
            for(int i=0;i<15000;i++)attacks.tick(null,null);
            org.junit.jupiter.api.Assertions.assertTrue(rules.requestObstacle(attacks,0));
            org.junit.jupiter.api.Assertions.assertEquals(level>=3,rules.requestObstacle(attacks,1),"AI attack level "+level);
        }
    }
    @Test void mouse() { PartyRulesSmoke.mouse(); }
}
