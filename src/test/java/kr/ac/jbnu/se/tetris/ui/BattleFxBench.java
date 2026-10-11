package kr.ac.jbnu.se.tetris.ui;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.lang.management.ManagementFactory;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import kr.ac.jbnu.se.tetris.ai.AiCatalog;
import kr.ac.jbnu.se.tetris.settings.SaveData;
import kr.ac.jbnu.se.tetris.settings.UserSettings;

/**
 * 대전 화면 효과의 비용을 잰다 (runs/quality/SPEC.md 1.4(f): 효과 전부 프레임당 2ms 이하, 1920×1080). 같은 시드·같은 손으로 두
 * 판을 나란히 진행하되 하나는 효과 "강하게"(m = 1.5, 흔들림 켬), 하나는 "끔"으로 둔다(효과는 판을 바꾸지 않으므로 두 판은 같다).
 * 판 시각 16ms 마다 두 판을 창 없이 그려(소프트웨어 그리기) 걸린 시간의 차이를 효과의 비용으로 본다. 잡음을 줄이려고 프레임마다
 * 세 번 그려 가장 짧은 값을 쓰고, 두 판 중 먼저 그리는 쪽을 프레임마다 바꾼다(JIT 가 다시 컴파일하는 순간이 한쪽에 몰리지
 * 않게). 효과가 살아 있는 프레임(지우기·고정·방해 줄 사건 뒤 0.8초 안)과 판이 끝난 뒤 3초(K.O., 결과 카드)도 따로 센다.
 * <p>
 * 실행: {@code java -Djava.awt.headless=true -Dtetris.config=off -Dtetris.sound=off -Dtetris.records=off -cp …
 * kr.ac.jbnu.se.tetris.ui.BattleFxBench [판 초=120] [가로=1920] [세로=1080]}
 */
public final class BattleFxBench {

	private BattleFxBench() {
	}

	public static void main(String[] args) throws Exception {
		System.setProperty("java.awt.headless", "true");
		int seconds = args.length > 0 ? Integer.parseInt(args[0]) : 120;
		int w = args.length > 1 ? Integer.parseInt(args[1]) : 1920;
		int h = args.length > 2 ? Integer.parseInt(args[2]) : 1080;
		try (AiCatalog catalog = AiCatalog.load(Path.of("models"))) {
			run(catalog, seconds, w, h);
		}
		System.exit(0);
	}

