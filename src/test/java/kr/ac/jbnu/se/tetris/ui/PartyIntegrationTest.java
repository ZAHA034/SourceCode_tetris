package kr.ac.jbnu.se.tetris.ui;

import static org.junit.jupiter.api.Assertions.*;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import kr.ac.jbnu.se.tetris.ai.AiCatalog;
import kr.ac.jbnu.se.tetris.ai.BaselineScorer;
import kr.ac.jbnu.se.tetris.ai.Brain;
import kr.ac.jbnu.se.tetris.ai.Chooser;
import kr.ac.jbnu.se.tetris.core.GameModel;
import kr.ac.jbnu.se.tetris.settings.KeyAction;
import kr.ac.jbnu.se.tetris.settings.KeyBindings;
import kr.ac.jbnu.se.tetris.settings.SaveData;

class PartyIntegrationTest {
    static GameSession session(AiCatalog catalog, boolean versus) {
        String before=System.getProperty("tetris.party");
        System.setProperty("tetris.party","true");
        try {
            GameSession.Settings settings=versus
                ? GameSession.Settings.versus(new AiCatalog.Difficulty(1,"test","baseline",0,0,1000000,5,0,"",false),null)
                : GameSession.Settings.solo(0,GameModel.Scheduler.NONE);
            GameSession session=new GameSession(settings,catalog,17,s -> {});
            session.soundsTo(cues -> {});
            session.advance(null);
            return session;
        } finally {
            if(before==null) System.clearProperty("tetris.party"); else System.setProperty("tetris.party",before);
        }
    }
    static GamePanel panel(GameSession session) {
        GamePanel panel=new GamePanel(new GamePanel.Actions() {
            public void restart(boolean sameSeed) {}
            public void menu() {}
        });
        panel.setSession(session); panel.setSize(1280,720);
        return panel;
    }
    @Test void mouseClicksReachSimulationAndPauseDiscardsQueuedDrop() {
        try(AiCatalog catalog=AiCatalog.load(Path.of("missing-party-test"))) {
            GameSession session=session(catalog,false);
            try {
                GamePanel panel=panel(session);
                BattleGeo geo=panel.geoOf(0);
                panel.boardClick(geo.boardX()+1,geo.top()+1,false);
                for(int i=0;i<12;i++)session.advance(null);
                assertEquals(0,session.match.player(0).game().pieces());
                panel.boardClick(geo.boardX()+1,geo.top()+1,false);
                panel.onKey(java.awt.event.KeyEvent.VK_UP,true);
                for(int i=0;i<12;i++)session.advance(session.human.next(session.match.time()));
                panel.onKey(java.awt.event.KeyEvent.VK_UP,false);
                assertEquals(0,session.match.player(0).game().pieces(),"keyboard overrides queued mouse drop");
                panel.boardClick(geo.boardX()+1,geo.top()+1,false);
                session.autoPause();
                assertTrue(session.paused());
                session.togglePause();
                for(int i=0;i<12;i++)session.advance(null);
                assertEquals(0,session.match.player(0).game().pieces());
            } finally {session.stop();}
        }
    }
    @Test void abilityIsQueuedUntilGameTickAndBothSidesObeyCooldowns() throws Exception {
        try(AiCatalog catalog=AiCatalog.load(Path.of("missing-party-test"))) {
            GameSession session=session(catalog,true);
            try {
                while(session.match.time()<15000)session.match.tick(null,null);
                java.lang.reflect.Field win = GameSession.class.getDeclaredField("p1Win");
                win.setAccessible(true); win.setDouble(session,0.64);
                session.advance(null);
                assertEquals(0,session.party.cooldown(0,session.match.time()), "human never auto fires");
                boolean previousChange=session.party.changed();
                session.requestParty();
                assertEquals(previousChange,session.party.changed(),"UI must not mutate game");
                session.advance(null);
                assertTrue(session.party.changed());
                assertTrue(session.party.cooldown(0,session.match.time())>0);
                assertEquals(0,session.party.cooldown(1,session.match.time()),"beginner AI cannot attack");
                assertEquals(0.64,session.p1Win(),"special attack keeps win prediction visible");
                assertTrue(session.partyDetail().contains("전적 제외"));
            } finally {session.stop();}
        }
    }
    @Test void actualModelRefreshesOnObstacle() throws Exception {
        try(AiCatalog catalog=AiCatalog.load(Path.of("missing-party-test"));
            kr.ac.jbnu.se.tetris.ai.WinRate wr=kr.ac.jbnu.se.tetris.ai.WinRate.load(Path.of("models/winprob.onnx"),1)) {
            GameSession session=session(catalog,true);
            try {
                java.lang.reflect.Field field=GameSession.class.getDeclaredField("winRate");
                field.setAccessible(true); field.set(session,wr);
                while(session.match.time()<15000)session.match.tick(null,null);
                session.requestParty(); session.advance(null);
                assertTrue(Double.isFinite(session.p1Win()));
                assertEquals(wr.p1Win(session.match.player(0).game(),session.match.player(1).game(),session.match.time()),session.p1Win(),1e-12);

            } finally {session.stop();}
        }
    }
    @Test void draggingMovesWithoutLockAndReleaseStopsMovement() {
        try(AiCatalog catalog=AiCatalog.load(Path.of("missing-party-test"))) {
            GameSession session=session(catalog,false);
            try {
                GamePanel panel=panel(session); BattleGeo geo=panel.geoOf(0);
                int x=geo.boardX()+5*geo.c(), y=geo.top()+10;
                panel.dispatchEvent(new java.awt.event.MouseEvent(panel,java.awt.event.MouseEvent.MOUSE_PRESSED,0,0,x,y,1,false,1));
                for(int i=0;i<12;i++)session.advance(null);
                assertEquals(0,session.match.player(0).game().pieces());
                panel.dispatchEvent(new java.awt.event.MouseEvent(panel,java.awt.event.MouseEvent.MOUSE_DRAGGED,0,java.awt.event.InputEvent.BUTTON1_DOWN_MASK,geo.boardX()+1,y,0,false,0));
                for(int i=0;i<12;i++)session.advance(null);
                int left=java.util.Arrays.stream(session.match.player(0).piece().cells()).mapToInt(c->c[1]).min().orElseThrow();
                assertEquals(0,left);
                assertEquals(0,session.match.player(0).game().pieces());
                panel.dispatchEvent(new java.awt.event.MouseEvent(panel,java.awt.event.MouseEvent.MOUSE_RELEASED,0,0,geo.boardX()+1,y,1,false,1));
                for(int i=0;i<12;i++)session.advance(null);
                assertEquals(0,session.match.player(0).game().pieces());
            } finally {session.stop();}
        }
    }
    @Test void warningAndCooldownHudRenderAtCommonSizesAndKeysAreBindable() {
        assertEquals(null,KeyBindings.defaults().actionOf(java.awt.event.KeyEvent.VK_V));
        try(AiCatalog catalog=AiCatalog.load(Path.of("missing-party-test"))) {
            GameSession session=session(catalog,true);
            try {
                while(session.match.time()<30000)session.match.tick(null,null);
                session.requestParty();session.advance(null);
                GamePanel panel=panel(session);
                for(int[] size:new int[][]{{960,540},{1280,720},{1920,1080}}) {
                    panel.setSize(size[0],size[1]);
                    BufferedImage image=new BufferedImage(size[0],size[1],BufferedImage.TYPE_INT_RGB);
                    Graphics2D g=image.createGraphics();
                    try {assertDoesNotThrow(() -> panel.printAll(g));} finally {g.dispose();}
                }
            } finally {session.stop();}
        }
    }

