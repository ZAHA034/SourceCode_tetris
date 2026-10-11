package kr.ac.jbnu.se.tetris.ui;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Graphics2D;
import java.awt.event.KeyEvent;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.UnaryOperator;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import kr.ac.jbnu.se.tetris.ai.AiCatalog;
import kr.ac.jbnu.se.tetris.ai.AiController;
import kr.ac.jbnu.se.tetris.ai.BaselineScorer;
import kr.ac.jbnu.se.tetris.ai.Brain;
import kr.ac.jbnu.se.tetris.ai.Chooser;
import kr.ac.jbnu.se.tetris.ai.Opponent;
import kr.ac.jbnu.se.tetris.audio.Cue;
import kr.ac.jbnu.se.tetris.core.GameModel;
import kr.ac.jbnu.se.tetris.core.Grid;
import kr.ac.jbnu.se.tetris.core.TimedPlayer.Input;
import kr.ac.jbnu.se.tetris.settings.KeyAction;
import kr.ac.jbnu.se.tetris.settings.SaveData;
import kr.ac.jbnu.se.tetris.settings.UserSettings;

/**
 * 대전 화면을 창 없이 그려 본다 (GAME.md 7장, runs/quality/SPEC.md V2·V4~V12).
 * <ul>
 * <li>사람 대 AI 와 혼자 연습의 모든 상태(카운트다운, 판 도중의 효과, K.O., 결과 카드, 일시정지, 기권 확인, 오류)가 설정마다
 * 예외 없이 그려진다.</li>
 * <li>같은 판이면 같은 그림이다(효과는 상태 없는 난수와 판의 시계로만 계산한다).</li>
 * <li>설정을 따른다: 효과를 끄면 줄 지우기 순간이 달라지지만 효과가 끝난 뒤의 그림은 같다(효과는 판을 바꾸지 않는다), AI
 * 보드는 흔들리지 않고 사람 보드는 흔들린다, 번쩍임 줄이기는 K.O. 의 흰 번쩍임을 뺀다, 고스트·색약 색상은 그림을 바꾼다.</li>
 * <li>결과 카드: K.O. 를 보이는 동안은 키를 받지 않고, 이동 키로 고르고 다시 하기 키로 정한다(같은 판 다시 포함). 마우스로도
 * 고른다. 소리: 일시정지·계속, 카운트다운, 기권 확인, 떠날 때 앞 판 소리 끄기, 위험할 때의 심장 소리(설정을 따른다).</li>
 * <li>사람 대 AI 를 멈추면 보드를 가리는 것, 키가 판의 키 묶음을 따르는 것, 카운트다운 동안 누르고 있던 이동이 GO 와 함께
 * 넘어가는 것.</li>
 * </ul>
 * 배치는 사람이 그림으로 확인한다({@code gradlew screenshot}).
 */
class GamePanelTest {

	@BeforeAll
	static void headless() {
		System.setProperty("java.awt.headless", "true");
	}

	private static BufferedImage paint(GamePanel panel) {
		return paint(panel, 1280, 720);
	}

	private static BufferedImage paint(GamePanel panel, int w, int h) {
		panel.setSize(w, h);
		BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = img.createGraphics();
		panel.printAll(g);
		g.dispose();
		return img;
	}

	private static int[] pixels(BufferedImage img) {
		return img.getRGB(0, 0, img.getWidth(), img.getHeight(), null, 0, img.getWidth());
	}

	/** 보드 카드 둘레(테두리 바깥 4 화소까지)의 화소. */
	private static int[] boardPixels(BufferedImage img, BattleGeo geo) {
		int pad = (int) Math.ceil(geo.pad()) + 4;
		int x = geo.boardX() - pad;
		int y = geo.top() - pad;
		return img.getRGB(x, y, geo.boardW() + 2 * pad, geo.boardH() + 2 * pad, null, 0, geo.boardW() + 2 * pad);
	}

	/** 패널이 부른 일을 적는다. */
	private static final class Calls implements GamePanel.Actions {
		final List<String> calls = new ArrayList<>();

