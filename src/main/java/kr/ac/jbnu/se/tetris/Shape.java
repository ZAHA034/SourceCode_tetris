package kr.ac.jbnu.se.tetris;

import java.util.Random;

/**
 * 떨어지는 블록 하나. 블록의 기준점(회전 중심) 대비 상대 좌표 4쌍을 들고 있다.
 * 회전은 자기 자신을 바꾸지 않고 새 {@code Shape} 를 만들어 돌려준다.
 */
public class Shape {

	/** 모든 테트로미노는 4개의 칸으로 이루어진다. */
	public static final int BLOCK_COUNT = 4;

	/**
	 * {@link Tetrominoes} 의 선언 순서와 1:1로 대응하는 상대 좌표 표.
	 * 예전에는 setShape() 안에서 매 호출마다 새로 할당했으나, 값이 고정이므로 static final 로 둔다.
	 */
	private static final int[][][] COORDS_TABLE = {
			{ { 0, 0 }, { 0, 0 }, { 0, 0 }, { 0, 0 } },        // NoShape
			{ { 0, -1 }, { 0, 0 }, { -1, 0 }, { -1, 1 } },     // ZShape
			{ { 0, -1 }, { 0, 0 }, { 1, 0 }, { 1, 1 } },       // SShape
			{ { 0, -1 }, { 0, 0 }, { 0, 1 }, { 0, 2 } },       // LineShape
			{ { -1, 0 }, { 0, 0 }, { 1, 0 }, { 0, 1 } },       // TShape
			{ { 0, 0 }, { 1, 0 }, { 0, 1 }, { 1, 1 } },        // SquareShape
			{ { -1, -1 }, { 0, -1 }, { 0, 0 }, { 0, 1 } },     // LShape
			{ { 1, -1 }, { 0, -1 }, { 0, 0 }, { 0, 1 } } };    // MirroredLShape

	private static final Tetrominoes[] VALUES = Tetrominoes.values();

	/** NoShape 를 제외한 실제 블록 개수. */
	private static final int PLAYABLE_SHAPE_COUNT = VALUES.length - 1;

	private static final Random RANDOM = new Random();

	/** coords[i] = {x, y} */
	private final int[][] coords = new int[BLOCK_COUNT][2];

	private Tetrominoes pieceShape;

	public Shape() {
		applyShape(Tetrominoes.NoShape);
	}

	public void setShape(Tetrominoes shape) {
		applyShape(shape);
	}

	/**
	 * 생성자에서 재정의 가능한 public 메서드를 부르지 않도록(this-escape) 분리한 내부 구현.
	 */
	private void applyShape(Tetrominoes shape) {
		int[][] source = COORDS_TABLE[shape.ordinal()];
		for (int i = 0; i < BLOCK_COUNT; i++) {
			coords[i][0] = source[i][0];
			coords[i][1] = source[i][1];
		}
		pieceShape = shape;
	}

	public void setRandomShape() {
		// 예전 코드: Math.abs(RANDOM.nextInt()) % 7 + 1
		// Math.abs(Integer.MIN_VALUE) 는 오버플로로 음수가 그대로 남아 인덱스가 -1 이 될 수 있었다.
		setShape(VALUES[RANDOM.nextInt(PLAYABLE_SHAPE_COUNT) + 1]);
	}

	public Tetrominoes getShape() {
		return pieceShape;
	}

	public int x(int index) {
		return coords[index][0];
	}

	public int y(int index) {
		return coords[index][1];
	}

	private void setX(int index, int x) {
		coords[index][0] = x;
	}

	private void setY(int index, int y) {
		coords[index][1] = y;
	}

	public int minX() {
		int m = coords[0][0];
		for (int i = 1; i < BLOCK_COUNT; i++) {
			m = Math.min(m, coords[i][0]);
		}
		return m;
	}

	public int minY() {
		int m = coords[0][1];
		for (int i = 1; i < BLOCK_COUNT; i++) {
			m = Math.min(m, coords[i][1]);
		}
		return m;
	}

	/** 반시계 방향으로 90도 돌린 새 Shape. 자기 자신은 바뀌지 않는다. */
	public Shape rotateLeft() {
		if (pieceShape == Tetrominoes.SquareShape) {
			return copy();
		}

		Shape result = new Shape();
		result.pieceShape = pieceShape;
		for (int i = 0; i < BLOCK_COUNT; ++i) {
			result.setX(i, y(i));
			result.setY(i, -x(i));
		}
		return result;
	}

	/** 시계 방향으로 90도 돌린 새 Shape. 자기 자신은 바뀌지 않는다. */
	public Shape rotateRight() {
		if (pieceShape == Tetrominoes.SquareShape) {
			return copy();
		}

		Shape result = new Shape();
		result.pieceShape = pieceShape;
		for (int i = 0; i < BLOCK_COUNT; ++i) {
			result.setX(i, -y(i));
			result.setY(i, x(i));
		}
		return result;
	}

	/**
	 * 정사각형 블록은 회전해도 모양이 같지만, "rotate 는 언제나 새 객체를 돌려준다"는
	 * 규칙을 지키기 위해 복사본을 만든다. (예전에는 this 를 그대로 돌려줬다.)
	 */
	private Shape copy() {
		Shape result = new Shape();
		result.pieceShape = pieceShape;
		for (int i = 0; i < BLOCK_COUNT; ++i) {
			result.setX(i, x(i));
			result.setY(i, y(i));
		}
		return result;
	}
}
