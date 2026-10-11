package kr.ac.jbnu.se.tetris.ui;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Shape;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.util.List;
import java.util.Locale;

import kr.ac.jbnu.se.tetris.core.GameModel;
import kr.ac.jbnu.se.tetris.core.TimedMatch;
import kr.ac.jbnu.se.tetris.settings.UserSettings;

/**
 * 대전 화면의 움직이지 않는 글자 (runs/quality/SPEC.md V2, V11): 위 띠(시계, 속도 단계, 딥러닝 예측 승률 막대와 흐름, 크게
 * 움직였을 때의 알림)와 보드 위 이름표. 숫자는 고정 폭으로 그려 바뀌어도 옆으로 흔들리지 않는다. 승률 막대는 실제 값을
 * τ = 180ms 로 부드럽게 따라간다(프레임 간격과 무관, {@link Motion#damp}). 그 따라가는 값만 상태로 갖는다(대전 화면 하나에 하나).
 */
final class BattleHud {

	/** 승률 막대가 실제 값을 따라가는 시간 상수 (ms). */
	static final int WIN_BAR_TAU_MS = 180;

	private GameSession shownFor; // 아래 값이 어느 판의 것인가
	private double shownP = Double.NaN; // 화면에 보이는 예측 승률
	private long shownAt; // 그 값의 효과 시각 (ms)

	/** 위 띠: 시계, 속도 단계, 예측 승률 막대와 흐름, 크게 움직였을 때의 알림. */
	void paint(Graphics2D g, GameSession s, int width, int c, int y0, long now) {
		TimedMatch m = s.match;
		double cx = width / 2.0;
		long sec = m.time() / 1000;
		g.setColor(Theme.TEXT);
		g.setFont(Theme.numeric(1.15 * c));
		Theme.drawNumber(g, String.format(Locale.ROOT, "%d:%02d", sec / 60, sec % 60), cx, y0 + 1.0 * c,
				Theme.Align.CENTER);
		if (m.gravityLevel() >= 0) {
			g.setColor(Theme.TEXT_DIM);
			Theme.Type.BODY.draw(g, "속도 " + (m.gravityLevel() + 1) + "단계", 0.46 * c, cx, y0 + 1.5 * c,
					Theme.Align.CENTER);
		}
		double p = s.p1Win();
		if (m.size() < 2 || Double.isNaN(p)) {
			return;
		}
		// 블록이 놓일 때마다 값이 순간 이동하지 않게 τ = 180ms 로 따라간다 (판이 끝난 뒤에도 세션 시계로 마저 간다)
		if (shownFor != s || Double.isNaN(shownP)) {
			shownFor = s;
			shownP = p;
		} else {
			shownP = Motion.damp(shownP, p, now - shownAt, WIN_BAR_TAU_MS);
		}
		shownAt = now;
		double q = shownP;
		double w = 13 * c;
		double h = 0.62 * c;
		double x = cx - w / 2;
		double y = y0 + 2.22 * c;
		Shape track = new RoundRectangle2D.Double(x, y, w, h, h, h);
		g.setColor(Theme.P2);
		g.fill(track);
		Shape old = g.getClip();
		g.clip(new Rectangle2D.Double(x, y, w * q, h));
		g.setColor(Theme.P1);
		g.fill(track);
		g.setClip(old);
		g.setColor(new Color(255, 255, 255, 210)); // 50% 눈금
		g.fill(new Rectangle2D.Double(cx - 1, y - 0.12 * c, 2, h + 0.24 * c));
		// "나 58%" · "42% AI": % 는 큰 숫자, 이름은 같은 기준선의 작은 굵은 글자
		double base = y + h * 0.95;
		String left = Math.round(100 * q) + "%";
		String right = Math.round(100 * (1 - q)) + "%";
		g.setFont(Theme.display(1.1 * c));
		g.setColor(Theme.P1);
		float wl = Theme.drawNumber(g, left, x - 0.3 * c, base, Theme.Align.RIGHT);
		Theme.Type.TITLE.draw(g, s.name(0), 0.62 * c, x - 0.3 * c - wl - 0.18 * c, base, Theme.Align.RIGHT);
		g.setFont(Theme.display(1.1 * c));
		g.setColor(Theme.P2);
		float wr = Theme.drawNumber(g, right, x + w + 0.3 * c, base, Theme.Align.LEFT);
		Theme.Type.TITLE.draw(g, s.name(1), 0.62 * c, x + w + 0.3 * c + wr + 0.18 * c, base, Theme.Align.LEFT);
		g.setColor(Theme.LABEL);
		Theme.Type.BODY.draw(g, "딥러닝 예측 승률", 0.44 * c, cx, y - 0.24 * c, Theme.Align.CENTER);
		winChart(g, s, m.time(), x, y + h + 0.2 * c, w, 0.55 * c, false, c);
		long age = m.time() - s.swingAt;
		if (!s.over() && age >= 0 && age < 1600) { // 크게 움직였을 때: "AI ▲ 12%p · AI 공격 3줄"
			swing(g, s, age, x, y + h + 0.15 * c, w, c);
		}
	}

