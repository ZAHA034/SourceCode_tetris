package kr.ac.jbnu.se.tetris.fixture;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import kr.ac.jbnu.se.tetris.core.Attack;
import kr.ac.jbnu.se.tetris.core.GarbageQueue;
import kr.ac.jbnu.se.tetris.core.Grid;
import kr.ac.jbnu.se.tetris.core.Locking;
import kr.ac.jbnu.se.tetris.core.Movement;
import kr.ac.jbnu.se.tetris.core.Op;
import kr.ac.jbnu.se.tetris.core.PieceState;
import kr.ac.jbnu.se.tetris.core.PieceType;
import kr.ac.jbnu.se.tetris.core.PlacementFinder;
import kr.ac.jbnu.se.tetris.core.SevenBag;
import kr.ac.jbnu.se.tetris.core.Spin;
import kr.ac.jbnu.se.tetris.core.SplitMix64;

/**
 * fixtures/ 아래 모든 픽스처를 core 규칙 엔진으로 돌려 본다 (docs/FIXTURES.md 6장).
 * <p>
 * 빌드 도구가 정해지기 전까지 쓰는 임시 러너다. Gradle 이 들어오면 JUnit 5 {@code @TestFactory} 로 옮긴다.
 * 실행: {@code tools/run-fixtures.ps1}. 실패가 하나라도 있으면 종료 코드 1.
 */
public final class FixtureRunner {

	static final String RULES_VERSION = "0.2";

	/** 사례 하나의 실패. 메시지에 기대값과 실제값을 담는다. */
	static final class Mismatch extends RuntimeException {
		private static final long serialVersionUID = 1L;

		Mismatch(String msg) {
			super(msg);
		}
	}

	private int passed;
	private final List<String> failures = new ArrayList<>();

	public static void main(String[] args) throws IOException {
		Path root = Path.of(args.length > 0 ? args[0] : "fixtures");
		FixtureRunner runner = new FixtureRunner();
		List<Path> files;
		try (Stream<Path> s = Files.walk(root)) {
			files = s.filter(p -> p.toString().endsWith(".json")).sorted().collect(Collectors.toList());
		}
		for (Path f : files) {
			runner.runFile(root.relativize(f).toString().replace('\\', '/'), f);
		}
		System.out.println();
		System.out.printf("통과 %d, 실패 %d (파일 %d개)%n", runner.passed, runner.failures.size(), files.size());
		for (String f : runner.failures) {
			System.out.println("  실패: " + f);
		}
		System.exit(runner.failures.isEmpty() ? 0 : 1);
	}

	@SuppressWarnings("unchecked")
	private void runFile(String name, Path file) throws IOException {
		Map<String, Object> doc = (Map<String, Object>) MiniJson.parse(Files.readString(file, StandardCharsets.UTF_8));
		String version = str(doc, "rules_version");
		String type = str(doc, "type");
		if (!RULES_VERSION.equals(version)) {
			failures.add(name + ": rules_version " + version + " ≠ " + RULES_VERSION);
			return;
		}
		for (Object o : (List<Object>) doc.get("cases")) {
			Map<String, Object> c = (Map<String, Object>) o;
			String id = name + " > " + str(c, "id");
			try {
				switch (type) {
				case "rng":
					rng(c);
					break;
				case "rotation":
					rotation(c);
					break;
				case "tspin":
					tspin(c);
					break;
				case "attack":
					attack(c);
					break;
				case "garbage":
					garbage(c);
					break;
				case "placement":
					placement(c);
					break;
				case "topout":
					topout(c);
					break;
				default:
					// 모르는 형식을 조용히 건너뛰지 않는다 (FIXTURES.md 6장).
					throw new Mismatch("모르는 type: " + type);
				}
				passed++;
				System.out.println("  통과 " + id);
			} catch (RuntimeException e) {
				// Mismatch 와, 엔진이 던진 예외(배열 범위 등) 모두 이 사례의 실패로 기록한다.
				failures.add(id + " — " + e.getMessage());
				System.out.println("  실패 " + id + " — " + e.getMessage());
			}
		}
	}

	// ------------------------------------------------------------------ 형식별 검사

