package kr.ac.jbnu.se.tetris.ui;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

import javax.imageio.ImageIO;
import javax.swing.JComponent;

import kr.ac.jbnu.se.tetris.ai.AiCatalog;
import kr.ac.jbnu.se.tetris.core.Grid;
import kr.ac.jbnu.se.tetris.core.Movement;
import kr.ac.jbnu.se.tetris.core.Op;
import kr.ac.jbnu.se.tetris.core.PieceState;
import kr.ac.jbnu.se.tetris.core.TimedPlayer.Input;
import kr.ac.jbnu.se.tetris.sand.Grain;
import kr.ac.jbnu.se.tetris.sand.SandColor;
import kr.ac.jbnu.se.tetris.sand.SandField;
import kr.ac.jbnu.se.tetris.sand.SandGame;
import kr.ac.jbnu.se.tetris.sand.SandRules;
import kr.ac.jbnu.se.tetris.settings.SaveData;

/**
 * 화면을 창 없이 그림 파일로 그린다(레이아웃 확인용). {@code build/screens/} 에 PNG 로 남긴다. 실행: {@code gradlew screenshot}.
 * <ul>
 * <li>메뉴 {@code menu-<모드>-<너비>}: 모드마다(versus, solo, sand), 페르소나를 고른 사람 대 AI(persona), 설정·도움말
 * 단추를 붙였을 때(links).</li>
 * <li>대전 화면(사람 대 AI, 혼자 연습): {@link BattleScreens} 가 시계를 정해 판 도중, 줄 지우기·하드드롭·방해 줄 효과, 큰 동작,
 * 위험, 카운트다운과 GO!, 일시정지, 기권 확인, K.O., 결과 카드(새 기록), AI 모델 알림, AI 속도, 기권, 색약 색상·무늬, 효과
 * 끔, 번쩍임 줄이기를 1280×720 과 1920×1080 으로 그린다.</li>
 * <li>모래 모드: 간단한 자동 손으로 진행하며 판 도중(sand, 세 창 크기), 지우는 순간(sand-clear), 단계가 오른 순간
 * (sand-levelup), 색약 색상·무늬(sand-colorblind), 위험(sand-danger), 일시정지(sand-pause), 끝(sand-over, 두 창 크기),
 * 새 기록(sand-newbest).</li>
 * </ul>
 * 저장 파일은 메모리에만 둔다(사용자 폴더를 읽거나 쓰지 않는다).
 */
public final class ScreenshotTool {

	private static final int[][] SIZES = { { 1280, 720 }, { 1920, 1080 }, { 960, 540 } };

	private ScreenshotTool() {
	}

	public static void main(String[] args) {
		int code = 1;
		try {
			run(args);
			code = 0;
		} catch (Throwable t) {
			t.printStackTrace();
		} finally {
			// 패널의 다시 그리기 타이머가 AWT 스레드를 살려 두므로, 실패했을 때도 직접 끝내야 gradlew screenshot 이 멈추지 않는다
			System.exit(code);
		}
	}

	private static void run(String[] args) throws Exception {
		System.setProperty("java.awt.headless", "true");
		File out = new File(args.length > 0 ? args[0] : "build/screens");
		out.mkdirs();
		SaveData save = SaveData.inMemory();
		save.updateRecords(r -> r.withSand(64_120, 5).withSand(98_350, 7)); // 메뉴의 최고 점수 칸이 보이게 두 판
		try (AiCatalog catalog = AiCatalog.load(Path.of("models"))) {
			menus(catalog, save, out);
			BattleScreens.render(catalog, out);
			sand(save, out);
		}
	}

	// ------------------------------------------------------------------ 메뉴

