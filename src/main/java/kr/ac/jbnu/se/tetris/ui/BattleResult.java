package kr.ac.jbnu.se.tetris.ui;

import java.awt.Color;
import java.awt.Composite;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.geom.AffineTransform;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.util.Locale;

import kr.ac.jbnu.se.tetris.core.GameModel;
import kr.ac.jbnu.se.tetris.core.TimedMatch;
import kr.ac.jbnu.se.tetris.settings.KeyAction;
import kr.ac.jbnu.se.tetris.settings.KeyBindings;

/**
 * 결과 카드 (runs/quality/SPEC.md V9, V10). 진 판은 K.O. 뒤 1초에 뜨고(키는 1.15초부터 받는다), 기권한 판은 바로 뜬다.
 * <ul>
 * <li>제목(승리!/패배/무승부/게임 끝)이 1.25배에서 240ms 에 1배로. 새 기록이면 금색 "새 기록" 꼬리표.</li>
 * <li>끝난 이유 · 시간 · 시드, 그 아래 큰 숫자 한 줄: 사람 대 AI 는 "나 47 : 49 AI" (공격), 혼자 연습은 지운 줄.</li>
 * <li>표: 사람 대 AI 는 두 사람의 값 뒤에 가운데에서 바깥으로 자라는 비교 막대(더 나은 쪽이 진하게), 혼자 연습은 한 줄씩.
 * 줄마다 120 + 40k ms 에 0.5c 아래에서 올라오며 나타나고 숫자는 400ms 동안 세어 올라간다.</li>
 * <li>예측 승률 흐름 (사람 대 AI).</li>
 * <li>고르기: 다시 하기(새 시드) · 같은 판 다시(같은 시드) · 메뉴로. 사용자의 이동 키(←→)로 고르고 다시 하기 키(Enter·R)로
 * 정한다. 메뉴 키(Esc)는 언제나 메뉴로. 마우스로 눌러도 된다.</li>
 * </ul>
 * 카드는 260ms 동안 나타나며 0.94배에서 1배로 커진다. 효과를 끄면 크기는 그대로 두고 옅어지기만 한다.
 */
final class BattleResult {

	/** 진 판에서 결과 카드가 뜨는 때 (판이 끝난 뒤 ms). 그 전에는 K.O. 를 보인다. */
	static final int CARD_DELAY_MS = 1000;
	/** 진 판에서 결과 카드가 키를 받기 시작하는 때 (판이 끝난 뒤 ms): 판 끝에 누르던 키로 넘어가지 않게. */
	static final int KEYS_MS = 1150;
	/** 고르기: 다시 하기 (같은 설정, 새 시드). */
	static final int RETRY = 0;
	/** 고르기: 같은 판 다시 (같은 설정, 같은 시드). */
	static final int SAME = 1;
	/** 고르기: 메뉴로. */
	static final int MENU = 2;
	/** 표의 줄무늬 (짝수 줄 바탕). */
	private static final Color STRIPE = new Color(255, 255, 255, 8);
	/** 고르기 단추의 글 (왼쪽부터). */
	static final String[] CHOICES = { "다시 하기", "같은 판 다시", "메뉴로" };
	/** 카드가 나타나는 시간 (ms). */
	static final int ENTER_MS = 260;
	/** 숫자가 세어 올라가는 시간 (ms). */
	static final int COUNT_MS = 400;

	private BattleResult() {
	}

	/** 결과 카드가 뜨는 때 (판이 끝난 뒤 ms): 진 판은 K.O. 뒤 1초, 기권·오류는 바로. */
	static long cardAt(GameSession s) {
		return s.forfeited() || s.failure() != null ? 0 : CARD_DELAY_MS;
	}

	/** 결과 카드가 키를 받기 시작하는 때 (판이 끝난 뒤 ms). */
	static long keysAt(GameSession s) {
		return s.forfeited() || s.failure() != null ? 0 : KEYS_MS;
	}

	/** 표의 한 줄. {@code lowerBetter} 면 작은 값이 낫다 (받은 줄). */
	private record Row(String label, double a, double b, boolean decimals, boolean lowerBetter) {
	}