	private static void run(AiCatalog catalog, int seconds, int w, int h) throws Exception {
		GameSession.Settings st = GameSession.Settings.versus(catalog.difficulties().get(Math.min(3,
				catalog.difficulties().size() - 1)), catalog.personas().get(0));
		long seed = 20261007L;
		BattleScreens.Rig fx = new BattleScreens.Rig(st, catalog, seed,
				save(UserSettings.EFFECTS_HIGH), null);
		BattleScreens.Rig off = new BattleScreens.Rig(st, catalog, seed, save(UserSettings.EFFECTS_OFF), null);
		BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
		fx.panel.setSize(w, h);
		off.panel.setSize(w, h);
		com.sun.management.ThreadMXBean mx = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
		long me = Thread.currentThread().threadId();
		// 데우기: 다른 시드의 판 30초를 같은 방법으로 그려 JIT 를 데운다 (재지 않는다)
		BattleScreens.Rig warmFx = new BattleScreens.Rig(st, catalog, seed + 1, save(UserSettings.EFFECTS_HIGH), null);
		BattleScreens.Rig warmOff = new BattleScreens.Rig(st, catalog, seed + 1, save(UserSettings.EFFECTS_OFF), null);
		warmFx.panel.setSize(w, h);
		warmOff.panel.setSize(w, h);
		for (int f = 0; f < 30_000 / 16 && !warmFx.s.over(); f++) {
			for (int t = 0; t < 16 && !warmFx.s.over(); t++) {
				warmFx.step();
				warmOff.step();
			}
			best(warmFx.panel, img);
			best(warmOff.panel, img);
		}
		int frames = seconds * 1000 / 16;
		double[] all = new double[frames];
		double[] active = new double[frames];
		double[] withFx = new double[frames];
		double[] without = new double[frames];
		long[] bytesFx = new long[frames];
		long[] bytesOff = new long[frames];
		long[] when = new long[frames];
		int n = 0;
		int na = 0;
		for (int f = 0; f < frames && !fx.s.over() && !off.s.over(); f++) {
			for (int t = 0; t < 16 && !fx.s.over(); t++) {
				fx.step();
				off.step();
			}
			// 두 판을 번갈아 먼저 그린다: JIT 가 다시 컴파일하는 순간이 한쪽에만 몰리지 않게
			double tf;
			double to;
			long a0 = mx.getThreadAllocatedBytes(me);
			long a1;
			long a2;
			if ((f & 1) == 0) {
				tf = best(fx.panel, img);
				a1 = mx.getThreadAllocatedBytes(me);
				to = best(off.panel, img);
				a2 = mx.getThreadAllocatedBytes(me);
			} else {
				to = best(off.panel, img);
				long m1 = mx.getThreadAllocatedBytes(me);
				tf = best(fx.panel, img);
				a2 = mx.getThreadAllocatedBytes(me);
				a1 = a0 + (a2 - m1); // 효과 판의 할당
				a2 = a1 + (m1 - a0); // 효과 끈 판의 할당
			}
			withFx[n] = tf;
			without[n] = to;
			all[n] = tf - to;
			bytesFx[n] = (a1 - a0) / 3;
			bytesOff[n] = (a2 - a1) / 3;
			if (active(fx.s)) {
				active[na++] = tf - to;
			}
			when[n] = fx.s.match.time();
			n++;
		}
		// 판이 끝난 뒤: K.O. 와 결과 카드 (세션 시계로 3초, 16ms 마다)
		int ko = 0;
		double[] after = new double[200];
		if (fx.s.over()) {
			for (long ms = 0; ms <= 3000 && ko < after.length; ms += 16) {
				fx.afterOver(ms);
				off.afterOver(ms);
				double bf = Double.MAX_VALUE;
				double bo = Double.MAX_VALUE;
				for (int rep = 0; rep < 4; rep++) { // 번갈아 그린다
					if ((rep & 1) == 0) {
						bf = Math.min(bf, best(fx.panel, img));
						bo = Math.min(bo, best(off.panel, img));
					} else {
						bo = Math.min(bo, best(off.panel, img));
						bf = Math.min(bf, best(fx.panel, img));
					}
				}
				after[ko++] = bf - bo;
			}
		}
		System.out.printf(Locale.ROOT, "%d×%d, %d 프레임 (판 %.1f초, 결과 %s), 효과가 살아 있는 프레임 %d%n", w, h, n,
				fx.s.match.time() / 1000.0, fx.s.result(), na);
		System.out.printf(Locale.ROOT, "프레임 시간 (ms) 효과 강하게: 평균 %.2f, p95 %.2f, 최대 %.2f%n", mean(withFx, n),
				pct(withFx, n, 0.95), pct(withFx, n, 1));
		System.out.printf(Locale.ROOT, "프레임 시간 (ms) 효과 끔:     평균 %.2f, p95 %.2f, 최대 %.2f%n", mean(without, n),
				pct(without, n, 0.95), pct(without, n, 1));
		System.out.printf(Locale.ROOT, "효과 비용 (강하게 − 끔, ms) 모든 프레임: 평균 %.3f, p50 %.3f, p95 %.3f, 최대 %.3f%n",
				mean(all, n), pct(all, n, 0.5), pct(all, n, 0.95), pct(all, n, 1));
		System.out.printf(Locale.ROOT, "효과 비용 (ms) 효과가 살아 있는 프레임: 평균 %.3f, p50 %.3f, p95 %.3f, 최대 %.3f%n",
				mean(active, na), pct(active, na, 0.5), pct(active, na, 0.95), pct(active, na, 1));
		System.out.printf(Locale.ROOT, "프레임당 할당 (바이트) 효과 강하게: 평균 %.0f, 효과 끔: 평균 %.0f%n", meanL(bytesFx, n),
				meanL(bytesOff, n));
		if (ko > 0) {
			System.out.printf(Locale.ROOT, "효과 비용 (ms) 판이 끝난 뒤 3초 (K.O., 결과 카드): 평균 %.3f, p95 %.3f, 최대 %.3f%n",
					mean(after, ko), pct(after, ko, 0.95), pct(after, ko, 1));
		}
		Integer[] order = new Integer[n];
		for (int i = 0; i < n; i++) {
			order[i] = i;
		}
		Arrays.sort(order, (a, b) -> Double.compare(all[b], all[a]));
		StringBuilder top = new StringBuilder("가장 비싼 프레임 (판 시각 ms: 비용 ms):");
		long[] again = new long[Math.min(5, n)];
		for (int k = 0; k < again.length; k++) {
			top.append(String.format(Locale.ROOT, " %d: %.2f", when[order[k]], all[order[k]]));
			again[k] = when[order[k]];
		}
		System.out.println(top);
		System.out.printf(Locale.ROOT, "효과 비용 (ms) 모든 프레임 p99: %.3f%n", pct(all, n, 0.99));
		// 가장 비싼 프레임을 새 판으로 다시 만들어 번갈아 20번씩 잰다: 한 번만 비쌌으면 다른 일(다른 프로그램, GC, JIT)의 잡음이다
		Arrays.sort(again);
		BattleScreens.Rig fx2 = new BattleScreens.Rig(st, catalog, seed, save(UserSettings.EFFECTS_HIGH), null);
		BattleScreens.Rig off2 = new BattleScreens.Rig(st, catalog, seed, save(UserSettings.EFFECTS_OFF), null);
		fx2.panel.setSize(w, h);
		off2.panel.setSize(w, h);
		StringBuilder re = new StringBuilder("다시 잰 비용 (판 시각 ms: 비용 ms):");
		for (long t : again) {
			fx2.runTo(t);
			off2.runTo(t);
			double bf = Double.MAX_VALUE;
			double bo = Double.MAX_VALUE;
			for (int rep = 0; rep < 20; rep++) {
				if ((rep & 1) == 0) {
					bf = Math.min(bf, best(fx2.panel, img));
					bo = Math.min(bo, best(off2.panel, img));
				} else {
					bo = Math.min(bo, best(off2.panel, img));
					bf = Math.min(bf, best(fx2.panel, img));
				}
			}
			re.append(String.format(Locale.ROOT, " %d: %.2f", t, bf - bo));
		}
		System.out.println(re);
	}

