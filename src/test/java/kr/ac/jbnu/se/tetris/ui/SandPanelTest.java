package kr.ac.jbnu.se.tetris.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.event.KeyEvent;
import java.awt.image.BufferedImage;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.UnaryOperator;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import kr.ac.jbnu.se.tetris.audio.Cue;
import kr.ac.jbnu.se.tetris.audio.Sfx;
import kr.ac.jbnu.se.tetris.core.PieceState;
import kr.ac.jbnu.se.tetris.core.TimedPlayer.Input;
import kr.ac.jbnu.se.tetris.sand.Grain;
import kr.ac.jbnu.se.tetris.sand.SandColor;
import kr.ac.jbnu.se.tetris.sand.SandField;
import kr.ac.jbnu.se.tetris.sand.SandGame;
import kr.ac.jbnu.se.tetris.sand.SandRules;
import kr.ac.jbnu.se.tetris.settings.SaveData;
import kr.ac.jbnu.se.tetris.settings.UserSettings;

/**
 * 모래 화면을 창 없이 그려 본다: 카운트다운, 판 도중(세 창 크기와 아주 작은 창), 색약 색상과 무늬, 일시정지(판을 가린다), 끝
 * 카드와 새 기록, 오류 카드가 예외 없이 그려진다. 알갱이가 판 자리에 정수 배로 그려지는 것, 지우기의 반짝임이 깜빡임이 아니라
 * 한 번의 맥박인 것(번쩍임 줄이기와 효과 끔 포함), 사라질 때의 조각, 고스트 설정, 기다리는 블록, 판이 끝나면 아래부터 회색이 되는
 * 것, 결과 카드의 시간과 단추 셋, 키(P, Esc, Enter, 멈춘 동안 버리는 조작)와 소리를 본다. 배치는 사람이 그림으로 확인한다
 * ({@code SandScreens}).
 */
class SandPanelTest {

	@BeforeAll
	static void headless() {
		System.setProperty("java.awt.headless", "true");
	}

	static final class Counts implements GamePanel.Actions {
		final AtomicInteger restarts = new AtomicInteger();
		final AtomicInteger menus = new AtomicInteger();
		final AtomicInteger sameSeed = new AtomicInteger();

		@Override
		public void restart(boolean same) {
			(same ? sameSeed : restarts).incrementAndGet();
		}

		@Override
		public void menu() {
			menus.incrementAndGet();
		}
	}

	private static long ms(long v) {
		return v * 1_000_000L;
	}

	private static BufferedImage paint(SandPanel panel, int w, int h) {
		panel.setSize(w, h);
		BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = img.createGraphics();
		panel.printAll(g);
		g.dispose();
		return img;
	}

	private static int luma(int rgb) {
		return (299 * ((rgb >> 16) & 255) + 587 * ((rgb >> 8) & 255) + 114 * (rgb & 255)) / 1000;
	}

	private static int saturation(int rgb) {
		int r = (rgb >> 16) & 255;
		int g = (rgb >> 8) & 255;
		int b = rgb & 255;
		return Math.max(r, Math.max(g, b)) - Math.min(r, Math.min(g, b));
	}

	/** 그림의 한 영역에서 가장 밝은 화소의 밝기(0~255). */
	private static int brightest(BufferedImage img, int x0, int y0, int x1, int y1) {
		int max = 0;
		for (int y = y0; y < y1; y++) {
			for (int x = x0; x < x1; x++) {
				max = Math.max(max, luma(img.getRGB(x, y)));
			}
		}
		return max;
	}

	/** 한 가로줄의 평균 밝기. */
	private static double meanLuma(BufferedImage img, int x0, int x1, int y) {
		long sum = 0;
		for (int x = x0; x < x1; x++) {
			sum += luma(img.getRGB(x, y));
		}
		return sum / (double) (x1 - x0);
	}

	/** 한 영역에서 밝기가 {@code min} 을 넘는 화소 수. */
	private static int brightCount(BufferedImage img, int x0, int y0, int x1, int y1, int min) {
		int n = 0;
		for (int y = y0; y < y1; y++) {
			for (int x = x0; x < x1; x++) {
				n += luma(img.getRGB(x, y)) > min ? 1 : 0;
			}
		}
		return n;
	}