	/**
	 * 결과 카드를 그린다.
	 *
	 * @param ms    카드가 뜬 뒤 흐른 시간 (ms)
	 * @param focus 고른 단추 ({@link #RETRY}, {@link #SAME}, {@link #MENU})
	 * @param hits  단추 셋의 자리를 여기에 적는다 (패널 좌표, 마우스용)
	 */
	static void paint(Graphics2D g, GameSession s, int width, int height, int c, long ms, int focus,
			Rectangle2D.Double[] hits, BattleStyle st) {
		boolean vs = s.match.size() == 2;
		double in = Motion.enter(Motion.clamp01(ms / (double) ENTER_MS));
		BattleOverlay.veil(g, width, height, 0.62 * in);
		double w = (vs ? 18 : 13.5) * c;
		double h = (vs ? 19 : 16.6) * c;
		double x = (width - w) / 2;
		double y = (height - h) / 2;
		double cx = x + w / 2;
		boolean motion = st.m() > 0;
		layoutButtons(hits, cx, y + h - 2.55 * c, c, vs);

		AffineTransform saved = g.getTransform();
		Composite base = BattleFx.alpha(g, in);
		Composite card = g.getComposite();
		if (motion && in < 1) {
			double k = 0.94 + 0.06 * in;
			g.translate(cx, y + h / 2);
			g.scale(k, k);
			g.translate(-cx, -(y + h / 2));
		}
		Color tc = titleColor(s.result());
		Theme.card(g, x, y, w, h, 0.9 * c, Theme.SURFACE, Theme.BORDER);
		Theme.glow(g, x, y, w, h, 0.9 * c, tc, 0.7);
		title(g, s, cx, y + 2.3 * c, c, ms, motion, tc, card);
		long sec = s.match.time() / 1000;
		String why = why(s);
		g.setColor(Theme.LABEL);
		Theme.Type.BODY.draw(g, String.format(Locale.ROOT, "%s%s%d:%02d  ·  시드 %d", why, why.isEmpty() ? "" : "  ·  ",
				sec / 60, sec % 60, s.seed), 0.5 * c, cx, y + 3.2 * c, Theme.Align.CENTER);
		double count = Motion.easeOutCubic(Motion.clamp01((ms - 120) / (double) COUNT_MS));
		if (vs) {
			GameSession.PlayerStats a = s.stats(0);
			GameSession.PlayerStats b = s.stats(1);
			hero(g, s, cx, y + 5.6 * c, c, a.attack() * count, b.attack() * count);
			Row[] rows = { new Row("PPS", a.pps(), b.pps(), true, false),
					new Row("APP", app(a), app(b), true, false),
					new Row("지운 줄", a.lines(), b.lines(), false, false),
					new Row("보냄", a.sent(), b.sent(), false, false),
					new Row("받은 줄", a.garbageReceived(), b.garbageReceived(), false, true),
					new Row("최대 콤보", a.maxCombo(), b.maxCombo(), false, false),
					new Row("T-SPIN", a.tspins(), b.tspins(), false, false),
					new Row("테트리스", a.quads(), b.quads(), false, false) };
			table(g, rows, x, w, y + 6.9 * c, c, ms, motion, card);
			if (s.winHistory.size() >= 2) {
				g.setColor(Theme.LABEL);
				Theme.Type.TITLE.draw(g, "예측 승률 흐름", 0.44 * c, x + 1.0 * c, y + 14.15 * c, Theme.Align.LEFT);
				BattleHud.winChart(g, s, s.match.time(), x + 1.0 * c, y + 14.35 * c, w - 2.0 * c, 1.75 * c, true, c);
			}
		} else {
			GameSession.PlayerStats a = s.stats(0);
			soloHero(g, cx, y + 5.6 * c, c, a.lines() * count);
			Row[] rows = { new Row("블록", a.pieces(), 0, false, false), new Row("PPS", a.pps(), 0, true, false),
					new Row("공격", a.attack(), 0, false, false), new Row("APP", app(a), 0, true, false),
					new Row("최대 콤보", a.maxCombo(), 0, false, false), new Row("T-SPIN", a.tspins(), 0, false, false),
					new Row("테트리스", a.quads(), 0, false, false),
					new Row("받은 줄", a.garbageReceived(), 0, false, false) };
			soloTable(g, rows, x, w, y + 6.9 * c, c, ms, motion, card);
		}
		for (int k = 0; k < CHOICES.length; k++) {
			button(g, hits[k], CHOICES[k], k == focus, c);
		}
		KeyBindings keys = s.human.keys();
		Theme.keys(g, new String[][] {
				{ keys.describe(KeyAction.MOVE_LEFT, 1) + " " + keys.describe(KeyAction.MOVE_RIGHT, 1), "고르기" },
				{ keys.describe(KeyAction.RETRY, 1), "확인" }, { keys.describe(KeyAction.MENU, 1), "메뉴로" } }, cx,
				y + h - 0.6 * c, c);
		g.setTransform(saved);
		g.setComposite(base);
	}

