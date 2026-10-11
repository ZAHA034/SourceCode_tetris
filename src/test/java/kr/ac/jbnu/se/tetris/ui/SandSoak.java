package kr.ac.jbnu.se.tetris.ui;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;

import kr.ac.jbnu.se.tetris.audio.Cue;
import kr.ac.jbnu.se.tetris.audio.Sfx;
import kr.ac.jbnu.se.tetris.core.TimedPlayer.Input;
import kr.ac.jbnu.se.tetris.sand.SandGame;
import kr.ac.jbnu.se.tetris.sand.ai.SandAiController;
import kr.ac.jbnu.se.tetris.sand.ai.SandAiLevel;
import kr.ac.jbnu.se.tetris.settings.SaveData;

/**
 * 모래 판을 실제 진행 스레드와 실제 시간 시계로 몇 분 동안 둔다(창 없이). 손은 모래 AI 다. 화면을 그리는 스레드가 초당 약
 * 60번 그리고(판과 같은 잠금을 쓴다), 판이 끝나면 결과 카드를 1.5초 그린 뒤 새 판을 시작한다(게임의 "다시 하기" 와 같다).
 * 판의 시계가 실제 시간에 뒤처진 정도(멈춤), 진행 오류, AI 의 고르기 오류, 그리기 예외, 그리기 시간, 소리 요청 수를 센다. 기록은
 * 임시 폴더의 저장 파일에만 남기고, 판마다 한 번씩 더해졌는지 본 뒤 그 폴더를 지운다(사용자 설정 폴더와 runs/human 은 건드리지
 * 않는다). 소리는 내지 않고 요청만 센다.
 * <p>
 * 실행 (시험 클래스까지 빌드한 뒤, Windows 는 경로 구분이 {@code ;}):
 *
 * <pre>
 * java -Djava.awt.headless=true -Dtetris.sound=off -Dtetris.config=off -Dstdout.encoding=UTF-8 -cp build/classes/java/main;build/classes/java/test;build/resources/main kr.ac.jbnu.se.tetris.ui.SandSoak [초 180] [AI 단계 3]
 * </pre>
 *
 * AI 단계 0 은 AI 대신 블록이 나오고 150ms 뒤 그 자리에 하드드롭만 하는 손이다(1분 남짓에 진다): 게임 끝, 결과 카드, 새 판을
 * 여러 번 지나게 할 때 쓴다.
 */
public final class SandSoak {

	/** 그리기 시간에서 빼는 처음 장 수 (글꼴을 읽고 조각 그림을 만든다). */
	private static final int WARM_FRAMES = 30;

	private SandSoak() {
	}

	public static void main(String[] args) throws Exception {
		System.setProperty("java.awt.headless", "true");
		int seconds = args.length > 0 ? Integer.parseInt(args[0]) : 180;
		int level = args.length > 1 ? Integer.parseInt(args[1]) : 3;
		int code = 1;
		Path dir = Files.createTempDirectory("sand-soak");
		try {
			code = run(dir, seconds, level) ? 0 : 1;
		} finally {
			try (Stream<Path> files = Files.walk(dir)) {
				files.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
			}
			System.exit(code);
		}
	}

	/** 들은 소리를 종류마다 센다. */
	private static final class Tally implements SandSession.Speaker {
		final Map<Sfx, AtomicInteger> counts = new EnumMap<>(Sfx.class);

		Tally() {
			for (Sfx s : Sfx.values()) {
				counts.put(s, new AtomicInteger());
			}
		}

		@Override
		public void play(Cue cue) {
			counts.get(cue.sfx()).incrementAndGet();
		}

		@Override
		public void stopAll() {
		}
	}