	private static SaveData settings(UnaryOperator<UserSettings> f) {
		SaveData save = SaveData.inMemory();
		save.updateSettings(f);
		return save;
	}

	/** 하드드롭을 0.3초마다 해서 {@code ms} 만큼 진행한다. */
	private static void play(SandSession s, long ms) {
		for (long t = 0; t < ms && !s.over(); t++) {
			s.advance(s.game().piece() != null && s.game().time() % 300 == 0 ? Input.HD : null, false);
		}
	}

	private static void press(SandPanel panel, int key) {
		panel.onKey(key, true);
		panel.onKey(key, false);
	}

	@Test
	void paintsEveryStateAtSeveralWindowSizes() throws Exception {
		SandPanel panel = new SandPanel(new Counts(), SaveData.inMemory());
		paint(panel, 1280, 720); // 판 없이

		AtomicLong now = new AtomicLong();
		SandSession counting = new SandSession(new SandGame(1L, 1, 0), SaveData.inMemory(), x -> {
		}, now::get);
		counting.start();
		try {
			panel.setSession(counting);
			assertEquals(3, counting.countdown());
			for (long t : new long[] { 0, 150, 500, 900, 1_500, 2_800 }) { // 3·2·1 의 들어옴, 메아리, 사라짐
				now.set(ms(t));
				paint(panel, 1280, 720);
			}
		} finally {
			counting.stop();
		}

		SandSession s = new SandSession(new SandGame(2L, 3, 1_000), SaveData.inMemory(), x -> {
		}, () -> 0L);
		panel.setSession(s);
		play(s, 40_000);
		for (int[] wh : new int[][] { { 1280, 720 }, { 1920, 1080 }, { 960, 540 }, { 320, 200 } }) {
			paint(panel, wh[0], wh[1]);
		}
		SandPanel cb = new SandPanel(new Counts(), settings(u -> u.withColorBlind(true).withPatterns(true)));
		cb.setSession(s);
		paint(cb, 1280, 720);

		AtomicLong clock = new AtomicLong();
		SandSession over = new SandSession(SandSessionTest.nearlyFull(3L, 0), SaveData.inMemory(), x -> {
		}, clock::get);
		panel.setSession(over);
		play(over, 60_000);
		assertTrue(over.over());
		over.finishIfOver();
		for (long t : new long[] { 0, 300, 730, 1_100, 1_500 }) { // 멈춤, 회색, 번쩍임, 결과 카드가 들어옴, 다 들어옴
			clock.set(ms(t));
			paint(panel, 1280, 720);
			paint(panel, 960, 540);
		}
		panel.setSession(new SandSession(SandSessionTest.withRedBand(4L, 10), SaveData.inMemory(), x -> {
		}, () -> 0L));
		paint(panel, 1920, 1080); // 새 기록이 위에 보인다

		SandSession broken = new SandSession(new SandGame(5L, 1, 0), SaveData.inMemory(), x -> {
		}, () -> 0L);
		broken.fail(new IllegalStateException("시험용"));
		panel.setSession(broken);
		paint(panel, 1280, 720); // 오류 카드
	}

	@Test
	void grainsAreDrawnOnTheBoardAndPausingHidesThem() {
		SandPanel panel = new SandPanel(new Counts(), SaveData.inMemory());
		SandSession s = new SandSession(new SandGame(6L, 1, 0), SaveData.inMemory(), x -> {
		}, () -> 0L);
		panel.setSession(s);
		play(s, 25_000);
		assertFalse(s.over());
		// 1280 × 720: 알갱이 3 화소, 칸 24 화소, 판 240 × 528 (스폰 여백 2칸 + 보이는 판 20칸)
		BufferedImage img = paint(panel, 1280, 720);
		Rectangle board = panel.boardBounds();
		assertEquals(240, board.width);
		assertEquals(528, board.height);
		int px = board.width / 80;
		int sand = 0;
		int square = 0;
		for (int gy = 176 - 32; gy < 176; gy++) { // 아래 네 칸 높이의 알갱이
			for (int gx = 0; gx < 80; gx++) {
				int x = board.x + gx * px;
				int y = board.y + gy * px;
				if (luma(img.getRGB(x, y)) <= 40) {
					continue;
				}
				sand++;
				boolean same = true;
				for (int k = 0; k < px * px; k++) {
					same &= img.getRGB(x + k % px, y + k / px) == img.getRGB(x, y);
				}
				square += same ? 1 : 0;
			}
		}
		assertTrue(sand > 80 * 32 / 2, "판 아래쪽에 모래가 보인다: " + sand);
		assertTrue(square >= sand * 0.9, "알갱이 하나는 3 × 3 화소의 같은 색: " + square + " / " + sand);
		int x0 = board.x + 5;
		int x1 = board.x + board.width - 5;
		int y0 = board.y + board.height - 170;
		int y1 = board.y + board.height - 6;
		int playing = brightest(img, x0, y0, x1, y1);
		s.togglePause();
		int paused = brightest(paint(panel, 1280, 720), x0, y0, x1, y1);
		assertTrue(playing > 100, "모래가 보인다: " + playing);
		assertTrue(paused < 40, "멈춘 동안은 판을 가린다: " + paused);
	}

