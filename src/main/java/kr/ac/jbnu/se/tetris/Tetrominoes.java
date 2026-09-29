package kr.ac.jbnu.se.tetris;

/**
 * 테트로미노 종류. {@code NoShape} 는 "빈 칸"을 뜻한다.
 * <p>
 * 주의: 선언 순서(ordinal)를 {@link Shape} 의 좌표 표와 {@code Board} 의 색상 표가
 * 배열 인덱스로 사용한다. 순서를 바꾸거나 중간에 새 값을 끼워넣으면 두 표도 같이 고쳐야 한다.
 */
public enum Tetrominoes {
	NoShape, ZShape, SShape, LineShape, TShape, SquareShape, LShape, MirroredLShape
}
