package kr.ac.jbnu.se.tetris.ui;

import java.awt.CardLayout;
import java.awt.Component;
import java.awt.Frame;
import java.awt.GraphicsEnvironment;
import java.awt.KeyboardFocusManager;
import java.awt.Rectangle;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;

import javax.swing.JFrame;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import javax.swing.WindowConstants;

import kr.ac.jbnu.se.tetris.ai.AiCatalog;
import kr.ac.jbnu.se.tetris.audio.Sfx;
import kr.ac.jbnu.se.tetris.audio.Sound;
import kr.ac.jbnu.se.tetris.settings.FullscreenKey;
import kr.ac.jbnu.se.tetris.settings.KeyAction;
import kr.ac.jbnu.se.tetris.settings.SaveData;
import kr.ac.jbnu.se.tetris.settings.UserSettings;

/**
 * 게임 창 (docs/GAME.md). 메뉴, 대전 화면(사람 대 AI, 혼자 연습), 모래 모드 화면, 설정, 도움말을 오간다. 모델 묶음은
 * {@code models/}(또는 {@code -Dtetris.models=<폴더>})에서 읽고, 설정과 플레이 기록은 사용자 설정 폴더의 저장 파일
 * ({@link SaveData})에 둔다. 판은 시작할 때의 설정(키, DAS·ARR, AI 속도 …)으로 두고, 끝나거나 떠나면 기록에 더한다(판이 스스로
 * 남기고 소리도 낸다. 창은 다시 그리기만 한다). 실행: {@code gradlew run}.
 * <ul>
 * <li><b>메뉴 ↔ 판:</b> 120ms 동안 어두워졌다가 250ms 동안 밝아진다({@link AppFade}, SPEC V11). 판을 떠날 때는 판을 바로
 * 멈추고(기권·기록) 멈춘 그림이 어두워진다. 설정·도움말은 메뉴 오른쪽 위 단추로 바로 오간다(열 때 MENU_SELECT, 돌아올 때
 * MENU_BACK).</li>
 * <li><b>한 판 더:</b> 결과 화면의 "다시 하기" 는 같은 설정에 새 시드, "같은 판 다시" 는 같은 시드·같은 설정이다
 * ({@link GamePanel.Actions#restart(boolean)}, 결과 카드에서 고른다). 바로 바꾼다(어두워지지 않는다).</li>
 * <li><b>전체 화면 키:</b> 창 어디서나({@link KeyboardFocusManager} 의 KeyEventDispatcher) 사용자 설정의 전체 화면 키를
 * 듣는다. 누르고 있어도 한 번만 바꾼다({@link FullscreenKey}). 설정 화면이 그 키를 스스로 쓰는 동안(새 키를 기다림,
 * Delete·Backspace)은 건너뛴다.</li>
 * <li><b>창을 벗어나면 멈춤:</b> 창이 포커스를 잃거나 최소화되면 판(사람 대 AI, 혼자 연습, 모래 모드)을 멈춘다
 * ({@link GameSession#autoPause()}, {@link SandSession#autoPause()}). 전체 화면을 바꿀 때는 창을 닫았다 다시 열므로 잠깐
 * 포커스를 잃지만, 이것은 멈추지 않는다(다시 활성화될 때까지 무시).</li>
 * <li><b>소리:</b> 켤 때 저장된 크기·음소거로 엔진을 시작하고({@link Sound#start()}), 창을 닫을 때 부드럽게 닫는다. 설정
 * 화면에서 바꾼 크기·음소거는 설정 화면이 바로 엔진에 넘긴다.</li>
 * </ul>
 */
public final class TetrisApp {

	private static final String MENU = "menu";
	private static final String GAME = "game";
	private static final String SAND = "sand";
	private static final String SETTINGS = "settings";
	private static final String HELP = "help";