		@Override
		public void restart(boolean sameSeed) {
			calls.add(sameSeed ? "same" : "restart");
		}

		@Override
		public void menu() {
			calls.add("menu");
		}
	}

	/** 화면이 낸 소리를 적는다 ("stop" 은 stopAll). */
	private static final class Heard implements BattleSounds {
		final List<String> heard = new ArrayList<>();

		@Override
		public void play(Cue cue) {
			if (cue != null) {
				heard.add(cue.sfx().name());
			}
		}

		@Override
		public void stopAll() {
			heard.add("stop");
		}
	}

	/** 모델 없는 카탈로그 (기준 AI, 승률 막대 없음): 시험이 모델 파일과 상관없이 빠르다. */
	private static AiCatalog noModels() {
		return AiCatalog.load(Path.of("no-models-here"));
	}

	private static SaveData save(UnaryOperator<UserSettings> change) {
		SaveData s = SaveData.inMemory();
		s.updateSettings(change);
		return s;
	}

	/** 사람 자리를 대신 두는 기준 AI. */
	private static AiController pilot(GameSession s, long seed) {
		return new AiController(s.match.player(0),
				() -> s.match.size() == 2 ? Opponent.of(s.match.player(1).game()) : Opponent.NONE,
				new Brain(new BaselineScorer(), 0, null, Chooser.rng(seed, 1)), 200, 10);
	}

	private static int maxHeight(GameModel g) {
		for (int r = 0; r < Grid.HEIGHT; r++) {
			for (int c = 0; c < Grid.WIDTH; c++) {
				if (g.cell(r, c) != Grid.EMPTY) {
					return Grid.HEIGHT - r;
				}
			}
		}
		return 0;
	}

	// ------------------------------------------------------------------ 모든 상태를 그린다

	@Test
	void paintsVersusFromStartToResultAndTheOverlays() {
		AiCatalog catalog = noModels();
		GameSession s = new GameSession(GameSession.Settings.versus(catalog.difficulties().get(3), catalog.personas().get(0),
				130), catalog, 4L, x -> {
				});
		GamePanel panel = new GamePanel(new Calls());
		panel.setSession(s);
		BufferedImage start = paint(panel);
		AiController me = pilot(s, 4L);
		while (s.match.time() < 7_000) {
			s.advance(me.poll());
		}
		BufferedImage mid = paint(panel);
		assertNotEquals(start.getRGB(640, 360), 0, "그림이 그려졌다");
		s.togglePause();
		paint(panel);
		s.togglePause();
		while (!s.over() && s.match.time() < 600_000) {
			s.advance(null); // 사람이 손을 놓으면 언젠가 진다
		}
		assertTrue(s.over());
		paint(panel); // K.O. 또는 결과 카드
		s.fail(new IllegalStateException("시험용"));
		paint(panel); // 오류 카드
		assertTrue(mid.getWidth() == 1280);

		GameSession forfeited = new GameSession(GameSession.Settings.versus(catalog.difficulties().get(1),
				catalog.personas().get(0)), catalog, 5L, x -> {
				});
		panel.setSession(forfeited);
		AiController p = pilot(forfeited, 5L);
		while (forfeited.match.time() < 3_000) {
			forfeited.advance(p.poll());
		}
		forfeited.forfeit();
		paint(panel); // 기권 결과 카드는 바로 뜬다
		assertTrue(forfeited.forfeited());
		assertNotNull(panel.choiceBounds(BattleResult.SAME), "기권한 판의 결과 카드와 단추");
	}

