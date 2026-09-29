package kr.ac.jbnu.se.tetris;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;

import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.Timer;

/**
 * 게임판. 보드 상태와 게임 진행, 그리기, 키 입력을 모두 담당한다.
 * <p>
 * 보드는 {@code BOARD_WIDTH * BOARD_HEIGHT} 크기의 1차원 배열이고
 * {@code y * BOARD_WIDTH + x} 로 접근한다. y = 0 이 바닥이며, 그릴 때 위아래를 뒤집는다.
 */
public class Board extends JPanel {

	private static final long serialVersionUID = 1L;

	public static final int BOARD_WIDTH = 10;
	public static final int BOARD_HEIGHT = 22;

	/** 블록이 한 칸 내려가는 주기(ms). */
	private static final int TICK_INTERVAL_MS = 400;

	/**
	 * {@link Tetrominoes} 선언 순서와 대응하는 칸 색상.
	 * 예전에는 drawSquare() 안에서 칸을 그릴 때마다(한 프레임에 최대 220번) 새로 할당했다.
	 */
	private static final Color[] COLORS = { new Color(0, 0, 0), new Color(204, 102, 102),
			new Color(102, 204, 102), new Color(102, 102, 204), new Color(204, 204, 102),
			new Color(204, 102, 204), new Color(102, 204, 204), new Color(218, 170, 0) };

	private final Timer timer;
	private final JLabel statusbar;
	private final Tetrominoes[] board;

	private transient Shape curPiece = new Shape();
	private boolean isFallingFinished = false;
	private boolean isStarted = false;
	private boolean isPaused = false;
	private int numLinesRemoved = 0;
	private int curX = 0;
	private int curY = 0;

	// 타이머 리스너 람다가 this 를 캡처하지만, 부르는 onTick() 이 private 이라 재정의될 수 없고
	// 타이머도 여기서는 시작하지 않으므로 하위 클래스 초기화와 경합할 여지가 없다.
	@SuppressWarnings("this-escape")
	public Board(Tetris parent) {
		statusbar = parent.getStatusBar();
		board = new Tetrominoes[BOARD_WIDTH * BOARD_HEIGHT];
		clearBoard();

		// 타이머는 여기서 시작하지 않는다. 예전 코드는 statusbar/board 를 채우기 전에
		// timer.start() 를 불러서, 초기화가 끝나기 전에 콜백이 돌 수 있었다.
		timer = new Timer(TICK_INTERVAL_MS, event -> onTick());

		setFocusable(true);
		addKeyListener(new TAdapter());
	}

	// ---------------------------------------------------------------- 게임 진행

	/** 타이머가 한 번 울릴 때마다 하는 일. 예전에는 public actionPerformed() 로 노출돼 있었다. */
	private void onTick() {
		if (isFallingFinished) {
			isFallingFinished = false;
			newPiece();
		} else {
			oneLineDown();
		}
	}

	public void start() {
		if (isPaused) {
			return;
		}

		isStarted = true;
		isFallingFinished = false;
		numLinesRemoved = 0;
		clearBoard();
		statusbar.setText(String.valueOf(numLinesRemoved));

		newPiece();
		timer.start();
	}

	private void pause() {
		if (!isStarted) {
			return;
		}

		isPaused = !isPaused;
		if (isPaused) {
			timer.stop();
			statusbar.setText("paused");
		} else {
			timer.start();
			statusbar.setText(String.valueOf(numLinesRemoved));
		}
		repaint();
	}

	private void newPiece() {
		curPiece.setRandomShape();
		// 예전에는 BOARD_WIDTH / 2 + 1 (= 6) 이라 생성 위치가 중앙보다 오른쪽으로 치우쳤다.
		curX = BOARD_WIDTH / 2;
		curY = BOARD_HEIGHT - 1 + curPiece.minY();

		if (!tryMove(curPiece, curX, curY)) {
			curPiece.setShape(Tetrominoes.NoShape);
			timer.stop();
			isStarted = false;
			statusbar.setText("game over");
		}
	}

	private void oneLineDown() {
		if (!tryMove(curPiece, curX, curY - 1)) {
			pieceDropped();
		}
	}

	private void dropDown() {
		int newY = curY;
		// 예전에는 한 칸마다 tryMove() 를 불러 매번 repaint() 했다. 이제 착지 지점만 계산한다.
		while (newY > 0 && canMove(curPiece, curX, newY - 1)) {
			--newY;
		}
		curY = newY;
		pieceDropped();
	}

	private void pieceDropped() {
		for (int i = 0; i < Shape.BLOCK_COUNT; ++i) {
			int x = curX + curPiece.x(i);
			int y = curY - curPiece.y(i);
			board[(y * BOARD_WIDTH) + x] = curPiece.getShape();
		}

		removeFullLines();

		// 줄을 지웠으면 다음 타이머 틱에서 새 블록을 낸다(잠깐 멈춘 듯한 효과).
		if (!isFallingFinished) {
			newPiece();
		}
	}

	// ------------------------------------------------------------- 이동과 충돌

	/** 부작용 없는 순수 검사: 주어진 모양을 (newX, newY) 에 놓을 수 있는지만 본다. */
	private boolean canMove(Shape piece, int newX, int newY) {
		for (int i = 0; i < Shape.BLOCK_COUNT; ++i) {
			int x = newX + piece.x(i);
			int y = newY - piece.y(i);
			if (x < 0 || x >= BOARD_WIDTH || y < 0 || y >= BOARD_HEIGHT) {
				return false;
			}
			if (shapeAt(x, y) != Tetrominoes.NoShape) {
				return false;
			}
		}
		return true;
	}

