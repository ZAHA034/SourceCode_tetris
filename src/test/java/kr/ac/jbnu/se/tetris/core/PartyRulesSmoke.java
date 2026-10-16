package kr.ac.jbnu.se.tetris.core;

import kr.ac.jbnu.se.tetris.core.TimedPlayer.Input;

/** Dependency-free behavioral checks, also invoked by the JUnit suite. */
public final class PartyRulesSmoke {
    private static void check(boolean ok, String message) { if (!ok) throw new AssertionError(message); }
    private static TimedPlayer player(int id) { return new TimedPlayer(new GameModel(17,id,GameModel.Scheduler.NONE),0); }
    private static void advance(TimedMatch m, int ms) { for (int i=0;i<ms;i++) m.tick(null,null); }
    public static void main(String[] args) {
        obstacles(); delayedClear(); mouse();
        System.out.println("PASS: obstacles, deferred clear, mouse paths");
    }


    static void obstacles() {
        TimedPlayer a=player(1);
        check(PartyRules.obstruct(a,4),"obstacle created");
        check(a.game().cell(23,4)==8 && a.game().pendingLines()==0,"independent of garbage queue");
        for(int c=0;c<10;c++) a.game().gridView().set(23,c,c==4?0:8);
        check(PartyRules.obstruct(a,4) && a.game().cell(23,4)==0,"no manufactured full line");
        a.game().gridView().set(9,0,8);
        check(!PartyRules.obstruct(a,0),"no obstacle on dangerous board");
        TimedMatch match=new TimedMatch(17,2,GameModel.Scheduler.NONE,0);
        PartyRules rules=new PartyRules();
        advance(match,15000);
        check(rules.requestObstacle(match,0) && rules.requestObstacle(match,1),"both players can attack");
        check(!rules.requestObstacle(match,0) && !rules.requestObstacle(match,1),"cooldown enforced equally");
    }
    static void delayedClear() {
        long seed=0;
        while(new GameModel(seed,1,GameModel.Scheduler.NONE).current()!=PieceType.I) seed++;
        TimedPlayer a=new TimedPlayer(new GameModel(seed,1,GameModel.Scheduler.NONE),0);
        PieceState ghost=a.ghost();
        for(int c=0;c<10;c++) a.game().gridView().set(23,c,8);
        for(int[] cell:ghost.cells()) a.game().gridView().set(cell[0],cell[1],0);
        a.setClearDelay(800);
        check(a.tick(Input.HD)==null && a.clearing(),"clear starts waiting");
        check(a.game().pieces()==0 && a.game().linesTotal()==0,"no early score/spawn");
        check(!PartyRules.obstruct(a,0),"pending placement protected");
        a.setClearDelay(0); // event may expire while a line is already waiting
        for(int i=0;i<799;i++) check(a.tick(Input.H)==null,"ignore input during waiting");
        GameModel.LockResult result=a.tick(null);
        check(result!=null && result.lines()==1 && !a.clearing(),"resolves exactly at 800ms");
        check(a.tick(null)==null && a.game().pieces()==1,"no double resolve");
    }
    static void mouse() {
        TimedPlayer a=player(1);
        MousePlacement mouse=new MousePlacement();
        check(mouse.plan(a,0,false),"left-edge plan");
        for(int i=0;i<12;i++) a.tick(mouse.next(a,null));
        check(a.game().pieces()==0,"mouse moves without hard drop");
        a=player(1);
        check(!mouse.plan(a,9,false),"out-of-board width rejected");
        check(mouse.next(a,null)==null,"rejected path has no partial moves");
        check(mouse.plan(a,0,false),"plan before keyboard override");
        check(mouse.next(a,Input.CW)==Input.CW && mouse.next(a,null)==null,"keyboard cancels mouse plan");
        check(mouse.plan(a,0,false),"plan before new spawn");
        a.tick(Input.H);
        check(mouse.next(a,null)==null,"hold cancels old plan");
        a=player(1);
        check(mouse.plan(a,0,false),"plan before obstruction");
        PieceState next=Movement.apply(a.game().grid(),a.piece(),Op.L);
        int[] blocked=null;
        for(int[] cell:next.cells()) {
            boolean active=false;
            for(int[] own:a.piece().cells()) if(cell[0]==own[0] && cell[1]==own[1]) active=true;
            if(!active) { blocked=cell; break; }
        }
        a.game().gridView().set(blocked[0],blocked[1],8);
        check(mouse.next(a,null)==null && mouse.next(a,null)==null,"new obstruction cancels drop");
    }
}