	@Test
	void paintsEveryMomentWithEverySettingWithoutErrors() {
		AiCatalog catalog = noModels();
		List<UnaryOperator<UserSettings>> settings = List.of(u -> u, u -> u.withEffects(UserSettings.EFFECTS_HIGH),
				u -> u.withEffects(UserSettings.EFFECTS_OFF), u -> u.withColorBlind(true).withPatterns(true).withGhost(false),
				u -> u.withCalmFlash(true).withShake(false).withEffects(UserSettings.EFFECTS_LOW));
		int frames = 0;
		for (UnaryOperator<UserSettings> change : settings) {
			for (GameSession.Settings st : List.of(GameSession.Settings.versus(catalog.difficulties().get(2),
					catalog.personas().get(0)), GameSession.Settings.solo(3000, GameModel.Scheduler.S_MIX))) {
				BattleScreens.Rig r = new BattleScreens.Rig(st, catalog, 31L, save(change), null);
				while (!r.s.over() && r.s.match.time() < 20_000) { // 여러 효과의 여러 순간
					r.step();
					if (r.s.match.time() % 97 == 0) {
						paint(r.panel, 640, 360);
						frames++;
					}
				}
				paint(r.panel, 1920, 1080);
				r.hand = () -> null; // 손을 놓으면 언젠가 진다: K.O. 와 결과 카드
				r.runToEnd(20 * 60_000);
				assertTrue(r.s.over());
				for (long ms = 0; ms <= 2_600; ms += 130) {
					r.afterOver(ms);
					paint(r.panel, 640, 360);
					frames++;
				}
				paint(r.panel, 1920, 1080);
			}
		}
		assertTrue(frames > 500, "그린 프레임 " + frames);
	}

	@Test
	void countdownGoPauseAndToastAreDrawnFromTheClock() throws Exception {
		AiCatalog catalog = noModels();
		BattleScreens.Rig r = new BattleScreens.Rig(GameSession.Settings.versus(catalog.difficulties().get(1),
				catalog.personas().get(0)), catalog, 8L, SaveData.inMemory(), null);
		Heard heard = new Heard();
		GamePanel panel = new GamePanel(new Calls(), heard);
		panel.setSession(r.s);
		r.clock.set(0);
		r.s.start();
		try {
			BufferedImage[] counts = new BufferedImage[3];
			for (int k = 0; k < 3; k++) {
				r.clock.set((150 + 1000L * k) * 1_000_000L);
				counts[k] = paint(panel, 960, 540);
			}
			assertNotEquals(pixels(counts[0]), pixels(counts[1]), "3 과 2 는 다르게 그린다");
			r.clock.set(3_100 * 1_000_000L);
			long until = System.nanoTime() + 10_000_000_000L;
			while (r.s.time() < 100 && System.nanoTime() < until) {
				Thread.sleep(2);
			}
			paint(panel, 960, 540); // GO!
			assertEquals(List.of("COUNTDOWN", "COUNTDOWN", "COUNTDOWN", "GO"), heard.heard, "3·2·1 은 삑, 0 이 되면 GO");
		} finally {
			r.s.stop();
		}
		// 멈춤: 카드가 200ms 동안 나타난다 (처음 그림과 다 나타난 그림이 다르다)
		heard.heard.clear();
		panel.onKey(KeyEvent.VK_P, true);
		panel.onKey(KeyEvent.VK_P, false);
		assertTrue(r.s.paused());
		BufferedImage just = paint(panel, 960, 540);
		r.later(300);
		BufferedImage shown = paint(panel, 960, 540);
		assertNotEquals(pixels(just), pixels(shown), "일시정지 카드가 나타난다");
		panel.onKey(KeyEvent.VK_P, true);
		panel.onKey(KeyEvent.VK_P, false);
		assertEquals(List.of("PAUSE", "RESUME"), heard.heard);
		// 기권 확인: 알림이 아래에서 올라온다
		heard.heard.clear();
		r.later(3_000);
		panel.onKey(KeyEvent.VK_ESCAPE, true);
		panel.onKey(KeyEvent.VK_ESCAPE, false);
		assertEquals(List.of("DENY"), heard.heard, "첫 Esc 는 기권 확인");
		BufferedImage toast0 = paint(panel, 960, 540);
		r.later(250);
		BufferedImage toast = paint(panel, 960, 540);
		assertNotEquals(pixels(toast0), pixels(toast), "기권 확인 알림이 올라온다");
	}

	// ------------------------------------------------------------------ 같은 판이면 같은 그림