	private final JFrame frame = new JFrame("Tetris Battle");
	private final CardLayout cards = new CardLayout();
	private final JPanel root = new JPanel(cards);
	private final AppFade fade = new AppFade();
	private final FullscreenKey fullscreenKey = new FullscreenKey();
	/** 지금 눌려 있는 키 (화면을 바꿀 때 새 화면에 알린다: 앞 화면에서 누른 키의 자동 반복을 새 눌림으로 받지 않게). */
	private final Set<Integer> held = new HashSet<>();
	private final AiCatalog catalog;
	private final SaveData save;
	private final GamePanel game;
	private final SandPanel sand;
	private final MenuPanel menu;
	private final SettingsPanel settings;
	private final HelpPanel help;
	/** 지금 보이는 카드 이름. */
	private String shown = MENU;
	private boolean fullscreen;
	/** 전체 화면을 바꾸느라 창을 다시 만드는 중: 그 사이의 비활성화는 사람이 자리를 비운 것이 아니다. 다시 활성화되면 끝난다. */
	private boolean refitting;
	private Rectangle windowedBounds;
	private GameSession session;
	private GameSession.Settings last;
	private SandSession sandSession;
	private int lastSandLevel = 1;
	private long lastSandSeed;

	private TetrisApp(AiCatalog catalog, SaveData save) {
		this.catalog = catalog;
		this.save = save;
		this.game = new GamePanel(new GamePanel.Actions() {
			@Override
			public void restart(boolean sameSeed) {
				restartGame(sameSeed);
			}

			@Override
			public void menu() {
				leaveToMenu();
			}
		});
		this.sand = new SandPanel(new GamePanel.Actions() {
			@Override
			public void restart(boolean sameSeed) {
				restartSand(sameSeed);
			}

			@Override
			public void menu() {
				leaveToMenu();
			}
		}, save);
		menu = new MenuPanel(catalog, save, new MenuPanel.Starter() {
			@Override
			public void start(GameSession.Settings s) {
				fade.run(root, () -> startGame(s));
			}

			@Override
			public void startSand(int level) {
				fade.run(root, () -> TetrisApp.this.startSand(level, System.currentTimeMillis()));
			}
		});
		settings = new SettingsPanel(save, this::backToMenu, us -> menu.repaint(), Sound::get, catalog.difficulties());
		help = new HelpPanel(save::settings, this::backToMenu);
		root.add(menu, MENU);
		root.add(game, GAME);
		root.add(sand, SAND);
		root.add(settings, SETTINGS);
		root.add(help, HELP);
		menu.addLink("도움말", this::showHelp); // 먼저 더한 것이 왼쪽
		menu.addLink("설정", this::showSettings);
		frame.setContentPane(root);
		frame.setGlassPane(fade);
		frame.setIconImages(AppIcon.images());
		KeyboardFocusManager.getCurrentKeyboardFocusManager().addKeyEventDispatcher(this::dispatchKey);
		// 닫기 버튼을 눌렀을 때만 끝낸다. 전체 화면을 바꿀 때 부르는 dispose() 는 windowClosed 를 일으키므로 거기서
		// 끝내면 전체 화면 키에 게임이 꺼진다.
		frame.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
		frame.addWindowListener(new WindowAdapter() {
			@Override
			public void windowClosing(WindowEvent e) {
				stopSessions();
				catalog.close();
				Sound.get().close(); // 울리던 소리를 줄여 없앤 뒤 장치를 닫는다 (퍽 소리 없이)
				frame.dispose();
				System.exit(0);
			}

			@Override
			public void windowActivated(WindowEvent e) {
				refitting = false;
			}

			@Override
			public void windowDeactivated(WindowEvent e) {
				if (!refitting) {
					fullscreenKey.reset(); // 다른 창에서 뗀 키는 받지 못한다
					held.clear();
					autoPause(); // 다른 창으로 감, 최소화
				}
			}

			@Override
			public void windowIconified(WindowEvent e) {
				autoPause();
			}
		});
		frame.pack();
		frame.setLocationRelativeTo(null);
		// 창이 화면(작업 영역)보다 크면 처음부터 최대화한다(1366×768 노트북, 150% 배율 등).
		Rectangle work = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
		if (frame.getWidth() > work.width || frame.getHeight() > work.height) {
			frame.setExtendedState(Frame.MAXIMIZED_BOTH);
		}
		if (save.settings().startsFullscreen(System.getProperty(UserSettings.FULLSCREEN_PROPERTY))) {
			SwingUtilities.invokeLater(this::toggleFullscreen);
		}
	}

	// ------------------------------------------------------------------ 창 어디서나 듣는 키