	@Test
	void keysFollowTheClassicScreens() {
		Counts actions = new Counts();
		SandPanel panel = new SandPanel(actions, SaveData.inMemory());
		SandSession s = new SandSession(new SandGame(7L, 1, 0), SaveData.inMemory(), x -> {
		}, () -> 0L);
		SandSessionTest.Heard heard = new SandSessionTest.Heard();
		s.speaker(heard);
		panel.setSession(s);
		panel.onKey(KeyEvent.VK_SPACE, true);
		assertEquals(Input.HD, s.human.next(0), "Space 는 하드드롭");
		panel.onKey(KeyEvent.VK_SPACE, false);

		panel.onKey(KeyEvent.VK_P, true);
		assertTrue(s.paused(), "P 는 일시정지");
		assertEquals(List.of(Cue.of(Sfx.PAUSE)), heard.cues);
		panel.onKey(KeyEvent.VK_P, true);
		assertTrue(s.paused(), "누르고 있는 P 의 자동 반복은 무시한다");
		panel.onKey(KeyEvent.VK_P, false);
		panel.onKey(KeyEvent.VK_X, true);
		assertNull(s.human.next(1), "멈춘 동안 누른 키는 버린다");
		panel.onKey(KeyEvent.VK_X, false);
		panel.onKey(KeyEvent.VK_P, true);
		assertFalse(s.paused());
		assertEquals(List.of(Cue.of(Sfx.PAUSE), Cue.of(Sfx.RESUME)), heard.cues, "계속하면 계속 소리");
		panel.onKey(KeyEvent.VK_P, false);

		press(panel, KeyEvent.VK_ENTER);
		assertEquals(0, actions.restarts.get(), "판 도중 Enter 는 아무것도 하지 않는다");
		panel.onKey(KeyEvent.VK_ESCAPE, true);
		assertEquals(1, actions.menus.get(), "Esc 는 바로 메뉴 (혼자 하는 판)");
		assertEquals(Cue.of(Sfx.MENU_BACK), heard.cues.get(heard.cues.size() - 1));
		assertEquals(1, heard.stops.get(), "판을 떠날 때 울리던 소리를 끝낸다");
		panel.onKey(KeyEvent.VK_ESCAPE, false);

		AtomicLong now = new AtomicLong();
		SandSession over = new SandSession(SandSessionTest.nearlyFull(8L, 0), SaveData.inMemory(), x -> {
		}, now::get);
		panel.setSession(over);
		play(over, 60_000);
		now.set(over.overAtNanos() + ms(SandFx.OVER_KEYS_AT));
		press(panel, KeyEvent.VK_ENTER);
		press(panel, KeyEvent.VK_R);
		assertEquals(2, actions.restarts.get(), "끝난 판에서 Enter·R 은 다시 하기 (새 시드)");
		assertEquals(0, actions.sameSeed.get());
		panel.onKey(KeyEvent.VK_ESCAPE, true);
		assertEquals(2, actions.menus.get(), "끝난 판에서 Esc 는 메뉴");
	}