	private static boolean run(Path dir, int seconds, int level) throws Exception {
		SaveData save = SaveData.open(dir);
		SandPanel panel = new SandPanel(new GamePanel.Actions() {
			@Override
			public void restart(boolean sameSeed) {
			}

			@Override
			public void menu() {
			}
		}, save);
		AtomicReference<SandSession> shown = new AtomicReference<>();
		AtomicReference<Throwable> paintError = new AtomicReference<>();
		AtomicInteger frames = new AtomicInteger();
		AtomicLong paintNanos = new AtomicLong();
		AtomicLong worstPaint = new AtomicLong();
		Thread painter = new Thread(() -> {
			BufferedImage img = new BufferedImage(1280, 720, BufferedImage.TYPE_INT_RGB);
			panel.setSize(1280, 720);
			SandSession current = null;
			while (!Thread.currentThread().isInterrupted()) {
				try {
					SandSession s = shown.get();
					if (s != current) {
						current = s;
						panel.setSession(s);
					}
					long t0 = System.nanoTime();
					Graphics2D g = img.createGraphics();
					panel.printAll(g);
					g.dispose();
					long took = System.nanoTime() - t0;
					if (frames.incrementAndGet() > WARM_FRAMES) { // 처음 몇 장은 글꼴·조각 그림을 만드느라 느리다
						paintNanos.addAndGet(took);
						worstPaint.accumulateAndGet(took, Math::max);
					}
					Thread.sleep(16);
				} catch (InterruptedException e) {
					return;
				} catch (Throwable e) {
					paintError.compareAndSet(null, e);
					return;
				}
			}
		}, "sand-soak-painter");
		painter.setDaemon(true);
		painter.start();

		Tally tally = new Tally();
		long end = System.nanoTime() + seconds * 1_000_000_000L;
		int games = 0;
		int played = 0; // 카운트다운이 끝난 판 (기록에 더해지는 판)
		long gameMs = 0;
		long pieces = 0;
		long worstLag = 0;
		long lagSum = 0;
		long lagSamples = 0;
		int failures = 0;
		int aiProblems = 0;
		int lost = 0;
		long seed = 990_101L;
		while (System.nanoTime() < end) {
			SandSession s = new SandSession(new SandGame(seed + games, 1, save.records().sand().bestScore()), save, x -> {
			}, System::nanoTime);
			s.speaker(tally);
			SandAiController ai = level > 0 ? new SandAiController(s.game(), SandAiLevel.of(level), seed + games, 1)
					: null;
			SandGame game = s.game();
			s.drive(new SandSession.Hand() {
				private int seen = -1;
				private long spawnedAt;

				@Override
				public Input next(long tick) {
					if (ai != null) {
						return ai.poll();
					}
					if (game.piece() == null) { // 단계 0: 블록이 나오고 150ms 뒤 그 자리에 하드드롭만 한다 (곧 진다)
						return null;
					}
					if (game.spawns() != seen) {
						seen = game.spawns();
						spawnedAt = tick;
					}
					return tick - spawnedAt >= 150 ? Input.HD : null;
				}

				@Override
				public boolean softDrop() {
					return false;
				}
			});
			shown.set(s);
			long start = System.nanoTime();
			s.start();
			while (!s.over() && System.nanoTime() < end) {
				Thread.sleep(20);
				long expected = (System.nanoTime() - start) / 1_000_000 - SandSession.COUNTDOWN_MS;
				if (expected > 200 && !s.over()) {
					long lag = Math.max(0, expected - s.time());
					worstLag = Math.max(worstLag, lag);
					lagSum += lag;
					lagSamples++;
				}
			}
			if (s.over()) {
				lost++;
				Thread.sleep(1_500); // 결과 카드가 들어오는 것까지 그린다
			}
			s.quit();
			games++;
			played += s.game().time() > 0 ? 1 : 0;
			gameMs += s.game().time();
			pieces += s.game().pieces();
			failures += s.failure() != null ? 1 : 0;
			aiProblems += ai != null && ai.problem() != null ? 1 : 0;
			System.out.printf("판 %d: %.1f초, 점수 %,d, 블록 %d, 지움 %d, %s%n", games, s.game().time() / 1000.0,
					s.game().score(), s.game().pieces(), s.game().clears(), s.over() ? "짐" : "시간 끝");
		}
		painter.interrupt();
		painter.join(5_000);
		int recorded = save.records().sand().games();
		boolean file = Files.exists(dir.resolve(SaveData.FILE_NAME));
		System.out.printf("모두 %d판 (진 판 %d), 판 시간 %.1f초, 블록 %d%n", games, lost, gameMs / 1000.0, pieces);
		System.out.printf("판의 시계가 실제 시간에 뒤처진 정도: 평균 %.1fms, 최대 %dms (%d번 잼)%n",
				lagSamples == 0 ? 0 : lagSum / (double) lagSamples, worstLag, lagSamples);
		int timed = Math.max(1, frames.get() - WARM_FRAMES);
		System.out.printf("그리기: %d번, 평균 %.2fms, 최대 %.1fms (처음 %d장 빼고), 예외 %s%n", frames.get(),
				paintNanos.get() / 1e6 / timed, worstPaint.get() / 1e6, WARM_FRAMES,
				paintError.get() == null ? "없음" : paintError.get().toString());
		System.out.printf("진행 오류 %d, AI 고르기 오류 %d, 기록 %d판 (임시 폴더의 저장 파일 %s)%n", failures, aiProblems, recorded,
				file ? "있음" : "없음");
		StringBuilder sb = new StringBuilder("소리 요청:");
		tally.counts.forEach((k, v) -> {
			if (v.get() > 0) {
				sb.append(' ').append(k).append(' ').append(v.get());
			}
		});
		System.out.println(sb);
		if (paintError.get() != null) {
			paintError.get().printStackTrace();
		}
		return paintError.get() == null && failures == 0 && aiProblems == 0 && recorded == played && file
				&& worstLag < 250;
	}
}