	@Test
	void theSameMatchGivesIdenticalFrames() {
		AiCatalog catalog = noModels();
		GameSession.Settings st = GameSession.Settings.versus(catalog.difficulties().get(2), catalog.personas().get(0));
		UnaryOperator<UserSettings> strong = u -> u.withEffects(UserSettings.EFFECTS_HIGH);
		BattleScreens.Rig a = new BattleScreens.Rig(st, catalog, 77L, save(strong), null);
		BattleScreens.Rig b = new BattleScreens.Rig(st, catalog, 77L, save(strong), null);
		int compared = 0;
		boolean effects = false;
		while (!a.s.over() && a.s.match.time() < 40_000) {
			a.step();
			b.step();
			GameSession.ClearFx last = lastClear(a.s, 0);
			boolean fx = last != null && a.s.match.time() - last.at() == 40; // 줄 지우기 효과가 한창인 순간
			if (fx || a.s.match.time() % 997 == 0) {
				assertArrayEquals(pixels(paint(a.panel, 960, 540)), pixels(paint(b.panel, 960, 540)),
						"판 시각 " + a.s.match.time() + "ms 의 그림");
				compared++;
				effects |= fx;
			}
		}
		assertTrue(effects, "효과가 보이는 순간도 비교했다");
		a.hand = () -> null;
		b.hand = () -> null;
		a.runToEnd(20 * 60_000);
		b.runToEnd(20 * 60_000);
		for (long ms : new long[] { 100, 400, 760, 1_400, 2_600 }) { // K.O. 와 결과 카드
			a.afterOver(ms);
			b.afterOver(ms);
			assertArrayEquals(pixels(paint(a.panel, 960, 540)), pixels(paint(b.panel, 960, 540)), "끝난 뒤 " + ms + "ms");
			compared++;
		}
		BufferedImage once = paint(a.panel, 960, 540);
		assertArrayEquals(pixels(once), pixels(paint(a.panel, 960, 540)), "같은 순간을 두 번 그려도 같다");
		assertTrue(compared > 40, "비교한 그림 " + compared);
	}

	private static GameSession.ClearFx lastClear(GameSession s, int i) {
		List<GameSession.ClearFx> c = s.clearFx(i);
		return c.isEmpty() ? null : c.get(c.size() - 1);
	}

	// ------------------------------------------------------------------ 설정을 따른다

	/** 효과가 살아 있지 않은 순간: 지우기 0.7초, 고정 0.3초, 방해 줄 오름·받음·상쇄 0.4초가 지났다. */
	private static boolean quiet(GameSession s) {
		long now = s.match.time();
		for (int i = 0; i < s.match.size(); i++) {
			GameSession.ClearFx c = lastClear(s, i);
			List<GameSession.LockFx> l = s.lockFx(i);
			List<GameSession.ReceiveFx> rc = s.receiveFx(i);
			List<GameSession.CancelFx> cn = s.cancelFx(i);
			if (c != null && now - c.at() < 700 || !l.isEmpty() && now - l.get(l.size() - 1).at() < 300
					|| now - s.tallies[i].risenAt < 400 || !rc.isEmpty() && now - rc.get(rc.size() - 1).at() < 400
					|| !cn.isEmpty() && now - cn.get(cn.size() - 1).at() < 400) {
				return false;
			}
		}
		return true;
	}

	@Test
	void effectsChangeOnlyTheMomentsAfterAnEvent() {
		AiCatalog catalog = noModels();
		GameSession.Settings st = GameSession.Settings.solo(3000, GameModel.Scheduler.S_MIX);
		BattleScreens.Rig high = new BattleScreens.Rig(st, catalog, 5L, save(u -> u.withEffects(UserSettings.EFFECTS_HIGH)),
				null);
		BattleScreens.Rig off = new BattleScreens.Rig(st, catalog, 5L, save(u -> u.withEffects(UserSettings.EFFECTS_OFF)),
				null);
		int differ = 0;
		int same = 0;
		while (!high.s.over() && high.s.match.time() < 90_000 && (differ < 3 || same < 5)) {
			high.step();
			off.step();
			GameSession.ClearFx c = lastClear(high.s, 0);
			if (c != null && high.s.match.time() - c.at() == 40) {
				assertFalse(java.util.Arrays.equals(pixels(paint(high.panel, 960, 540)), pixels(paint(off.panel, 960, 540))),
						"줄을 지운 뒤 40ms: 효과가 보인다");
				differ++;
			} else if (high.s.match.time() % 50 == 0 && quiet(high.s)) {
				assertArrayEquals(pixels(paint(high.panel, 960, 540)), pixels(paint(off.panel, 960, 540)),
						"효과가 끝난 뒤의 그림은 같다 (판 시각 " + high.s.match.time() + "ms)");
				same++;
			}
		}
		assertTrue(differ >= 3 && same >= 5, "다른 순간 " + differ + ", 같은 순간 " + same);
	}