	@Test
	void aMoveHeldThroughTheCountdownStartsAtGoAndCustomKeysWork() {
		SaveData save = SaveData.inMemory();
		save.updateSettings(u -> u.withDasMs(120).withKeys(
				u.keys().assign(kr.ac.jbnu.se.tetris.settings.KeyAction.HARD_DROP, 0, KeyEvent.VK_ENTER)));
		AtomicLong now = new AtomicLong();
		SandSession s = new SandSession(new SandGame(21L, 1, 0), save, x -> {
		}, now::get);
		SandPanel panel = new SandPanel(new Counts(), save);
		panel.setSession(s);
		s.start(); // 시계가 0 에 서 있다: 카운트다운이 끝나기 전에는 판이 가지 않는다
		try {
			assertEquals(3, s.countdown());
			panel.onKey(KeyEvent.VK_RIGHT, true); // 카운트다운 중에 → 를 누르고 있다
			panel.handOff();
			assertNull(s.human.next(0), "카운트다운 동안 누른 조작은 버린다");
			now.set(SandSession.COUNTDOWN_MS * 1_000_000L); // 카운트다운이 막 끝났다 (판은 아직 0ms)
			panel.handOff();
			assertEquals(Input.R, s.human.next(0), "GO 와 함께 한 칸");
			assertEquals(Input.R, s.human.next(120), "설정의 DAS 120ms");
			panel.onKey(KeyEvent.VK_RIGHT, false);
			panel.onKey(KeyEvent.VK_ENTER, true); // Enter 를 하드드롭에 묶었다
			assertEquals(Input.HD, s.human.next(121));
		} finally {
			s.stop();
		}
	}

	@Test
	void theResultCardWaitsForTheEndSequenceAndOffersThreeButtons() {
		Counts actions = new Counts();
		SandPanel panel = new SandPanel(actions, SaveData.inMemory());
		AtomicLong now = new AtomicLong(ms(10_000));
		SandSession s = new SandSession(SandSessionTest.nearlyFull(9L, 0), SaveData.inMemory(), x -> {
		}, now::get);
		SandSessionTest.Heard heard = new SandSessionTest.Heard();
		s.speaker(heard);
		panel.setSession(s);
		play(s, 60_000);
		assertTrue(s.over());
		long overAt = s.overAtNanos();
		assertEquals(ms(10_000), overAt, "판이 끝난 순간의 시계");

		now.set(overAt + ms(SandFx.OVER_CARD_AT - 100)); // 아직 회색이 번지는 중: 카드도 단추도 없다
		paint(panel, 1280, 720);
		assertNull(panel.button(0));
		press(panel, KeyEvent.VK_ENTER);
		press(panel, KeyEvent.VK_ESCAPE);
		assertEquals(0, actions.restarts.get() + actions.menus.get(), "판이 끝나는 순간 연타한 키로 넘어가지 않는다");

		now.set(overAt + ms(SandFx.OVER_CARD_AT + 50)); // 카드가 막 떴지만 키는 아직
		paint(panel, 1280, 720);
		assertNotNull(panel.button(0), "결과 카드의 단추");
		press(panel, KeyEvent.VK_ENTER);
		assertEquals(0, actions.restarts.get());
		assertFalse(panel.resultReady(), "같은 판 다시 키(창이 듣는다)도 아직");

		now.set(overAt + ms(SandFx.OVER_KEYS_AT + 300));
		paint(panel, 1280, 720);
		assertTrue(panel.resultReady());
		assertEquals(SandCards.RETRY, panel.focus(), "처음에는 다시 하기");
		press(panel, KeyEvent.VK_LEFT);
		assertEquals(SandCards.RETRY, panel.focus(), "왼쪽 끝");
		press(panel, KeyEvent.VK_RIGHT);
		assertEquals(SandCards.SAME_SEED, panel.focus());
		assertEquals(Cue.of(Sfx.MENU_MOVE), heard.cues.get(heard.cues.size() - 1));
		press(panel, KeyEvent.VK_ENTER);
		assertEquals(1, actions.sameSeed.get(), "같은 판 다시 (같은 시드)");
		assertEquals(Cue.of(Sfx.MENU_SELECT), heard.cues.get(heard.cues.size() - 1));
		press(panel, KeyEvent.VK_RIGHT);
		press(panel, KeyEvent.VK_RIGHT);
		assertEquals(SandCards.MENU, panel.focus(), "오른쪽 끝에서 멈춘다");
		press(panel, KeyEvent.VK_R);
		assertEquals(1, actions.menus.get(), "고른 단추가 메뉴로");
		press(panel, KeyEvent.VK_ESCAPE);
		assertEquals(2, actions.menus.get(), "Esc 는 언제나 메뉴로");

		// 마우스: 단추 위로 오면 고르고, 누르면 그 단추
		paint(panel, 1280, 720);
		Rectangle retry = panel.button(SandCards.RETRY);
		Rectangle same = panel.button(SandCards.SAME_SEED);
		assertTrue(retry.x + retry.width <= same.x, "단추가 가로로 놓였다");
		panel.hover((int) retry.getCenterX(), (int) retry.getCenterY());
		assertEquals(SandCards.RETRY, panel.focus());
		panel.click((int) same.getCenterX(), (int) same.getCenterY());
		assertEquals(2, actions.sameSeed.get());
		panel.click(5, 5);
		assertEquals(2, actions.sameSeed.get() + actions.restarts.get(), "단추 밖은 아무것도 하지 않는다");
		assertEquals(4, heard.stops.get(), "판을 떠날 때마다 앞 판의 소리를 끝낸다");
	}