	/** 놓을 수 있으면 현재 상태를 실제로 갱신하고 다시 그린다. */
	private boolean tryMove(Shape newPiece, int newX, int newY) {
		if (!canMove(newPiece, newX, newY)) {
			return false;
		}

		curPiece = newPiece;
		curX = newX;
		curY = newY;
		repaint();
		return true;
	}

	// -------------------------------------------------------------- 보드 상태

	private Tetrominoes shapeAt(int x, int y) {
		return board[(y * BOARD_WIDTH) + x];
	}

	private void clearBoard() {
		for (int i = 0; i < BOARD_HEIGHT * BOARD_WIDTH; ++i) {
			board[i] = Tetrominoes.NoShape;
		}
	}

	private boolean isLineFull(int y) {
		for (int x = 0; x < BOARD_WIDTH; ++x) {
			if (shapeAt(x, y) == Tetrominoes.NoShape) {
				return false;
			}
		}
		return true;
	}

	private void removeFullLines() {
		int numFullLines = 0;

		for (int i = BOARD_HEIGHT - 1; i >= 0; --i) {
			if (!isLineFull(i)) {
				continue;
			}

			++numFullLines;

			// i 위쪽 줄을 한 칸씩 끌어내린다.
			for (int k = i; k < BOARD_HEIGHT - 1; ++k) {
				for (int j = 0; j < BOARD_WIDTH; ++j) {
					board[(k * BOARD_WIDTH) + j] = shapeAt(j, k + 1);
				}
			}
			// 예전 코드에 없던 부분: 맨 윗줄을 비운다. 안 비우면 그 줄 내용이 복제된다.
			for (int j = 0; j < BOARD_WIDTH; ++j) {
				board[((BOARD_HEIGHT - 1) * BOARD_WIDTH) + j] = Tetrominoes.NoShape;
			}
		}

		if (numFullLines > 0) {
			numLinesRemoved += numFullLines;
			statusbar.setText(String.valueOf(numLinesRemoved));
			isFallingFinished = true;
			curPiece.setShape(Tetrominoes.NoShape);
			repaint();
		}
	}

	// ------------------------------------------------------------------ 그리기

	private int squareWidth() {
		return (int) getSize().getWidth() / BOARD_WIDTH;
	}

	private int squareHeight() {
		return (int) getSize().getHeight() / BOARD_HEIGHT;
	}

	/**
	 * 예전에는 paint() 를 재정의했다. Swing 에서는 paintComponent() 를 쓰는 것이 맞다.
	 * paint() 는 테두리와 자식 컴포넌트 그리기까지 함께 맡고 있어 재정의 대상이 아니다.
	 */
	@Override
	protected void paintComponent(Graphics g) {
		super.paintComponent(g);

		Dimension size = getSize();
		int boardTop = (int) size.getHeight() - BOARD_HEIGHT * squareHeight();

		for (int i = 0; i < BOARD_HEIGHT; ++i) {
			for (int j = 0; j < BOARD_WIDTH; ++j) {
				Tetrominoes shape = shapeAt(j, BOARD_HEIGHT - i - 1);
				if (shape != Tetrominoes.NoShape) {
					drawSquare(g, j * squareWidth(), boardTop + i * squareHeight(), shape);
				}
			}
		}

		if (curPiece.getShape() != Tetrominoes.NoShape) {
			for (int i = 0; i < Shape.BLOCK_COUNT; ++i) {
				int x = curX + curPiece.x(i);
				int y = curY - curPiece.y(i);
				drawSquare(g, x * squareWidth(), boardTop + (BOARD_HEIGHT - y - 1) * squareHeight(),
						curPiece.getShape());
			}
		}
	}

	private void drawSquare(Graphics g, int x, int y, Tetrominoes shape) {
		Color color = COLORS[shape.ordinal()];
		int width = squareWidth();
		int height = squareHeight();

		g.setColor(color);
		g.fillRect(x + 1, y + 1, width - 2, height - 2);

		g.setColor(color.brighter());
		g.drawLine(x, y + height - 1, x, y);
		g.drawLine(x, y, x + width - 1, y);

		g.setColor(color.darker());
		g.drawLine(x + 1, y + height - 1, x + width - 1, y + height - 1);
		g.drawLine(x + width - 1, y + height - 1, x + width - 1, y + 1);
	}

	// ------------------------------------------------------------------ 키 입력

	private class TAdapter extends KeyAdapter {
		@Override
		public void keyPressed(KeyEvent e) {
			if (!isStarted || curPiece.getShape() == Tetrominoes.NoShape) {
				return;
			}

			int keycode = e.getKeyCode();

			// 예전 코드는 getKeyCode() 를 문자 리터럴 'p'/'d' 와 비교했다.
			// 'p'(112) 는 F1, 'd'(100) 은 넘패드 4 의 키코드라서 소문자 입력이 먹지 않았다.
			if (keycode == KeyEvent.VK_P) {
				pause();
				return;
			}

			if (isPaused) {
				return;
			}

			switch (keycode) {
			case KeyEvent.VK_LEFT:
				tryMove(curPiece, curX - 1, curY);
				break;
			case KeyEvent.VK_RIGHT:
				tryMove(curPiece, curX + 1, curY);
				break;
			case KeyEvent.VK_DOWN:
				tryMove(curPiece.rotateRight(), curX, curY);
				break;
			case KeyEvent.VK_UP:
				tryMove(curPiece.rotateLeft(), curX, curY);
				break;
			case KeyEvent.VK_SPACE:
				dropDown();
				break;
			case KeyEvent.VK_D:
				oneLineDown();
				break;
			default:
				break;
			}
		}
	}
}
