package kr.ac.jbnu.se.tetris.core;

/**
 * 배치 탐색에 쓰는 조작 (RULES 6.1, 14.1). 하드드롭과 홀드는 탐색 간선이 아니라서 여기 없다.
 * <p>
 * 선언 순서가 경로 동점 규칙의 사전식 순서 {@code L < R < CW < CCW < D} 이다(RULES 14.2).
 */
public enum Op {
	L, R, CW, CCW, D;

	public boolean isRotation() {
		return this == CW || this == CCW;
	}

	/**
	 * 이 조작에 대응하는 한 틱의 조작. {@link TimedPlayer.Input#op()} 의 되돌림이다.
	 * <p>
	 * 열거형을 빠짐없이 적어 default 를 두지 않는다: 조작을 새로 더하면 조용히 엉뚱한 값을 돌려주는 대신
	 * 컴파일이 멈춘다 (예전에는 네 곳에 흩어진 switch 가 서로 다르게 — 한쪽은 예외, 한쪽은 D — 굴었다).
	 */
	public TimedPlayer.Input input() {
		return switch (this) {
			case L -> TimedPlayer.Input.L;
			case R -> TimedPlayer.Input.R;
			case CW -> TimedPlayer.Input.CW;
			case CCW -> TimedPlayer.Input.CCW;
			case D -> TimedPlayer.Input.D;
		};
	}
}