	private void rng(Map<String, Object> c) {
		String kind = str(c, "kind");
		switch (kind) {
		case "splitmix_raw": {
			SplitMix64 r = new SplitMix64(Long.parseUnsignedLong(str(c, "state")));
			checkUnsignedOutputs(r, list(c, "expect_next"));
			break;
		}
		case "stream_first": {
			SplitMix64 r = SplitMix64.stream(num(c, "seed"), (int) num(c, "stream"));
			checkUnsignedOutputs(r, list(c, "expect_next"));
			break;
		}
		case "bag_sequence": {
			String expected = str(c, "expect").replace(" ", "");
			SevenBag bag = new SevenBag(num(c, "seed"));
			StringBuilder actual = new StringBuilder();
			for (int i = 0; i < expected.length(); i++) {
				actual.append(bag.next().letter());
			}
			eq("가방 순서", expected, actual.toString());
			break;
		}
		case "garbage_holes": {
			SplitMix64 r = SplitMix64.stream(num(c, "seed"), (int) num(c, "stream"));
			GarbageQueue q = new GarbageQueue(r);
			List<Object> expected = list(c, "expect");
			for (int i = 0; i < expected.size(); i++) {
				q.receive(1);
			}
			List<Long> holes = q.chunks().stream().map(ch -> (long) ch.hole()).collect(Collectors.toList());
			eq("구멍 열", expected, holes);
			break;
		}
		case "scheduler_mix": {
			SplitMix64 r = SplitMix64.stream(num(c, "seed"), SplitMix64.STREAM_SCHEDULER);
			List<Object> expected = list(c, "expect");
			List<Long> lines = new ArrayList<>();
			for (int i = 0; i < expected.size(); i++) {
				lines.add((long) (2 + r.nextInt(3)));
			}
			eq("S-mix 줄 수", expected, lines);
			break;
		}
		default:
			throw new Mismatch("모르는 rng kind: " + kind);
		}
	}

	private static void checkUnsignedOutputs(SplitMix64 r, List<Object> expected) {
		List<String> actual = new ArrayList<>();
		for (int i = 0; i < expected.size(); i++) {
			actual.add(Long.toUnsignedString(r.next()));
		}
		eq("출력", expected, actual);
	}

	private void rotation(Map<String, Object> c) {
		Grid grid = board(c, "board_bottom");
		PieceState s = state(map(c, "start"));
		requireFits(grid, s);
		Map<String, Object> expect = map(c, "expect");
		boolean expectUnchanged = Boolean.TRUE.equals(expect.get("unchanged"));
		for (Object o : list(c, "ops")) {
			Op op = Op.valueOf((String) o);
			PieceState next = Movement.apply(grid, s, op);
			if (expectUnchanged) {
				if (next != null) {
					throw new Mismatch(op + " 가 실패해야 하는데 " + describe(next) + " 로 성공");
				}
				continue;
			}
			if (next == null) {
				throw new Mismatch(op + " 가 " + describe(s) + " 에서 실패");
			}
			s = next;
		}
		if (expectUnchanged) {
			return;
		}
		eq("rotation", num(expect, "rotation"), (long) s.rotation());
		eq("x", num(expect, "x"), (long) s.x());
		eq("y", num(expect, "y"), (long) s.y());
		eq("last_kick", num(expect, "last_kick"), (long) s.kick());
	}

	private void tspin(Map<String, Object> c) {
		Grid grid = board(c, "board_bottom");
		PieceType type = PieceType.valueOf(str(c, "piece"));
		PieceState s = "spawn".equals(c.get("start")) ? PieceState.spawn(type) : state(map(c, "start"));
		requireFits(grid, s);
		Locking.Outcome out = null;
		for (Object o : list(c, "ops")) {
			String op = (String) o;
			if (out != null) {
				throw new Mismatch("HD 뒤에 조작이 더 있음");
			}
			if (op.equals("HD")) {
				out = Locking.lock(grid, Movement.hardDrop(grid, s));
				continue;
			}
			PieceState next = Movement.apply(grid, s, Op.valueOf(op));
			if (next == null) {
				throw new Mismatch(op + " 가 " + describe(s) + " 에서 실패");
			}
			s = next;
		}
		if (out == null) {
			throw new Mismatch("ops 가 HD 로 끝나지 않음");
		}
		Map<String, Object> expect = map(c, "expect");
		eq("locked_cells", cellsText(list(expect, "locked_cells")), cellsText(out.cells()));
		eq("spin", str(expect, "spin"), out.spin().json());
		eq("lines", num(expect, "lines"), (long) out.lines());
		if (expect.containsKey("board_bottom") || expect.containsKey("board_top")) {
			eqBoard(board(expect, "board_bottom"), grid);
		}
	}

	private void attack(Map<String, Object> c) {
		Map<String, Object> before = map(c, "before");
		Map<String, Object> ev = map(c, "event");
		Map<String, Object> expect = map(c, "expect");
		Attack a = Attack.compute((int) num(before, "combo"), bool(before, "b2b"), (int) num(ev, "lines"),
				Spin.fromJson(str(ev, "spin")), bool(ev, "perfect_clear"));
		eq("attack", num(expect, "attack"), (long) a.attack());
		eq("combo", num(expect, "combo"), (long) a.combo());
		eq("b2b", bool(expect, "b2b"), a.b2b());
	}