	@Test
	void onlyTheHumanBoardShakesAndCalmFlashDropsTheKoFlash() {
		AiCatalog catalog = noModels();
		GameSession.Settings st = GameSession.Settings.versus(catalog.difficulties().get(2), catalog.personas().get(0));
		UnaryOperator<UserSettings> base = u -> u.withEffects(UserSettings.EFFECTS_HIGH);
		BattleScreens.Rig shake = new BattleScreens.Rig(st, catalog, 41L, save(u -> base.apply(u).withShake(true)), null);
		BattleScreens.Rig still = new BattleScreens.Rig(st, catalog, 41L, save(u -> base.apply(u).withShake(false)), null);
		BattleScreens.Rig calm = new BattleScreens.Rig(st, catalog, 41L,
				save(u -> base.apply(u).withShake(false).withCalmFlash(true)), null);
		for (BattleScreens.Rig r : List.of(shake, still, calm)) {
			r.hand = () -> null; // 사람은 손을 놓고 진다
		}
		while (!shake.s.over()) {
			shake.step();
			still.step();
			calm.step();
			if (shake.s.match.time() % 251 == 0) { // AI 보드는 언제나 같다 (흔들지도 튀지도 않는다)
				BufferedImage a = paint(shake.panel, 960, 540);
				BufferedImage b = paint(still.panel, 960, 540);
				assertArrayEquals(boardPixels(a, shake.panel.geoOf(1)), boardPixels(b, still.panel.geoOf(1)),
						"AI 보드, 판 시각 " + shake.s.match.time());
			}
		}
		calm.runToEnd(1);
		still.runToEnd(1);
		shake.runToEnd(1);
		assertEquals(kr.ac.jbnu.se.tetris.core.TimedMatch.Result.P2, shake.s.result());
		shake.afterOver(60);
		still.afterOver(60);
		BattleGeo me = shake.panel.geoOf(0);
		assertFalse(java.util.Arrays.equals(boardPixels(paint(shake.panel, 960, 540), me),
				boardPixels(paint(still.panel, 960, 540), me)), "K.O. 충격으로 사람 보드가 흔들린다");
		still.afterOver(740);
		calm.afterOver(740);
		double flash = brightness(paint(still.panel, 960, 540), me);
		double quiet = brightness(paint(calm.panel, 960, 540), me);
		assertTrue(flash > quiet + 10, "K.O. 의 흰 번쩍임: " + flash + " / 번쩍임 줄이기 " + quiet);
	}

	/** 보드 안 화소의 평균 밝기 (0~255). */
	private static double brightness(BufferedImage img, BattleGeo geo) {
		long sum = 0;
		int n = 0;
		for (int y = geo.top(); y < geo.top() + geo.boardH(); y += 2) {
			for (int x = geo.boardX(); x < geo.boardX() + geo.boardW(); x += 2) {
				int rgb = img.getRGB(x, y);
				sum += (299 * ((rgb >> 16) & 255) + 587 * ((rgb >> 8) & 255) + 114 * (rgb & 255)) / 1000;
				n++;
			}
		}
		return sum / (double) n;
	}