	private static void swing(Graphics2D g, GameSession s, long age, double x, double chipY, double w, int c) {
		boolean p1Gains = s.swingDelta > 0;
		String text = s.name(p1Gains ? 0 : 1) + " ▲ " + Math.round(Math.abs(s.swingDelta) * 100) + "%p"
				+ (s.swingCause.isEmpty() ? "" : " · " + s.swingCause);
		int alpha = age > 1200 ? (int) (255 * (1600 - age) / 400.0) : 255;
		Color col = p1Gains ? Theme.P1 : Theme.P2;
		g.setFont(Theme.font(Math.max(12, 0.46 * c), true));
		FontMetrics fm = g.getFontMetrics();
		double cw = fm.stringWidth(text) + 0.8 * c;
		double ch = fm.getHeight() + 0.1 * c;
		double chipX = p1Gains ? x : x + w - cw;
		Theme.card(g, chipX, chipY, cw, ch, ch, Theme.withAlpha(Theme.BG_TOP, alpha * 230 / 255),
				Theme.withAlpha(col, alpha));
		g.setColor(Theme.withAlpha(col, alpha));
		g.drawString(text, (float) (chipX + 0.4 * c), (float) (chipY + ch / 2 + fm.getAscent() / 2.8));
	}

	// ------------------------------------------------------------------ 이름표