	private void garbage(Map<String, Object> c) {
		Map<String, Object> action = map(c, "action");
		Map<String, Object> expect = map(c, "expect");
		String kind = str(action, "type");
		GarbageQueue q;
		if (kind.equals("receive")) {
			int stream = (int) num(action, "player") == 1 ? SplitMix64.STREAM_GARBAGE_P1 : SplitMix64.STREAM_GARBAGE_P2;
			if (action.get("prev_hole") != null) {
				throw new Mismatch("prev_hole 지정은 아직 러너가 지원하지 않음");
			}
			q = new GarbageQueue(SplitMix64.stream(num(action, "seed"), stream));
		} else {
			q = new GarbageQueue(new SplitMix64(0));
		}
		for (Object o : list(c, "queue")) {
			Map<String, Object> ch = asMap(o);
			q.addChunk((int) num(ch, "lines"), (int) num(ch, "hole"));
		}
		switch (kind) {
		case "cancel": {
			int sent = q.cancel((int) num(action, "attack"));
			eq("sent", num(expect, "sent"), (long) sent);
			break;
		}
		case "rise": {
			Grid grid = board(c, "board_bottom");
			boolean out = q.rise(grid);
			eq("topout", str(expect, "topout"), out ? "garbage_out" : "none");
			if (expect.containsKey("board_bottom")) {
				eqBoard(board(expect, "board_bottom"), grid);
			}
			break;
		}
		case "receive": {
			for (Object o : list(action, "attacks")) {
				q.receive((int) (long) (Long) o);
			}
			break;
		}
		default:
			throw new Mismatch("모르는 garbage action: " + kind);
		}
		if (expect.containsKey("queue")) {
			eq("queue", queueText(list(expect, "queue")), queueText(q));
		}
	}

	private void placement(Map<String, Object> c) {
		Grid grid = board(c, "board_bottom");
		PieceType type = PieceType.valueOf(str(c, "piece"));
		if (bool(c, "hold_allowed")) {
			throw new Mismatch("hold_allowed = true 는 아직 러너가 지원하지 않음");
		}
		PieceState start = "spawn".equals(c.get("start")) ? PieceState.spawn(type) : state(map(c, "start"));
		requireFits(grid, start);
		Set<String> actual = new TreeSet<>(PlacementFinder.find(grid, start, false).keySet());
		Map<String, Object> expect = map(c, "expect");
		if (expect.containsKey("keys")) {
			Set<String> want = new TreeSet<>();
			for (Object o : list(expect, "keys")) {
				want.add((String) o);
			}
			eq("keys", want, actual);
		}
		if (expect.containsKey("count")) {
			eq("count", num(expect, "count"), (long) actual.size());
		}
		for (Object o : list(expect, "must_include")) {
			if (!actual.contains(o)) {
				throw new Mismatch("빠진 배치 " + o + " / 실제 " + actual);
			}
		}
		for (Object o : list(expect, "must_exclude")) {
			if (actual.contains(o)) {
				throw new Mismatch("있으면 안 되는 배치 " + o);
			}
		}
	}

	private void topout(Map<String, Object> c) {
		Grid grid = board(c, "board_bottom");
		Map<String, Object> ev = map(c, "event");
		String actual;
		switch (str(ev, "type")) {
		case "spawn":
			actual = Locking.isBlockOut(grid, PieceType.valueOf(str(ev, "piece"))) ? "block_out" : "none";
			break;
		case "lock":
			actual = Locking.lock(grid, state(map(ev, "state"))).lockOut() ? "lock_out" : "none";
			break;
		default:
			throw new Mismatch("모르는 topout event: " + str(ev, "type"));
		}
		eq("topout", str(map(c, "expect"), "topout"), actual);
	}

	// ------------------------------------------------------------------ 값 변환

	/**
	 * key 로 적은 아래쪽 행들(board_bottom 계열)과 {@code board_top} 으로 적은 위쪽 행들을 합쳐 보드를 만든다.
	 * 적지 않은 행은 빈 행이다. 둘 다 없으면 빈 보드.
	 */
	private static Grid board(Map<String, Object> m, String key) {
		Grid g = new Grid();
		List<Object> bottom = m.containsKey(key) ? list(m, key) : List.of();
		List<Object> top = key.equals("board_bottom") && m.containsKey("board_top") ? list(m, "board_top") : List.of();
		// 위아래가 겹치면 어느 쪽이 맞는지 알 수 없으므로 픽스처 오류로 본다 (FIXTURES.md 4장).
		if (top.size() + bottom.size() > Grid.HEIGHT) {
			throw new Mismatch("board_top " + top.size() + "행 + " + key + " " + bottom.size() + "행이 " + Grid.HEIGHT + "행을 넘음");
		}
		fillRows(g, key, bottom, Grid.HEIGHT - bottom.size());
		fillRows(g, "board_top", top, 0);
		return g;
	}