	/**
	 * 모든 키 이벤트가 화면(패널)보다 먼저 지나는 곳. 화면을 바꾸느라 어두워지는 동안의 눌림은 버린다. 전체 화면 키는 여기서
	 * 처리하고 소비한다. 나머지는 화면으로 보낸다.
	 */
	private boolean dispatchKey(KeyEvent e) {
		int id = e.getID();
		int code = e.getKeyCode();
		if (id == KeyEvent.KEY_RELEASED) {
			held.remove(code);
			fullscreenKey.release(code);
			return false; // 뗌은 언제나 화면에 보낸다 (판의 키 추적기가 눌린 키를 놓게)
		}
		if (id == KeyEvent.KEY_PRESSED) {
			held.add(code);
		}
		if (fade.blocking()) {
			return true; // 어두워지는 동안: 시작을 두 번 하거나 사라지는 메뉴를 바꾸지 않게
		}
		if (id != KeyEvent.KEY_PRESSED || (settings.isShowing() && settings.takesKey(code))) {
			return false;
		}
		if (save.settings().keys().actionOf(code) != KeyAction.FULLSCREEN) {
			return false;
		}
		if (fullscreenKey.press(code, e.getWhen())) { // 누르고 있어도 한 번 (창을 다시 연 뒤의 자동 반복도)
			toggleFullscreen();
		}
		return true;
	}

	private void toggleFullscreen() {
		refitting = true; // 창을 닫았다 다시 여는 동안의 비활성화로 판을 멈추지 않는다
		frame.dispose(); // 테두리 설정은 창이 보이지 않을 때만 바꿀 수 있다
		if (fullscreen) {
			frame.setUndecorated(false);
			frame.setExtendedState(Frame.NORMAL);
			if (windowedBounds != null) {
				frame.setBounds(windowedBounds);
			}
		} else {
			windowedBounds = frame.getBounds();
			frame.setUndecorated(true);
			frame.setExtendedState(Frame.MAXIMIZED_BOTH);
		}
		fullscreen = !fullscreen;
		frame.setVisible(true);
		SwingUtilities.invokeLater(() -> shownComponent().requestFocusInWindow());
	}

	// ------------------------------------------------------------------ 화면 바꾸기

	private void showCard(String name) {
		shown = name;
		cards.show(root, name);
	}

	/** 지금 보이는 화면. */
	private Component shownComponent() {
		switch (shown) {
		case GAME:
			return game;
		case SAND:
			return sand;
		case SETTINGS:
			return settings;
		case HELP:
			return help;
		default:
			return menu;
		}
	}

	private void showSettings() {
		Sound.get().play(Sfx.MENU_SELECT);
		settings.open();
		settings.heldKeys(held); // 메뉴에서 연 Enter 를 누르고 있어도 그 자동 반복으로 갈래 안에 들어가지 않게
		showCard(SETTINGS);
		SwingUtilities.invokeLater(settings::requestFocusInWindow);
	}

	private void showHelp() {
		Sound.get().play(Sfx.MENU_SELECT);
		help.open();
		showCard(HELP);
		SwingUtilities.invokeLater(help::requestFocusInWindow);
	}

	/** 설정·도움말에서 메뉴로 (바로, 나가는 소리는 여기 한 곳에서). */
	private void backToMenu() {
		Sound.get().play(Sfx.MENU_BACK);
		showMenuNow();
	}

	/**
	 * 판에서 메뉴로 (판 화면의 메뉴 키, 기권). 판은 지금 바로 멈추고(기권·기록, 그동안 블록이 더 떨어지지 않게) 멈춘 그림이
	 * 어두워진 뒤 메뉴가 밝아진다.
	 */
	private void leaveToMenu() {
		fade.run(root, this::showMenuNow); // 지금 화면을 그림으로 뜬 뒤에
		stopSessions();
	}

	private void showMenuNow() {
		stopSessions();
		showCard(MENU);
		menu.repaint(); // 기록(모래 최고 점수)이 바뀌었을 수 있다
		SwingUtilities.invokeLater(menu::requestFocusInWindow); // 클릭하지 않아도 ↑↓·Enter 가 먹히게
	}

	/** 창을 벗어났다: 판을 멈춘다. */
	private void autoPause() {
		if (session != null) {
			session.autoPause();
		}
		if (sandSession != null) {
			sandSession.autoPause();
		}
	}