	@Test
	void ghostColourBlindAndPatternsChangeTheBoard() {
		AiCatalog catalog = noModels();
		GameSession.Settings st = GameSession.Settings.solo(2000, GameModel.Scheduler.NONE);
		BattleScreens.Rig plain = new BattleScreens.Rig(st, catalog, 12L, SaveData.inMemory(), null);
		BattleScreens.Rig noGhost = new BattleScreens.Rig(st, catalog, 12L, save(u -> u.withGhost(false)), null);
		BattleScreens.Rig cb = new BattleScreens.Rig(st, catalog, 12L, save(u -> u.withColorBlind(true).withPatterns(true)),
				null);
		for (BattleScreens.Rig r : List.of(plain, noGhost, cb)) {
			r.runTo(15_000);
		}
		BufferedImage first = paint(plain.panel); // 크기를 정한 뒤에 자리를 묻는다
		BattleGeo geo = plain.panel.geoOf(0);
		int[] a = boardPixels(first, geo);
		assertFalse(java.util.Arrays.equals(a, boardPixels(paint(noGhost.panel), geo)), "고스트를 끄면 그리지 않는다");
		assertFalse(java.util.Arrays.equals(a, boardPixels(paint(cb.panel), geo)), "색약 색상·무늬");
	}

	// ------------------------------------------------------------------ 결과 카드, 키, 마우스, 소리

	@Test
	void resultCardWaitsForTheKoThenChoosesWithMoveKeysEnterAndTheMouse() {
		AiCatalog catalog = noModels();
		BattleScreens.Rig r = new BattleScreens.Rig(GameSession.Settings.versus(catalog.difficulties().get(1),
				catalog.personas().get(0)), catalog, 19L, SaveData.inMemory(), null);
		r.hand = () -> null;
		r.runToEnd(20 * 60_000);
		assertTrue(r.s.over());
		Calls calls = new Calls();
		Heard heard = new Heard();
		GamePanel panel = new GamePanel(calls, heard);
		panel.setSession(r.s);
		r.afterOver(500); // K.O. 를 보이는 중: 결과 카드도 키도 아직
		paint(panel, 1280, 720);
		assertNull(panel.choiceBounds(BattleResult.RETRY), "결과 카드는 1초 뒤에");
		panel.onKey(KeyEvent.VK_ENTER, true);
		panel.onKey(KeyEvent.VK_ENTER, false);
		assertEquals(List.of(), calls.calls, "판 끝에 누르던 키로 넘어가지 않는다");

		r.afterOver(1_200);
		paint(panel, 1280, 720);
		assertEquals(BattleResult.RETRY, panel.choice(), "처음에는 다시 하기");
		panel.onKey(KeyEvent.VK_RIGHT, true);
		panel.onKey(KeyEvent.VK_RIGHT, false);
		assertEquals(BattleResult.SAME, panel.choice());
		panel.onKey(KeyEvent.VK_RIGHT, true);
		panel.onKey(KeyEvent.VK_RIGHT, false);
		panel.onKey(KeyEvent.VK_RIGHT, true); // 끝: 움직이지 않는다
		panel.onKey(KeyEvent.VK_RIGHT, false);
		assertEquals(BattleResult.MENU, panel.choice());
		panel.onKey(KeyEvent.VK_LEFT, true);
		panel.onKey(KeyEvent.VK_LEFT, false);
		assertEquals(List.of("MENU_MOVE", "MENU_MOVE", "DENY", "MENU_MOVE"), heard.heard);
		heard.heard.clear();
		panel.onKey(KeyEvent.VK_ENTER, true); // 고른 단추: 같은 판 다시
		panel.onKey(KeyEvent.VK_ENTER, false);
		assertEquals(List.of("same"), calls.calls);
		assertEquals(List.of("stop", "MENU_SELECT"), heard.heard, "앞 판의 소리를 끄고 떠난다");

		panel.setSession(r.s); // 고르기가 다시 다시 하기로
		paint(panel, 1280, 720);
		Rectangle2D menu = panel.choiceBounds(BattleResult.MENU);
		assertNotNull(menu);
		panel.hover((int) menu.getCenterX(), (int) menu.getCenterY());
		assertEquals(BattleResult.MENU, panel.choice(), "마우스를 올리면 고른다");
		panel.click((int) menu.getCenterX(), (int) menu.getCenterY());
		panel.onKey(KeyEvent.VK_ESCAPE, true); // 메뉴 키는 언제나 메뉴로
		assertEquals(List.of("same", "menu", "menu"), calls.calls);
	}