	/** 픽스처의 시작 상태가 애초에 놓일 수 없는 자리라면 사례 자체가 잘못된 것이다. */
	private static void requireFits(Grid grid, PieceState s) {
		if (!grid.fits(s.type(), s.rotation(), s.x(), s.y())) {
			throw new Mismatch("시작 상태 " + describe(s) + " 가 보드에 놓일 수 없음");
		}
	}

	private static void fillRows(Grid g, String key, List<Object> rows, int top) {
		if (rows.size() > Grid.HEIGHT) {
			throw new Mismatch(key + " 가 " + rows.size() + "행");
		}
		for (int i = 0; i < rows.size(); i++) {
			String row = (String) rows.get(i);
			if (row.length() != Grid.WIDTH) {
				throw new Mismatch(key + " 의 " + (top + i) + "행 길이가 " + row.length());
			}
			for (int col = 0; col < Grid.WIDTH; col++) {
				int v = cellValue(row.charAt(col));
				if (v != Grid.EMPTY) {
					g.set(top + i, col, v);
				}
			}
		}
	}

	private static int cellValue(char ch) {
		switch (ch) {
		case '.':
			return Grid.EMPTY;
		case 'G':
			return Grid.GARBAGE;
		case '#':
			return 9;
		default:
			return PieceType.fromLetter(ch).code();
		}
	}

	private static PieceState state(Map<String, Object> m) {
		return new PieceState(PieceType.valueOf(str(m, "piece")), (int) num(m, "rotation"), (int) num(m, "x"),
				(int) num(m, "y"), false, -1);
	}

	private static String describe(PieceState s) {
		return s.type() + " r" + s.rotation() + " (" + s.x() + "," + s.y() + ")";
	}

	private static String cellsText(int[][] cells) {
		return Arrays.stream(cells).map(a -> a[0] + "," + a[1]).sorted().collect(Collectors.joining(";"));
	}

	private static String cellsText(List<Object> cells) {
		return cells.stream().map(o -> {
			List<Object> a = asList(o);
			return a.get(0) + "," + a.get(1);
		}).sorted().collect(Collectors.joining(";"));
	}

	private static String queueText(List<Object> chunks) {
		return chunks.stream().map(o -> {
			Map<String, Object> ch = asMap(o);
			return num(ch, "lines") + "@" + num(ch, "hole");
		}).collect(Collectors.joining(" "));
	}

	private static String queueText(GarbageQueue q) {
		return q.chunks().stream().map(ch -> ch.lines() + "@" + ch.hole()).collect(Collectors.joining(" "));
	}

	private static void eqBoard(Grid expected, Grid actual) {
		if (!expected.sameOccupancy(actual)) {
			throw new Mismatch("보드가 다름\n기대:\n" + expected.toText() + "실제:\n" + actual.toText());
		}
	}

	private static void eq(String what, Object expected, Object actual) {
		if (!expected.equals(actual)) {
			throw new Mismatch(what + " 기대 " + expected + " / 실제 " + actual);
		}
	}

	private static String str(Map<String, Object> m, String k) {
		Object v = m.get(k);
		if (!(v instanceof String)) {
			throw new Mismatch("문자열 필드 " + k + " 없음");
		}
		return (String) v;
	}

	private static long num(Map<String, Object> m, String k) {
		Object v = m.get(k);
		if (!(v instanceof Long)) {
			throw new Mismatch("정수 필드 " + k + " 없음");
		}
		return (Long) v;
	}

	private static boolean bool(Map<String, Object> m, String k) {
		return Boolean.TRUE.equals(m.get(k));
	}

	private static List<Object> list(Map<String, Object> m, String k) {
		Object v = m.get(k);
		return v == null ? List.of() : asList(v);
	}

	private static Map<String, Object> map(Map<String, Object> m, String k) {
		Object v = m.get(k);
		if (v == null) {
			throw new Mismatch("객체 필드 " + k + " 없음");
		}
		return asMap(v);
	}

	@SuppressWarnings("unchecked")
	private static List<Object> asList(Object o) {
		return (List<Object>) o;
	}

	@SuppressWarnings("unchecked")
	private static Map<String, Object> asMap(Object o) {
		return (Map<String, Object>) o;
	}
}