	private static void menus(AiCatalog catalog, SaveData save, File out) throws Exception {
		MenuPanel menu = new MenuPanel(catalog, save, new MenuPanel.Starter() {
			@Override
			public void start(GameSession.Settings settings) {
			}

			@Override
			public void startSand(int level) {
			}
		});
		for (int[] wh : SIZES) {
			save(menu, wh[0], wh[1], new File(out, "menu-versus-" + wh[0] + ".png"));
		}
		if (catalog.personas().size() > 3) {
			menu.select(MenuPanel.ROW_LEVEL, 3); // 4단계 최상급 (페르소나는 4·5단계에서만 고른다)
			menu.select(MenuPanel.ROW_PERSONA, 3); // 페르소나 줄의 넷째 항목
			save(menu, 1280, 720, new File(out, "menu-persona-1280.png"));
			menu.select(MenuPanel.ROW_LEVEL, 1);
		}
		menu.select(MenuPanel.ROW_MODE, MenuPanel.Mode.SOLO.ordinal());
		save(menu, 1280, 720, new File(out, "menu-solo-1280.png"));
		save(menu, 1920, 1080, new File(out, "menu-solo-1920.png"));
		menu.select(MenuPanel.ROW_MODE, MenuPanel.Mode.SAND.ordinal());
		save(menu, 1280, 720, new File(out, "menu-sand-1280.png"));
		save(menu, 1920, 1080, new File(out, "menu-sand-1920.png"));
		menu.addLink("설정", () -> {
		});
		menu.addLink("도움말", () -> {
		});
		menu.select(MenuPanel.ROW_LINK, 0);
		save(menu, 1280, 720, new File(out, "menu-links-1280.png")); // 설정·도움말 단추를 붙였을 때의 자리
	}

	// ------------------------------------------------------------------ 모래 모드

	private static void sand(SaveData save, File out) throws Exception {
		GamePanel.Actions none = new GamePanel.Actions() {
			@Override
			public void restart(boolean sameSeed) {
			}

			@Override
			public void menu() {
			}
		};
		long seed = 20261006L;
		SandSession s = new SandSession(new SandGame(seed, 1, save.records().sand().bestScore()), save, x -> {
		}, System::nanoTime);
		SandPanel panel = new SandPanel(none, save);
		panel.setSession(s);
		SandBot bot = new SandBot(s.game(), true);
		List<Input> inputs = new ArrayList<>(); // 새 기록 화면을 같은 판으로 다시 만들 때 쓴다
		boolean clear = false;
		while (!s.over() && s.game().time() < 75_000) {
			Input in = bot.next();
			inputs.add(in);
			s.advance(in, false);
			SandGame g = s.game();
			if (!clear && g.time() > 15_000 && g.lastClear() != null && g.time() - g.lastClear().time() == 90) {
				save(panel, 1280, 720, new File(out, "sand-clear-1280.png")); // 반짝임과 "+점수"
				clear = true;
			}
			if (g.time() == SandRules.LEVEL_MS + 500) {
				save(panel, 1280, 720, new File(out, "sand-levelup-1280.png")); // 30초: 단계 2
			}
		}
		for (int[] wh : SIZES) {
			save(panel, wh[0], wh[1], new File(out, "sand-" + wh[0] + ".png"));
		}
		SaveData colorBlind = SaveData.inMemory();
		colorBlind.updateSettings(st -> st.withColorBlind(true).withPatterns(true));
		SandPanel cb = new SandPanel(none, colorBlind);
		cb.setSession(s);
		save(cb, 1280, 720, new File(out, "sand-colorblind-1280.png"));
		s.togglePause();
		save(panel, 1280, 720, new File(out, "sand-pause-1280.png"));
		s.togglePause();
		System.out.println("모래 " + s.game().time() / 1000 + "초: 점수 " + s.game().score() + ", 지움 " + s.game().clears()
				+ ", 블록 " + s.game().pieces() + ", 지우는 순간 " + clear);

		// 끝: 이제부터는 지우지 않고 높이 쌓는 자리만 골라 일부러 진다
		SandBot loser = new SandBot(s.game(), false);
		boolean danger = false;
		while (!s.over() && s.game().time() < 600_000) {
			Input in = loser.next();
			inputs.add(in);
			s.advance(in, false);
			SandGame g = s.game();
			if (!danger && !g.over() && g.piece() != null
					&& g.settledTop() < SandRules.VISIBLE_TOP + 3 * SandRules.GRAIN) {
				save(panel, 1280, 720, new File(out, "sand-danger-1280.png"));
				danger = true;
			}
		}
		s.finishIfOver();
		save(panel, 1280, 720, new File(out, "sand-over-1280.png"));
		save(panel, 1920, 1080, new File(out, "sand-over-1920.png"));
		long score = s.game().score();
		System.out.println("모래 끝 " + s.game().time() / 1000 + "초: 점수 " + score + ", 기록 " + save.records().sand());

		// 같은 판을 저장된 기록이 더 낮을 때로 다시 진행해 "새 기록" 끝 카드를 본다
		SaveData lower = SaveData.inMemory();
		lower.updateRecords(r -> r.withSand(Math.max(1, score / 2), 4));
		SandGame replay = new SandGame(seed, 1, lower.records().sand().bestScore());
		SandSession again = new SandSession(replay, lower, x -> {
		}, System::nanoTime);
		for (Input in : inputs) {
			replay.advance(in);
		}
		panel.setSession(again);
		save(panel, 1280, 720, new File(out, "sand-newbest-1280.png"));
		if (replay.score() != score || replay.over() != s.game().over() || replay.time() != s.game().time()) {
			throw new IllegalStateException("같은 입력으로 다시 진행한 판이 다르다: " + replay.score() + " / " + score);
		}
	}