	private static SaveData save(int effects) {
		SaveData s = SaveData.inMemory();
		s.updateSettings(u -> u.withEffects(effects).withShake(true));
		return s;
	}

	/** 효과가 살아 있는가: 어느 보드든 마지막 지우기·고정·방해 줄 사건이 0.8초 안. */
	private static boolean active(GameSession s) {
		long now = s.match.time();
		for (int i = 0; i < s.match.size(); i++) {
			List<GameSession.ClearFx> c = s.clearFx(i);
			List<GameSession.LockFx> l = s.lockFx(i);
			if (!c.isEmpty() && now - c.get(c.size() - 1).at() < 800 || !l.isEmpty() && now - l.get(l.size() - 1).at() < 250
					|| now - s.tallies[i].risenAt < 400) {
				return true;
			}
		}
		return false;
	}

	private static double best(GamePanel p, BufferedImage img) {
		double b = Double.MAX_VALUE;
		for (int k = 0; k < 3; k++) {
			long t0 = System.nanoTime();
			paint(p, img);
			b = Math.min(b, (System.nanoTime() - t0) / 1e6);
		}
		return b;
	}

	private static void paint(GamePanel p, BufferedImage img) {
		Graphics2D g = img.createGraphics();
		p.printAll(g);
		g.dispose();
	}

	private static double mean(double[] v, int n) {
		double s = 0;
		for (int i = 0; i < n; i++) {
			s += v[i];
		}
		return n == 0 ? 0 : s / n;
	}

	private static double meanL(long[] v, int n) {
		double s = 0;
		for (int i = 0; i < n; i++) {
			s += v[i];
		}
		return n == 0 ? 0 : s / n;
	}

	private static double pct(double[] v, int n, double q) {
		if (n == 0) {
			return 0;
		}
		double[] c = Arrays.copyOf(v, n);
		Arrays.sort(c);
		return c[Math.min(n - 1, (int) Math.floor(q * (n - 1)))];
	}
}