	@Test
	void aClearPulsesOnceInsteadOfBlinking() {
		double[] normal = bandBrightness(UserSettings.EFFECTS_NORMAL, false, 0, 40, 80, 120, 160, 199);
		for (int i = 1; i < normal.length; i++) {
			assertTrue(normal[i] < normal[i - 1], "한 번 밝아졌다 가라앉는다(깜빡이지 않는다): " + java.util.Arrays.toString(normal));
		}
		double[] calm = bandBrightness(UserSettings.EFFECTS_NORMAL, true, 0, 80);
		assertTrue(calm[0] < normal[0] - 30, "번쩍임 줄이기: 처음 밝기를 누른다 " + calm[0] + " < " + normal[0]);
		assertTrue(Math.abs(calm[0] - normal[2]) < 25, "번쩍임 줄이기의 상한(섞기 0.5)은 보통 세기의 80ms 즈음: " + calm[0]);
		double[] off = bandBrightness(UserSettings.EFFECTS_OFF, false, 0, 100, 199);
		assertEquals(off[0], off[1], 0.01, "효과를 끄면 움직이지 않는다");
		assertEquals(off[0], off[2], 0.01);
		double[] plain = bandBrightness(UserSettings.EFFECTS_OFF, false, 250);
		assertTrue(off[0] > plain[0] + 20, "효과를 꺼도 사라질 덩어리는 밝게 보인다: " + off[0] + " > " + plain[0]);
	}

	/**
	 * 맨 아래 빨간 띠(시작하자마자 지워짐)의 밝기를 판 시각 {@code ages}(ms) 마다 잰다. 250ms 처럼 띠가 사라진 뒤면 빈 판의
	 * 밝기.
	 */
	private static double[] bandBrightness(int effects, boolean calm, long... ages) {
		SandPanel panel = new SandPanel(new Counts(), settings(u -> u.withEffects(effects).withCalmFlash(calm)));
		SandSession s = new SandSession(SandSessionTest.withRedBand(51L, 0), SaveData.inMemory(), x -> {
		}, () -> 0L);
		panel.setSession(s);
		double[] out = new double[ages.length];
		for (int i = 0; i < ages.length; i++) {
			while (s.game().time() < ages[i]) {
				s.advance(null, false);
			}
			BufferedImage img = paint(panel, 1280, 720);
			Rectangle b = panel.boardBounds();
			// 판의 왼쪽 4분의 1 (가운데의 "+점수" 를 피한다)
			out[i] = meanLuma(img, b.x + 6, b.x + b.width / 4, b.y + b.height - 12);
		}
		return out;
	}

	@Test
	void theClusterBurstsIntoPiecesWhenItVanishesUnlessEffectsAreOff() {
		int normal = piecesAbove(UserSettings.EFFECTS_NORMAL);
		int strong = piecesAbove(UserSettings.EFFECTS_HIGH);
		int off = piecesAbove(UserSettings.EFFECTS_OFF);
		assertTrue(normal > 50, "사라질 때 조각이 튄다: " + normal);
		assertTrue(strong > normal, "강하게는 더 많이: " + strong + " > " + normal);
		assertEquals(0, off, "효과를 끄면 조각이 없다");
	}