	// ------------------------------------------------------------------ 판

	/** 사람 대 AI 또는 혼자 연습. 설정에 정한 시드가 없으면 새 시드로. 사용자 설정과 기록은 {@link #save} 에서. */
	private void startGame(GameSession.Settings s) {
		stopSessions();
		last = s;
		session = new GameSession(s, catalog, System.currentTimeMillis(), save, played -> game.repaint());
		game.setSession(session);
		showCard(GAME);
		session.start();
		game.requestFocusInWindow();
		pauseIfAway();
	}

	/** 결과 화면의 다시 하기 ({@code sameSeed} 면 같은 판 다시). 바로 바꾼다. */
	private void restartGame(boolean sameSeed) {
		if (last == null) {
			return;
		}
		GameSession played = session;
		startGame(sameSeed && played != null ? last.withSeed(played.seed) : last.withNewSeed());
	}

	/** 모래 모드: 시작 단계와 시드 ("같은 판 다시" 는 지난 판의 시드). */
	private void startSand(int level, long seed) {
		stopSessions();
		lastSandLevel = level;
		lastSandSeed = seed;
		sandSession = new SandSession(seed, level, save, s -> sand.repaint());
		sand.setSession(sandSession);
		showCard(SAND);
		sandSession.start();
		sand.requestFocusInWindow();
		pauseIfAway();
	}

	private void restartSand(boolean sameSeed) {
		startSand(lastSandLevel, sameSeed ? lastSandSeed : System.currentTimeMillis());
	}

	/** 판을 시작하는 사이(화면이 어두워지는 0.12초)에 창을 떠났으면 바로 멈춘다(그때는 멈출 판이 없었다). */
	private void pauseIfAway() {
		if (frame.isShowing() && !frame.isActive() && !refitting) {
			autoPause();
		}
	}

	/**
	 * 진행 중인 판을 모두 멈춘다. 끝나지 않은 판은 떠나는 것이므로 기권으로 끝내고, 카운트다운이 끝난 판이면 기록에 더한다
	 * ({@link GameSession#forfeit()}: 사람 대 AI 는 패배, 혼자 연습은 그때까지의 기록. 모래 모드는 {@link SandSession#quit()}).
	 */
	private void stopSessions() {
		if (session != null) {
			session.forfeit();
			session = null;
			game.setSession(null);
		}
		if (sandSession != null) {
			sandSession.quit();
			sandSession = null;
			sand.setSession(null);
		}
	}

	public static void main(String[] args) {
		Path models = Path.of(System.getProperty("tetris.models", "models"));
		// 판 하나를 두는 게임이므로 모델 하나가 연산 스레드 여럿을 쓴다(점수는 스레드 수와 상관없이 같다, AiCatalog)
		AiCatalog catalog = AiCatalog.load(models, AiCatalog.GAME_THREADS);
		SaveData save = SaveData.open();
		for (String w : save.warnings()) {
			System.err.println("설정 파일: " + w);
		}
		// 소리: 저장된 크기·음소거를 먼저 넘기고 시작한다(장치 열기와 소리 만들기는 믹서 스레드가 한다, 바로 돌아온다)
		UserSettings us = save.settings();
		Sound.get().setVolume(us.volume() / 100.0);
		Sound.get().setMuted(us.muted());
		Sound.start();
		SwingUtilities.invokeLater(() -> {
			TetrisApp app = new TetrisApp(catalog, save);
			app.frame.setVisible(true);
			app.menu.requestFocusInWindow();
			// 모델을 배경에서 미리 불러 둔다: 첫 판을 시작할 때 모델을 불러오느라 기다리지 않게, 그리고 쓸 수 없는 모델을
			// 메뉴에 미리 알리게(그동안 메뉴는 "AI 불러오는 중")
			Thread preload = new Thread(() -> {
				try {
					catalog.preload();
				} finally { // 미리 불러오기가 뜻밖의 오류로 끝나도 메뉴가 "불러오는 중" 에 머물지 않게
					SwingUtilities.invokeLater(app.menu::modelsChecked);
				}
			}, "model-preload");
			preload.setDaemon(true);
			preload.start();
		});
	}
}