	/**
	 * 화면 확인용 간단한 모래 손 (사람 속도: 블록 하나에 1초 남짓). 블록이 나오면 회전 넷 × 열마다 하드드롭 자리를 판 복사본에
	 * 놓고 모래가 멈출 때까지 흘려 본다(지운 알갱이, 색마다 이어진 덩어리의 가로 폭, 같은 색과 맞닿은 정도, 높이). 고른 자리까지
	 * 80ms 마다 조작 하나로 간다. {@code smart} 가 아니면 일부러 진다: 아무것도 지우지 않고 가장 높이 쌓이는 자리를 고른다.
	 * (나오자마자 하드드롭만 하면 모래가 45° 로 퍼져 블록마다 양쪽 벽을 이으므로 10분이 지나도 지지 않는다.)
	 */
	private static final class SandBot {
		private final SandGame game;
		private final boolean smart;
		private final ArrayDeque<Input> plan = new ArrayDeque<>();
		private int seen = -1;
		private long nextAt;

		SandBot(SandGame game, boolean smart) {
			this.game = game;
			this.smart = smart;
		}

		Input next() {
			if (game.piece() == null) {
				return null;
			}
			if (game.spawns() != seen) {
				seen = game.spawns();
				plan.clear();
				plan.addAll(choose());
				plan.add(Input.HD);
				nextAt = game.time() + (smart ? 450 : 150);
			}
			if (game.time() < nextAt || plan.isEmpty()) {
				return null;
			}
			nextAt = game.time() + (smart ? 80 : 40);
			return plan.poll();
		}

		private List<Input> choose() {
			Grid grid = game.cellGrid();
			PieceState start = game.piece();
			SandColor color = game.current().color();
			List<Input> best = List.of();
			double bestScore = Double.NEGATIVE_INFINITY;
			for (int rot = 0; rot < 4; rot++) {
				List<Input> turn = new ArrayList<>();
				PieceState p = start;
				for (int k = 0; k < (rot == 3 ? 1 : rot) && p != null; k++) {
					Op op = rot == 3 ? Op.CCW : Op.CW;
					p = Movement.apply(grid, p, op);
					turn.add(rot == 3 ? Input.CCW : Input.CW);
				}
				if (p == null) {
					continue;
				}
				for (int dir = -1; dir <= 1; dir += 2) {
					PieceState q = p;
					List<Input> moves = new ArrayList<>(turn);
					for (int n = 0; q != null; n++) {
						if (n > 0 || dir < 0) { // 제자리(n = 0)는 한 번만 본다
							double v = value(q, color);
							if (v > bestScore) {
								bestScore = v;
								best = new ArrayList<>(moves);
							}
						}
						q = Movement.apply(grid, q, dir < 0 ? Op.L : Op.R);
						moves.add(dir < 0 ? Input.L : Input.R);
					}
				}
			}
			return best;
		}