	/** 띠가 사라지고 0.1초 뒤, 띠 바로 위(조각이 튀는 곳)의 밝은 화소 수. */
	private static int piecesAbove(int effects) {
		// 고스트는 끈다(블록이 바닥에 놓일 자리가 조각이 튀는 곳과 겹친다)
		SandPanel panel = new SandPanel(new Counts(), settings(u -> u.withEffects(effects).withGhost(false)));
		SandSession s = new SandSession(SandSessionTest.withRedBand(52L, 0), SaveData.inMemory(), x -> {
		}, () -> 0L);
		panel.setSession(s);
		while (s.game().time() < SandRules.FLASH_MS + 100) {
			s.advance(null, false);
		}
		BufferedImage img = paint(panel, 1280, 720);
		Rectangle b = panel.boardBounds();
		int c = b.width / SandRules.COLS;
		int y0 = b.y + b.height - 4 * c;
		int y1 = b.y + b.height - c / 2;
		// 판의 왼쪽과 오른쪽 4분의 1 (가운데 무게중심의 "+점수" 는 효과를 꺼도 남는 정보라 뺀다)
		return brightCount(img, b.x, y0, b.x + b.width / 4, y1, 70)
				+ brightCount(img, b.x + b.width * 3 / 4, y0, b.x + b.width, y1, 70);
	}

	@Test
	void theGhostFollowsTheSetting() {
		assertTrue(ghostPixels(true) > 40, "고스트가 바닥에 보인다");
		assertEquals(0, ghostPixels(false), "고스트를 끄면 없다");
	}

	private static int ghostPixels(boolean ghost) {
		SandPanel panel = new SandPanel(new Counts(), settings(u -> u.withGhost(ghost)));
		SandSession s = new SandSession(new SandGame(53L, 1, 0), SaveData.inMemory(), x -> {
		}, () -> 0L);
		panel.setSession(s);
		s.advance(null, false);
		BufferedImage img = paint(panel, 1280, 720);
		Rectangle b = panel.boardBounds();
		int c = b.width / SandRules.COLS;
		return brightCount(img, b.x + 2, b.y + b.height - 3 * c, b.x + b.width - 2, b.y + b.height - 2, 60);
	}

	@Test
	void aPieceWaitingForTheSandIsShownFaintlyAtTheSpawn() {
		// 첫 블록의 스폰 칸 하나에 흐르는 모래 한 칸: 블록이 나오지 못하고 기다린다
		SandGame probe = new SandGame(54L, 1, 0);
		int[][] cells = PieceState.spawn(probe.current().type()).cells();
		SandField f = SandField.standard(54L);
		int r0 = cells[0][0];
		int c0 = cells[0][1];
		for (int y = r0 * SandRules.GRAIN; y < (r0 + 1) * SandRules.GRAIN; y++) {
			for (int x = c0 * SandRules.GRAIN; x < (c0 + 1) * SandRules.GRAIN; x++) {
				f.set(y, x, Grain.of(SandColor.GREEN, 1, y % SandRules.GRAIN, x % SandRules.GRAIN));
			}
		}
		SandSession s = new SandSession(SandGame.fromField(54L, 1, 0, f), SaveData.inMemory(), x -> {
		}, () -> 0L);
		assertTrue(s.game().waiting(), "스폰 자리를 모래가 막았다");
		SandPanel panel = new SandPanel(new Counts(), SaveData.inMemory());
		panel.setSession(s);
		BufferedImage img = paint(panel, 1280, 720);
		Rectangle b = panel.boardBounds();
		int c = b.width / SandRules.COLS;
		int top = SandRules.DRAW_TOP / SandRules.GRAIN;
		int[] other = cells[cells.length - 1]; // 모래가 없는 다른 칸
		int x = b.x + other[1] * c + c / 2;
		int y = b.y + (other[0] - top) * c + c / 2;
		int empty = luma(img.getRGB(b.x + c / 2, b.y + c / 2)); // 스폰 여백의 빈 칸
		int faint = luma(img.getRGB(x, y));
		assertTrue(faint > empty + 12, "기다리는 블록이 흐리게 보인다: " + faint + " > " + empty);
		assertTrue(faint < 140, "흐리게: " + faint);
	}

