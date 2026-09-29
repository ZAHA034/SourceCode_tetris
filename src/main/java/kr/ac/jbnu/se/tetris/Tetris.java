package kr.ac.jbnu.se.tetris;

import java.awt.BorderLayout;

import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.SwingUtilities;

/**
 * 애플리케이션 진입점. 창과 하단 상태바를 만들고 {@link Board} 를 붙인다.
 * <p>
 * 생성자에서 상속받은 Swing 메서드(add, setSize 등)를 호출하므로 상속을 막아 둔다(final).
 * 그러지 않으면 하위 클래스가 완전히 초기화되기 전에 this 가 노출된다(this-escape).
 */
public final class Tetris extends JFrame {

	private static final long serialVersionUID = 1L;

	private static final int WINDOW_WIDTH = 200;
	private static final int WINDOW_HEIGHT = 400;

	private final JLabel statusbar;
	private final Board board;

	public Tetris() {
		statusbar = new JLabel(" 0");
		add(statusbar, BorderLayout.SOUTH);

		board = new Board(this);
		add(board);

		setSize(WINDOW_WIDTH, WINDOW_HEIGHT);
		setTitle("Tetris");
		setDefaultCloseOperation(EXIT_ON_CLOSE);
	}

	public JLabel getStatusBar() {
		return statusbar;
	}

	/**
	 * 게임을 시작한다. 예전에는 생성자 안에서 board.start() 를 불렀지만,
	 * 창이 화면에 올라온 뒤에 시작해야 보드가 키 입력 포커스를 확실히 가져간다.
	 */
	public void startGame() {
		board.start();
		board.requestFocusInWindow();
	}

	public static void main(String[] args) {
		// Swing 컴포넌트는 반드시 EDT 에서 만들고 다뤄야 한다.
		// 예전에는 main 스레드에서 바로 만들면서 타이머 콜백과 경합할 여지가 있었다.
		SwingUtilities.invokeLater(() -> {
			Tetris game = new Tetris();
			game.setLocationRelativeTo(null);
			game.setVisible(true);
			game.startGame();
		});
	}
}