	@Test
	void heartbeatFollowsTheSetting() {
		AiCatalog catalog = noModels();
		GameSession.Settings st = GameSession.Settings.versus(catalog.difficulties().get(3), catalog.personas().get(0));
		for (boolean on : new boolean[] { true, false }) {
			BattleScreens.Rig r = new BattleScreens.Rig(st, catalog, 23L, save(u -> u.withHeartbeat(on)), null);
			r.hand = () -> null;
			Heard heard = new Heard();
			GamePanel panel = new GamePanel(new Calls(), heard);
			panel.setSession(r.s);
			boolean danger = false;
			while (!r.s.over() && !danger) {
				r.step();
				GameModel g = r.s.match.player(0).game();
				danger = maxHeight(g) + Math.min(g.pendingLines(), 8) >= 15;
			}
			assertTrue(danger, "사람이 손을 놓으면 위험해진다");
			paint(panel, 640, 360);
			assertEquals(on, heard.heard.contains("DANGER"), "심장 소리 설정 " + on + ": " + heard.heard);
		}
	}

	// ------------------------------------------------------------------ 일시정지와 키 (예전부터)

	/** 그림의 한 영역에서 가장 밝은 화소의 밝기(0~255). */
	private static int brightest(BufferedImage img, int x0, int y0, int x1, int y1) {
		int max = 0;
		for (int y = y0; y < y1; y++) {
			for (int x = x0; x < x1; x++) {
				int rgb = img.getRGB(x, y);
				int luma = (299 * ((rgb >> 16) & 255) + 587 * ((rgb >> 8) & 255) + 114 * (rgb & 255)) / 1000;
				max = Math.max(max, luma);
			}
		}
		return max;
	}

	@Test
	void pausingABattleHidesBothBoardsButPracticeKeepsThemVisible() {
		AiCatalog catalog = noModels();
		GamePanel panel = new GamePanel(new Calls());
		// 사람 자리는 기준 AI 가 대신 둔다(보드에 블록이 쌓이게)
		GameSession v = new GameSession(GameSession.Settings.versus(catalog.difficulties().get(2), catalog.personas().get(0)),
				catalog, 12L, x -> {
				});
		AiController me = pilot(v, 12L);
		while (v.match.time() < 25_000 && !v.over()) {
			v.advance(me.poll());
		}
		panel.setSession(v);
		// 1280×720 에서 P1 보드의 아래쪽 (일시정지 카드와 겹치지 않는 곳)
		int playing = brightest(paint(panel), 245, 420, 475, 630);
		v.togglePause();
		int paused = brightest(paint(panel), 245, 420, 475, 630);
		assertTrue(playing > 120, "보드에 블록이 보인다: " + playing);
		assertTrue(paused < 40, "멈춘 대전은 보드를 가린다: " + paused);

		GameSession solo = new GameSession(GameSession.Settings.solo(2000, GameModel.Scheduler.S_MIX), catalog, 12L,
				x -> {
				});
		AiController bot = pilot(solo, 12L);
		while (solo.match.time() < 25_000 && !solo.over()) {
			solo.advance(bot.poll());
		}
		panel.setSession(solo);
		// 1280×720 에서 가운데 보드의 아래쪽 (일시정지 카드 아래)
		int practicing = brightest(paint(panel), 535, 430, 765, 630);
		solo.togglePause();
		int visible = brightest(paint(panel), 535, 430, 765, 630);
		assertTrue(practicing > 120, "보드에 블록이 보인다: " + practicing);
		assertTrue(visible > 60, "혼자 연습은 멈춰도 보드가 보인다: " + visible);
	}