	@Test
	void theBoardTurnsGreyFromTheBottomWhenTheGameEnds() {
		AtomicLong now = new AtomicLong();
		SandSession s = new SandSession(SandSessionTest.nearlyFull(55L, 0), SaveData.inMemory(), x -> {
		}, now::get);
		SandPanel panel = new SandPanel(new Counts(), SaveData.inMemory());
		panel.setSession(s);
		play(s, 60_000);
		assertTrue(s.over());
		long at = s.overAtNanos();
		Rectangle b = panel.boardBounds();
		now.set(at + ms(60));
		BufferedImage held = paint(panel, 1280, 720);
		now.set(at + ms(SandFx.OVER_HOLD_MS + 250));
		BufferedImage half = paint(panel, 1280, 720);
		now.set(at + ms(SandFx.OVER_HOLD_MS + SandFx.OVER_GREY_MS + 100));
		BufferedImage grey = paint(panel, 1280, 720);
		b = panel.boardBounds();
		int bottom = b.y + b.height - 10;
		int middle = b.y + b.height / 3;
		int x = b.x + b.width / 2 + 3;
		assertTrue(saturation(held.getRGB(x, bottom)) > 80, "끝난 순간에는 그대로: " + saturation(held.getRGB(x, bottom)));
		assertTrue(saturation(half.getRGB(x, bottom)) < 50, "아래부터 회색");
		assertTrue(saturation(half.getRGB(x, middle)) > 80, "위는 아직");
		assertTrue(saturation(grey.getRGB(x, middle)) < 50, "다 회색");
	}

	@Test
	void countdownPauseAndDangerSounds() {
		AtomicLong now = new AtomicLong();
		SandSession s = new SandSession(new SandGame(56L, 1, 0), SaveData.inMemory(), x -> {
		}, now::get);
		SandSessionTest.Heard heard = new SandSessionTest.Heard();
		s.speaker(heard);
		SandPanel panel = new SandPanel(new Counts(), SaveData.inMemory());
		panel.setSession(s);
		s.start();
		try {
			for (long t : new long[] { 0, 400, 1_000, 2_000, 2_500 }) {
				now.set(ms(t));
				paint(panel, 640, 360);
			}
			now.set(ms(SandSession.COUNTDOWN_MS + 20));
			long until = System.nanoTime() + 10_000_000_000L;
			while (s.time() < 20 && System.nanoTime() < until) {
				Thread.onSpinWait();
			}
			paint(panel, 640, 360);
		} finally {
			s.stop();
		}
		assertEquals(List.of(Cue.of(Sfx.COUNTDOWN, 3), Cue.of(Sfx.COUNTDOWN, 2), Cue.of(Sfx.COUNTDOWN, 1), Cue.of(Sfx.GO)),
				heard.cues, "3·2·1 그리고 GO");

		SandSessionTest.Heard beat = new SandSessionTest.Heard();
		SandSession high = new SandSession(SandSessionTest.nearlyFull(57L, 0), SaveData.inMemory(), x -> {
		}, () -> 0L);
		high.speaker(beat);
		SandPanel on = new SandPanel(new Counts(), SaveData.inMemory());
		on.setSession(high);
		paint(on, 640, 360);
		assertEquals(Cue.of(Sfx.DANGER, 2), beat.first(Sfx.DANGER), "보이는 판 위 두 칸 안: 빠른 심장 소리");
		SandSessionTest.Heard quiet = new SandSessionTest.Heard();
		high.speaker(quiet);
		SandPanel off = new SandPanel(new Counts(), settings(u -> u.withHeartbeat(false)));
		off.setSession(high);
		paint(off, 640, 360);
		assertEquals(0, quiet.count(Sfx.DANGER), "심장 소리를 끄면 없다");
		high.togglePause();
		high.speaker(beat);
		int before = beat.count(Sfx.DANGER);
		paint(on, 640, 360);
		assertEquals(before, beat.count(Sfx.DANGER), "멈춘 동안은 없다");
	}