	private static Color titleColor(TimedMatch.Result r) {
		return switch (r) {
		case P1 -> Theme.OK;
		case P2 -> Theme.DANGER;
		case DRAW -> Theme.TEXT_DIM;
		default -> Theme.ACCENT;
		};
	}

	private static String titleText(TimedMatch.Result r) {
		return switch (r) {
		case P1 -> "승리!";
		case P2 -> "패배";
		case DRAW -> "무승부";
		default -> "게임 끝";
		};
	}

	/** 제목 (1.25배에서 240ms 에 1배로) 과 새 기록 꼬리표. */
	private static void title(Graphics2D g, GameSession s, double cx, double baseline, int c, long ms, boolean motion,
			Color tc, Composite card) {
		String text = titleText(s.result());
		double k = motion ? 1.25 - 0.25 * Motion.easeOutBack(Motion.clamp01(ms / 240.0)) : 1;
		AffineTransform saved = g.getTransform();
		g.translate(cx, baseline);
		g.scale(k, k);
		g.setColor(tc);
		float tw = Theme.Type.TITLE.draw(g, text, 2.2 * c, 0, 0, Theme.Align.CENTER);
		g.setTransform(saved);
		if (!s.newBest()) {
			return;
		}
		// 새 기록: 240ms 뒤에 튀어나온다
		double u = Motion.clamp01((ms - 240) / 200.0);
		if (u <= 0) {
			return;
		}
		double pk = motion ? 0.6 + 0.4 * Motion.easeOutBack(u) : 1;
		double px = 0.5 * c;
		g.setFont(Theme.font(px, true));
		float lw = Theme.textWidth(g, "새 기록");
		double chipW = lw + 0.9 * c;
		double chipH = 0.9 * c;
		double chipX = cx + tw / 2 + 0.45 * c;
		double chipCy = baseline - 0.78 * c;
		g.translate(chipX + chipW / 2, chipCy);
		g.scale(pk, pk);
		BattleFx.alpha(g, u);
		Theme.card(g, -chipW / 2, -chipH / 2, chipW, chipH, chipH, Theme.GOLD, null);
		Theme.glow(g, -chipW / 2, -chipH / 2, chipW, chipH, chipH, Theme.GOLD, 0.6);
		g.setColor(Theme.BG_TOP);
		Theme.text(g, "새 기록", 0, 0.18 * c, Theme.Align.CENTER);
		g.setTransform(saved);
		g.setComposite(card);
	}

	/** 사람 대 AI 의 큰 숫자 한 줄: "나 47 : 49 AI" (공격), 위에 작은 "공격". */
	private static void hero(Graphics2D g, GameSession s, double cx, double baseline, int c, double a, double b) {
		g.setColor(Theme.LABEL);
		Theme.Type.TITLE.draw(g, "공격", 0.5 * c, cx, baseline - 1.4 * c, Theme.Align.CENTER);
		g.setFont(Theme.display(1.6 * c));
		g.setColor(Theme.TEXT_DIM);
		Theme.text(g, ":", cx, baseline - 0.08 * c, Theme.Align.CENTER);
		g.setColor(Theme.P1);
		float wa = Theme.drawNumber(g, String.valueOf((long) Math.floor(a + 1e-9)), cx - 0.55 * c, baseline,
				Theme.Align.RIGHT);
		g.setColor(Theme.P2);
		float wb = Theme.drawNumber(g, String.valueOf((long) Math.floor(b + 1e-9)), cx + 0.55 * c, baseline,
				Theme.Align.LEFT);
		g.setColor(Theme.P1);
		Theme.Type.TITLE.draw(g, s.name(0), 0.62 * c, cx - 0.55 * c - wa - 0.3 * c, baseline, Theme.Align.RIGHT);
		g.setColor(Theme.P2);
		Theme.Type.TITLE.draw(g, s.name(1), 0.62 * c, cx + 0.55 * c + wb + 0.3 * c, baseline, Theme.Align.LEFT);
	}

