package kr.ac.jbnu.se.tetris.core;

/** 공격 계산 (RULES 9장). 결과는 불변 값 객체다. */
public final class Attack {

	private static final int[] COMBO_BONUS = { 0, 1, 1, 2, 2, 3, 3, 4, 4, 4, 5 };
	/** 규칙 0.3(과제 3번): 지운 줄 수만큼 공격한다. 한 줄을 지우면 상대에게 한 줄. */
	private static final int[] NORMAL = { 0, 1, 2, 3, 4 };
	private static final int[] TSPIN_FULL = { 0, 2, 4, 6 };
	/** mini 는 일반 클리어와 같은 줄 수. 대신 B2B 대상이다. */
	private static final int[] TSPIN_MINI = { 0, 1, 2 };
	private static final int PERFECT_CLEAR_BONUS = 10;

	private final int attack;
	private final int combo;
	private final boolean b2b;

	private Attack(int attack, int combo, boolean b2b) {
		this.attack = attack;
		this.combo = combo;
		this.b2b = b2b;
	}

	/**
	 * 공격의 내역 (화면의 "기본 2 + 콤보 1" 표시용). {@link #total()} 은 언제나 {@link Attack#attack()} 과 같다 —
	 * {@link Attack#compute} 가 이 값을 더해서 공격을 내므로 둘이 어긋날 수 없다.
	 *
	 * @param base         줄 수와 스핀으로 정해지는 기본 공격
	 * @param b2b          B2B 연속 보너스
	 * @param combo        콤보 보너스
	 * @param perfectClear 퍼펙트 클리어 보너스
	 */
	public record Breakdown(int base, int b2b, int combo, int perfectClear) {

		/** 줄을 못 지운 배치: 내역이 전부 0 이다. */
		public static Breakdown none() {
			return new Breakdown(0, 0, 0, 0);
		}

		/** 내역의 합 = 상쇄 전 총 공격 줄 수. */
		public int total() {
			return base + b2b + combo + perfectClear;
		}
	}

	/**
	 * @param combo 블록을 놓기 전 콤보 (없으면 -1)
	 * @param b2b   블록을 놓기 전 B2B 연속 여부
	 */
	public static Attack compute(int combo, boolean b2b, int lines, Spin spin, boolean perfectClear) {
		if (lines == 0) {
			// 줄 없는 배치는 T-spin 이든 아니든 B2B 연속을 끊지 않는다.
			return new Attack(0, -1, b2b);
		}
		return new Attack(breakdown(combo, b2b, lines, spin, perfectClear).total(), combo + 1, b2bEligible(lines, spin));
	}

	/**
	 * 공격의 내역. 인자는 {@link #compute} 와 같다.
	 * <p>
	 * 공식은 여기 한 벌뿐이고 {@code compute} 가 이것을 쓴다. 예전에는 같은 공식이 두 벌이어서 "내역의 합은 언제나 공격과
	 * 같다"는 약속을 지키는 장치가 사람의 주의뿐이었다.
	 */
	public static Breakdown breakdown(int combo, boolean b2b, int lines, Spin spin, boolean perfectClear) {
		if (lines == 0) {
			return Breakdown.none();
		}
		return new Breakdown(base(lines, spin), b2bEligible(lines, spin) && b2b ? 1 : 0,
				COMBO_BONUS[Math.min(combo + 1, COMBO_BONUS.length - 1)], perfectClear ? PERFECT_CLEAR_BONUS : 0);
	}

	/** 줄 수와 스핀으로 정해지는 기본 공격. 스핀을 빠짐없이 적어 새 스핀이 생기면 컴파일이 멈추게 한다. */
	private static int base(int lines, Spin spin) {
		return switch (spin) {
			case FULL -> TSPIN_FULL[lines];
			case MINI -> TSPIN_MINI[lines];
			case NONE -> NORMAL[lines];
		};
	}

	/** 이 배치가 B2B 대상인가: 네 줄이거나 스핀이다 (RULES 9.3). 예전에는 이 식이 글자 그대로 두 곳에 있었다. */
	private static boolean b2bEligible(int lines, Spin spin) {
		return lines == 4 || spin != Spin.NONE;
	}

	/** 상쇄 전 총 공격 줄 수. */
	public int attack() {
		return attack;
	}

	/** 계산 후 콤보. 줄을 못 지웠으면 -1. */
	public int combo() {
		return combo;
	}

	/** 계산 후 B2B 연속 여부. */
	public boolean b2b() {
		return b2b;
	}
}