	@Test
	void theEffectMathFollowsTheSpec() {
		assertEquals(1.0, SandFx.pulseMix(0, 1, false), 1e-9, "반짝임은 흰색에서 시작해");
		assertEquals(SandFx.PULSE_FLOOR, SandFx.pulseMix(SandRules.FLASH_MS, 1, false), 1e-9, "0.15 로 가라앉는다");
		assertEquals(SandFx.CALM_MAX, SandFx.pulseMix(0, 1, true), 1e-9, "번쩍임 줄이기는 0.5 까지");
		assertEquals(0.575, SandFx.pulseMix(0, 0.5, false), 1e-9, "약하게는 맥박의 절반");
		assertEquals(SandFx.STEADY_MIX, SandFx.pulseMix(50, 0, false), 1e-9, "효과를 끄면 움직이지 않는 밝음");

		int[][] cells = { { 20, 4 }, { 21, 4 }, { 22, 4 }, { 23, 4 } };
		List<SandSession.LockFx> hard = List.of(new SandSession.LockFx(1_000, cells, 1, true, 15));
		assertEquals(4, SandFx.bump(hard, 1_021, 24, 1), "15칸 하드드롭: (0.08 + 0.09)·24 ≈ 4px 가 21ms 에 가장 크다");
		assertEquals(0, SandFx.bump(hard, 1_021, 24, 0), "효과를 끄면 튀지 않는다");
		assertEquals(0, SandFx.bump(hard, 1_000 + SandFx.BUMP_MS, 24, 1), "0.25초면 끝난다");
		assertEquals(0, SandFx.bump(List.of(new SandSession.LockFx(1_000, cells, 1, false, 0)), 1_021, 24, 1),
				"락 딜레이로 고정하면 튀지 않는다");

		int last = SandRules.HEIGHT - SandRules.DRAW_TOP - 1;
		assertEquals(0, SandFx.greyAt(last, SandFx.OVER_HOLD_MS), "멈춘 동안은 그대로");
		assertEquals(256, SandFx.greyAt(last, SandFx.OVER_HOLD_MS + SandFx.OVER_ROW_FADE_MS), "아래부터 회색");
		assertEquals(0, SandFx.greyAt(0, SandFx.OVER_HOLD_MS + SandFx.OVER_GREY_MS / 2), "위는 아직");
		assertEquals(256, SandFx.greyAt(0, SandFx.OVER_HOLD_MS + SandFx.OVER_GREY_MS + SandFx.OVER_ROW_FADE_MS));

		assertEquals(0.6, SandFx.dangerGlow(123, 0, false), 1e-9, "효과를 끄면 위험 빛은 숨 쉬지 않는다");
		assertEquals(0.5, SandFx.overFlash(SandFx.OVER_FLASH_AT, 1, false), 1e-9);
		assertEquals(0, SandFx.overFlash(SandFx.OVER_FLASH_AT, 1, true), 1e-9, "번쩍임 줄이기면 흰 번쩍임이 없다");
	}

	@Test
	void aHardDropBumpsTheBoardOnlyWithScreenShakeOn() {
		SandSession s = new SandSession(new SandGame(58L, 1, 0), SaveData.inMemory(), x -> {
		}, () -> 0L);
		SandPanel shake = new SandPanel(new Counts(), SaveData.inMemory());
		SandPanel still = new SandPanel(new Counts(), settings(u -> u.withShake(false)));
		shake.setSession(s);
		still.setSession(s);
		s.advance(null, false);
		s.advance(Input.HD, false);
		while (s.game().time() < s.lockFx().get(0).at() + 21) {
			s.advance(null, false);
		}
		assertFalse(same(paint(shake, 1280, 720), paint(still, 1280, 720)), "흔들림을 켜면 판이 튄다");
		while (s.game().time() < s.lockFx().get(0).at() + SandFx.BUMP_MS + 50) {
			s.advance(null, false);
		}
		assertTrue(same(paint(shake, 1280, 720), paint(still, 1280, 720)), "튕김이 끝나면 같은 그림");
	}

	private static boolean same(BufferedImage a, BufferedImage b) {
		for (int y = 0; y < a.getHeight(); y++) {
			for (int x = 0; x < a.getWidth(); x++) {
				if (a.getRGB(x, y) != b.getRGB(x, y)) {
					return false;
				}
			}
		}
		return true;
	}
}