	/** 혼자 연습의 큰 숫자 한 줄: 지운 줄. */
	private static void soloHero(Graphics2D g, double cx, double baseline, int c, double lines) {
		g.setColor(Theme.LABEL);
		Theme.Type.TITLE.draw(g, "지운 줄", 0.5 * c, cx, baseline - 1.4 * c, Theme.Align.CENTER);
		g.setFont(Theme.display(1.6 * c));
		g.setColor(Theme.P1);
		Theme.drawNumber(g, String.valueOf((long) Math.floor(lines + 1e-9)), cx, baseline, Theme.Align.CENTER);
	}

	/** 사람 대 AI 의 표: 가운데에 이름, 0.27w·0.73w 에 두 사람의 값, 값 뒤에 가운데에서 바깥으로 자라는 비교 막대. */
	private static void table(Graphics2D g, Row[] rows, double x, double w, double first, int c, long ms,
			boolean motion, Composite card) {
		double step = 0.9 * c;
		double cx = x + w / 2;
		double gap = 1.5 * c;
		double full = w / 2 - gap - 1.1 * c; // 가장 긴 막대도 카드 안쪽 줄무늬 안에서 끝난다
		for (int k = 0; k < rows.length; k++) {
			Row r = rows[k];
			long start = 120 + 40L * k;
			double u = Motion.easeOutCubic(Motion.clamp01((ms - start) / 200.0));
			if (u <= 0) {
				continue;
			}
			double e = Motion.easeOutCubic(Motion.clamp01((ms - start) / (double) COUNT_MS));
			double by = first + k * step + (motion ? 0.5 * c * (1 - u) : 0);
			g.setComposite(card);
			BattleFx.alpha(g, u);
			if (k % 2 == 0) {
				g.setColor(STRIPE);
				g.fill(new RoundRectangle2D.Double(x + 0.8 * c, by - 0.6 * c, w - 1.6 * c, step, 0.3 * c, 0.3 * c));
			}
			int better = r.a() == r.b() ? -1 : (r.a() > r.b()) != r.lowerBetter() ? 0 : 1;
			double sum = r.a() + r.b();
			double barH = 0.5 * c;
			double barY = by - 0.27 * c - barH / 2;
			if (sum > 0) {
				double la = r.a() / sum * full * e;
				double lb = r.b() / sum * full * e;
				g.setColor(Fx.alpha(Theme.P1, better == 0 ? 0.45 : 0.22));
				g.fill(new RoundRectangle2D.Double(cx - gap - la, barY, la, barH, barH, barH));
				g.setColor(Fx.alpha(Theme.P2, better == 1 ? 0.45 : 0.22));
				g.fill(new RoundRectangle2D.Double(cx + gap, barY, lb, barH, barH, barH));
			}
			g.setColor(Theme.LABEL);
			Theme.Type.LABEL.draw(g, r.label(), 0.5 * c, cx, by, Theme.Align.CENTER);
			g.setColor(better == 0 ? Theme.P1 : Theme.TEXT);
			Theme.Type.NUMERIC.draw(g, value(r.a(), r.decimals(), e), 0.75 * c, x + w * 0.27, by, Theme.Align.CENTER);
			g.setColor(better == 1 ? Theme.P2 : Theme.TEXT);
			Theme.Type.NUMERIC.draw(g, value(r.b(), r.decimals(), e), 0.75 * c, x + w * 0.73, by, Theme.Align.CENTER);
		}
		g.setComposite(card);
	}