		/** 그 자리에서 하드드롭했을 때의 점수: 지운 알갱이, 같은 색과 맞닿음, 낮게 놓기, 판 높이. */
		private double value(PieceState at, SandColor color) {
			Grid grid = game.cellGrid();
			PieceState land = Movement.hardDrop(grid, at);
			SandField f = game.copyField();
			int contact = 0;
			for (int[] cell : land.cells()) {
				contact += sameColor(f, cell[0] + 1, cell[1], color) + sameColor(f, cell[0], cell[1] - 1, color)
						+ sameColor(f, cell[0], cell[1] + 1, color);
			}
			f.place(land, color);
			int cleared = f.settle(4000);
			if (!smart) { // 일부러 지기: 지우지 않고 가장 높이
				return (cleared > 0 ? -1_000_000 : 0) + (SandRules.HEIGHT - f.topRow()) * 10.0 - land.y();
			}
			double reach = 0;
			for (int w : spans(f)) {
				reach += w * (double) w / SandRules.WIDTH;
			}
			return cleared * 3.0 + reach * 4.0 + contact * 0.3 + land.y() * 4.0 - (SandRules.HEIGHT - f.topRow()) * 1.5;
		}

		/** 색마다 8방향으로 이어진 덩어리 중 가장 넓은 것의 가로 폭 (알갱이). 넓을수록 양쪽 벽을 잇기에 가깝다. */
		private static int[] spans(SandField f) {
			int w = f.width();
			short[] g = new short[w * f.height()];
			f.copyTo(g);
			int[] best = new int[SandRules.COLORS + 1];
			boolean[] seen = new boolean[g.length];
			int[] stack = new int[g.length];
			for (int i = 0; i < g.length; i++) {
				if (g[i] == Grain.EMPTY || seen[i]) {
					continue;
				}
				int code = Grain.code(g[i]);
				int top = 0;
				stack[top++] = i;
				seen[i] = true;
				int minX = w;
				int maxX = -1;
				while (top > 0) {
					int k = stack[--top];
					int y = k / w;
					int x = k % w;
					minX = Math.min(minX, x);
					maxX = Math.max(maxX, x);
					for (int dy = -1; dy <= 1; dy++) {
						for (int dx = -1; dx <= 1; dx++) {
							int ny = y + dy;
							int nx = x + dx;
							if (ny >= 0 && ny < f.height() && nx >= 0 && nx < w) {
								int j = ny * w + nx;
								if (!seen[j] && g[j] != Grain.EMPTY && Grain.code(g[j]) == code) {
									seen[j] = true;
									stack[top++] = j;
								}
							}
						}
					}
				}
				best[code] = Math.max(best[code], maxX - minX + 1);
			}
			return best;
		}

		/** 칸 (r, c) 의 알갱이 중 같은 색의 수 (판 밖은 0). */
		private static int sameColor(SandField f, int r, int c, SandColor color) {
			if (r < 0 || r >= SandRules.ROWS || c < 0 || c >= SandRules.COLS) {
				return 0;
			}
			int n = 0;
			for (int y = r * SandRules.GRAIN; y < (r + 1) * SandRules.GRAIN; y++) {
				for (int x = c * SandRules.GRAIN; x < (c + 1) * SandRules.GRAIN; x++) {
					if (Grain.code(f.get(y, x)) == color.code()) {
						n++;
					}
				}
			}
			return n;
		}
	}

	// ------------------------------------------------------------------ 도구



	/** 화면 하나를 w×h 로 그려 PNG 로 남긴다 (BattleScreens 도 쓴다). */
	static void save(JComponent c, int w, int h, File file) throws Exception {
		c.setSize(w, h);
		c.doLayout();
		layoutAll(c);
		BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = img.createGraphics();
		c.printAll(g);
		g.dispose();
		ImageIO.write(img, "png", file);
	}

	private static void layoutAll(java.awt.Container c) {
		c.doLayout();
		for (java.awt.Component child : c.getComponents()) {
			if (child instanceof java.awt.Container) {
				layoutAll((java.awt.Container) child);
			}
		}
	}
}