	@Test
	void keysFollowTheBindingsAndMovesHeldThroughTheCountdownStartAtGo() {
		AiCatalog catalog = noModels();
		SaveData save = SaveData.inMemory();
		save.updateSettings(u -> u.withKeys(u.keys().assign(KeyAction.HARD_DROP, 0, KeyEvent.VK_A)));
		AtomicLong now = new AtomicLong();
		GameSession.Settings st = GameSession.Settings.versus(catalog.difficulties().get(0), catalog.personas().get(0));
		GameSession s = new GameSession(st, 9L, save, x -> {
		}, new AiCatalog.Choice[] { null, catalog.choose(catalog.difficulties().get(0), catalog.personas().get(0), 9L, 2) },
				null, now::get);
		Calls calls = new Calls();
		GamePanel panel = new GamePanel(calls);
		panel.setSession(s);
		s.start(); // 시계가 0 에 서 있다: 카운트다운 3초가 끝나기 전에는 판이 가지 않는다
		try {
			assertEquals(3, s.countdown());
			panel.onKey(KeyEvent.VK_LEFT, true); // 카운트다운 중에 ← 를 누르고 있다
			panel.onKey(KeyEvent.VK_UP, true);
			panel.onKey(KeyEvent.VK_UP, false);
			panel.handOff();
			assertNull(s.human.next(0), "카운트다운 동안 누른 조작은 버린다");
			now.set(GameSession.COUNTDOWN_MS * 1_000_000L); // 카운트다운이 막 끝났다 (판은 아직 0ms)
			assertEquals(0, s.countdown());
			panel.handOff(); // 블록 조작을 다시 받기 시작하는 순간: 누르고 있던 ← 를 넘긴다
			assertEquals(Input.L, s.human.next(0), "GO 와 함께 한 칸");
			assertNull(s.human.next(1), "회전은 넘기지 않는다");
			assertEquals(Input.L, s.human.next(170), "DAS 가 시작됐다");
			panel.onKey(KeyEvent.VK_LEFT, false);
			panel.onKey(KeyEvent.VK_A, true); // 바꾼 하드드롭 키
			assertEquals(Input.HD, s.human.next(171));
			panel.onKey(KeyEvent.VK_A, false);
			panel.onKey(KeyEvent.VK_SPACE, true); // 원래 키는 이제 아무것도 아니다
			assertNull(s.human.next(172));
			panel.onKey(KeyEvent.VK_SPACE, false);

			panel.onKey(KeyEvent.VK_P, true);
			assertTrue(s.paused(), "P 는 일시정지");
			panel.onKey(KeyEvent.VK_P, true); // 누르고 있는 P 의 자동 반복은 무시한다
			assertTrue(s.paused(), "자동 반복으로 풀리지 않는다");
			panel.onKey(KeyEvent.VK_P, false);
			panel.onKey(KeyEvent.VK_P, true);
			assertFalse(s.paused());
			panel.onKey(KeyEvent.VK_P, false);

			panel.onKey(KeyEvent.VK_ESCAPE, true); // 대전: 한 번은 기권 확인
			panel.onKey(KeyEvent.VK_ESCAPE, true); // 누르고 있는 Esc 의 자동 반복은 두 번째 눌림이 아니다
			assertEquals(List.of(), calls.calls);
			panel.onKey(KeyEvent.VK_ESCAPE, false);
			panel.onKey(KeyEvent.VK_ESCAPE, true); // 2초 안에 한 번 더: 메뉴로 (창이 기권으로 끝낸다)
			assertEquals(List.of("menu"), calls.calls);
			panel.onKey(KeyEvent.VK_ESCAPE, false);

			s.forfeit();
			panel.onKey(KeyEvent.VK_ENTER, true); // 끝난 판: 다시 하기 (새 시드)
			panel.onKey(KeyEvent.VK_R, true); // 같은 동작의 다른 키를 함께 누르면 한 번
			panel.onKey(KeyEvent.VK_ENTER, false);
			panel.onKey(KeyEvent.VK_R, false);
			panel.onKey(KeyEvent.VK_R, true);
			assertEquals(List.of("menu", "restart", "restart"), calls.calls);
		} finally {
			s.stop();
		}
	}
}