	/**
	 * 보드 위 이름과 꼬리표: 나(P1) / AI(난이도, AI 속도를 바꿨으면 "중급 · AI 속도 80%", 페르소나, 기준 AI) / 연습(방해 줄).
	 * 이긴 보드는 이름 바로 뒤에 금색 "WIN". AI 가 생각하는 동안 차오르는 고리.
	 */
	static void name(Graphics2D g, GameSession s, int i, int x, int baseline, int c, Color pc, boolean won) {
		boolean solo = s.match.size() == 1;
		String name = s.name(i);
		g.setFont(Theme.font(0.66 * c, true));
		g.setColor(Theme.TEXT);
		g.drawString(name, x, baseline);
		int cx = x + g.getFontMetrics().stringWidth(name) + (int) Math.round(0.35 * c);
		double fpx = 0.38 * c;
		int gap = (int) (0.2 * c);
		if (won) {
			cx += winChip(g, cx, baseline, c) + gap;
		}
		Color chipBg = Theme.withAlpha(pc, 50);
		GameSession.Seat seat = s.seat(i);
		if (solo) {
			GameModel.Scheduler sc = s.settings.scheduler();
			Theme.chip(g, sc == GameModel.Scheduler.NONE ? "방해 줄 없음" : sc == GameModel.Scheduler.S_3 ? "방해 줄 조금씩" : "방해 줄 섞어서",
					cx, baseline - 2, fpx, pc, chipBg);
			return;
		}
		if (seat == null) {
			Theme.chip(g, "P1", cx, baseline - 2, fpx, pc, chipBg);
			return;
		}
		String level = seat.difficulty().name();
		if (s.aiSpeed() != UserSettings.DEFAULT_AI_SPEED) { // AI 속도를 바꾼 판: "중급 · AI 속도 80%"
			level += " · AI 속도 " + s.aiSpeed() + "%";
		}
		cx += Theme.chip(g, level, cx, baseline - 2, fpx, pc, chipBg) + gap;
		// 페르소나 꼬리표: 학습한 페르소나일 때만
		boolean persona = seat.difficulty().personas() && seat.persona() != null;
		if (persona && seat.persona().model() != null) {
			cx += Theme.chip(g, seat.persona().name(), cx, baseline - 2, fpx, Theme.TEXT_DIM,
					Theme.withAlpha(Theme.TEXT_DIM, 40)) + gap;
		}
		if (s.notice(i)) { // 판 도중 모델 오류로 막 바뀌었다
			cx += Theme.chip(g, "기준 AI로 바뀜", cx, baseline - 2, fpx, Theme.BG_TOP, Theme.withAlpha(Theme.WARN, 230)) + gap;
		} else if (s.baseline(i)) {
			cx += Theme.chip(g, "기준 AI", cx, baseline - 2, fpx, Theme.WARN, Theme.withAlpha(Theme.WARN, 45)) + gap;
		}
		double think = s.think(i);
		if (think >= 0 && !s.over()) { // AI 가 새 블록을 보고 생각하는 동안 차오르는 고리
			double r = 0.27 * c;
			double ox = cx + r;
			double oy = baseline - 0.27 * c - r * 0.2;
			java.awt.Stroke old = g.getStroke();
			g.setStroke(new BasicStroke(Math.max(2f, c / 11f), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
			g.setColor(Theme.withAlpha(pc, 60));
			g.draw(new Ellipse2D.Double(ox - r, oy - r, 2 * r, 2 * r));
			g.setColor(pc);
			g.draw(new Arc2D.Double(ox - r, oy - r, 2 * r, 2 * r, 90, -360 * think, Arc2D.OPEN));
			g.setStroke(old);
		}
	}

	/** 이긴 보드의 "WIN" 꼬리표: Barlow Black 0.6c, 금색 바탕에 어두운 글자 (SPEC V9). 너비를 돌려준다. */
	private static int winChip(Graphics2D g, int x, int baseline, int c) {
		g.setFont(Theme.tracked(Theme.display(0.6 * c), 0.06));
		float tw = Theme.textWidth(g, "WIN");
		int padX = (int) Math.round(0.28 * c);
		int w = Math.round(tw) + 2 * padX;
		int h = (int) Math.round(0.72 * c);
		int y = baseline - (int) Math.round(0.6 * c);
		Theme.card(g, x, y, w, h, h, Theme.GOLD, null);
		g.setColor(Theme.BG_TOP);
		Theme.text(g, "WIN", x + w / 2.0, y + h / 2.0 + 0.21 * c, Theme.Align.CENTER);
		return w;
	}

	// ------------------------------------------------------------------ 예측 승률 흐름

	/**
	 * 예측 승률의 흐름: 가운데 줄(50%)보다 위는 P1 색, 아래는 P2 색으로 채운다. 결과 화면에서는 크게({@code labels}), 위 띠에서는
	 * 작게 그린다.
	 */
	static void winChart(Graphics2D g, GameSession s, long end, double x, double y, double w, double h, boolean labels,
			int c) {
		List<double[]> history = s.winHistory;
		if (history.size() < 2 || end <= 0) {
			return;
		}
		Path2D.Double line = new Path2D.Double();
		Path2D.Double area = new Path2D.Double();
		double mid = y + h / 2;
		area.moveTo(x, mid);
		boolean first = true;
		for (double[] pt : history) {
			double px = x + w * Math.min(1, pt[0] / end);
			double py = y + h * (1 - pt[1]);
			if (first) {
				line.moveTo(px, py);
				first = false;
			} else {
				line.lineTo(px, py);
			}
			area.lineTo(px, py);
		}
		double lastY = y + h * (1 - history.get(history.size() - 1)[1]);
		line.lineTo(x + w, lastY);
		area.lineTo(x + w, lastY);
		area.lineTo(x + w, mid);
		area.closePath();
		Shape old = g.getClip();
		g.clip(new Rectangle2D.Double(x, y, w, h / 2));
		g.setColor(Theme.withAlpha(Theme.P1, 70));
		g.fill(area);
		g.setClip(old);
		g.clip(new Rectangle2D.Double(x, mid, w, h / 2));
		g.setColor(Theme.withAlpha(Theme.P2, 70));
		g.fill(area);
		g.setClip(old);
		g.setColor(Theme.withAlpha(Theme.TEXT_FAINT, 160));
		java.awt.Stroke oldStroke = g.getStroke();
		g.setStroke(new BasicStroke(1f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND, 1f, new float[] { 4f, 4f }, 0f));
		g.draw(new Line2D.Double(x, mid, x + w, mid));
		g.setStroke(new BasicStroke(labels ? 2.2f : 1.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.setColor(Theme.TEXT);
		g.draw(line);
		g.setStroke(oldStroke);
		if (labels) { // 흐름 선이 글자를 지나가도 읽히게 카드 색 바탕을 깐다
			g.setFont(Theme.font(Math.max(12, 0.44 * c), false));
			chartLabel(g, s.name(0) + " 100%", x + 0.15 * c, y + 0.45 * c, false, c);
			chartLabel(g, s.name(1) + " 100%", x + 0.15 * c, y + h - 0.15 * c, false, c);
			chartLabel(g, "50%", x + w - 0.15 * c, mid - 0.12 * c, true, c);
		}
	}

	/** 흐름 그래프 안의 작은 글자: 카드 색 바탕 위에 라벨 색으로. {@code right} 면 x 가 오른쪽 끝이다. */
	private static void chartLabel(Graphics2D g, String text, double x, double baseline, boolean right, int c) {
		FontMetrics fm = g.getFontMetrics();
		double w = fm.stringWidth(text);
		double left = right ? x - w : x;
		double pad = 0.12 * c;
		g.setColor(Theme.withAlpha(Theme.SURFACE, 215));
		g.fill(new RoundRectangle2D.Double(left - pad, baseline - fm.getAscent() * 0.8 - pad / 2, w + 2 * pad,
				fm.getAscent() * 0.8 + fm.getDescent() * 0.5 + pad, pad * 2, pad * 2));
		g.setColor(Theme.LABEL);
		g.drawString(text, (float) left, (float) baseline);
	}
}