    /**
     * 되돌이 시험: 특수 규칙이 판을 바꾸면 전적에 남지 않으므로 결과 카드도 "기록 안 함" 이어야 한다.
     * 예전에는 GameSession.recordPlay 만 partyAltered 를 보고 결과 카드의 판정에는 빠져 있어서,
     * 저장은 안 되는데 카드는 아무 말도 하지 않았다. 기준 AI 가 아닌 판으로 세워야 판정이 공허하지 않다.
     */
    @Test void partyAlteredGameIsShownAsUnrecorded() {
        String before=System.getProperty("tetris.party");
        System.setProperty("tetris.party","true");
        try(AiCatalog catalog=AiCatalog.load(Path.of("missing-party-test"))) {
            AiCatalog.Choice model=new AiCatalog.Choice(
                new Brain(new BaselineScorer(),0,null,Chooser.rng(17L,2)),"시험",null); // fallback 없음 = 기준 AI 아님
            BattleScreens.Rig r=new BattleScreens.Rig(
                GameSession.Settings.versus(catalog.difficulties().get(0),catalog.personas().get(0)),
                catalog,17L,SaveData.inMemory(),model);
            try {
                while(r.s.match.time()<15000)r.s.match.tick(null,null);
                r.sync();
                assertFalse(r.s.unrecorded(),"기준 AI 가 아닌 판은 전적에 남는다");
                r.s.requestParty();
                r.step();
                assertTrue(r.s.party.changed(),"특수 규칙이 판을 바꿨다");
                assertTrue(r.s.unrecorded(),"특수 규칙이 발동한 판은 결과 카드가 '기록 안 함' 을 표시해야 한다");
            } finally {r.s.stop();}
        } finally {
            if(before==null)System.clearProperty("tetris.party"); else System.setProperty("tetris.party",before);
        }
    }
}
