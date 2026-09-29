package kr.ac.jbnu.se.tetris.core;

/** T-spin 판정 결과 (RULES 8장). JSON 에서는 소문자 이름을 쓴다. */
public enum Spin {
	NONE, MINI, FULL;

	public String json() {
		return name().toLowerCase();
	}

	public static Spin fromJson(String s) {
		return valueOf(s.toUpperCase());
	}
}