	/** 혼자 연습의 표: 이름은 왼쪽, 값은 오른쪽. */
	private static void soloTable(Graphics2D g, Row[] rows, double x, double w, double first, int c, long ms,
			boolean motion, Composite card) {
		double step = 0.9 * c;
		for (int k = 0; k < rows.length; k++) {
			Row r = rows[k];
			long start = 120 + 40L * k;
			double u = Motion.easeOutCubic(Motion.clamp01((ms - start) / 200.0));
			if (u <= 0) {
				continue;
			}
			double e = Motion.easeOutCubic(Motion.clamp01((ms - start) / (double) COUNT_MS));
			double by = first + k * step + (motion ? 0.5 * c * (1 - u) : 0);
			g.setComposite(card);
			BattleFx.alpha(g, u);
			if (k % 2 == 0) {
				g.setColor(STRIPE);
				g.fill(new RoundRectangle2D.Double(x + 0.8 * c, by - 0.6 * c, w - 1.6 * c, step, 0.3 * c, 0.3 * c));
			}
			g.setColor(Theme.LABEL);
			Theme.Type.LABEL.draw(g, r.label(), 0.5 * c, x + 1.4 * c, by, Theme.Align.LEFT);
			g.setColor(Theme.TEXT);
			Theme.Type.NUMERIC.draw(g, value(r.a(), r.decimals(), e), 0.75 * c, x + w - 1.4 * c, by, Theme.Align.RIGHT);
		}
		g.setComposite(card);
	}

	/** 세어 올라가는 값: 진행도 e (0~1) 만큼. 소수는 둘째 자리까지. */
	private static String value(double v, boolean decimals, double e) {
		double shown = v * e;
		return decimals ? String.format(Locale.ROOT, "%.2f", shown) : String.valueOf((long) Math.floor(shown + 1e-9));
	}

	/** 블록당 공격. */
	private static double app(GameSession.PlayerStats p) {
		return p.pieces() == 0 ? 0 : (double) p.attack() / p.pieces();
	}

	// ------------------------------------------------------------------ 고르기 단추

	/** 단추 셋의 자리 (가운데 맞춤, 위쪽 {@code top}). 있던 사각형을 고쳐 쓴다. */
	private static void layoutButtons(Rectangle2D.Double[] hits, double cx, double top, int c, boolean vs) {
		double bw = (vs ? 4.6 : 3.95) * c;
		double bh = 1.1 * c;
		double gap = 0.35 * c;
		double left = cx - (3 * bw + 2 * gap) / 2;
		for (int k = 0; k < CHOICES.length; k++) {
			if (hits[k] == null) {
				hits[k] = new Rectangle2D.Double();
			}
			hits[k].setRect(left + k * (bw + gap), top, bw, bh);
		}
	}

	/** 단추 하나: 고른 단추는 강조색 그라데이션과 빛, 나머지는 어두운 바탕에 테두리. */
	private static void button(Graphics2D g, Rectangle2D.Double r, String label, boolean focused, int c) {
		double arc = r.height;
		if (focused) {
			g.setPaint(new GradientPaint((float) r.x, (float) r.y, Theme.ACCENT, (float) r.getMaxX(), (float) r.getMaxY(),
					Theme.ACCENT_2));
			g.fill(new RoundRectangle2D.Double(r.x, r.y, r.width, r.height, arc, arc));
			Theme.glow(g, r.x, r.y, r.width, r.height, arc, Theme.ACCENT_2, 0.8);
			g.setColor(Color.WHITE);
		} else {
			Theme.card(g, r.x, r.y, r.width, r.height, arc, Theme.withAlpha(Theme.BG_TOP, 210), Theme.BORDER);
			g.setColor(Theme.TEXT_DIM);
		}
		Theme.Type.TITLE.draw(g, label, 0.5 * c, r.getCenterX(), r.getCenterY() + 0.18 * c, Theme.Align.CENTER);
	}

	// ------------------------------------------------------------------ 끝난 이유

	/** 결과 카드의 끝난 이유: 기권, 또는 패배 종류 (사람 대 AI 는 나를 기준으로). */
	static String why(GameSession s) {
		if (s.forfeited()) {
			return "기권";
		}
		TimedMatch m = s.match;
		GameModel a = m.player(0).game();
		if (m.size() == 1) {
			return topout(a.topout());
		}
		GameModel b = m.player(1).game();
		if (a.isOver() && b.isOver()) {
			return "동시에 끝남";
		}
		return a.isOver() ? topout(a.topout()) : "상대 " + topout(b.topout());
	}

	private static String topout(GameModel.Topout t) {
		return switch (t) {
		case BLOCK_OUT -> "블록 아웃";
		case LOCK_OUT -> "락 아웃";
		case GARBAGE_OUT -> "가비지 아웃";
		default -> "";
		};
	}
}
