package kr.ac.jbnu.se.tetris.fixture;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 픽스처 읽기 전용의 작은 JSON 파서. 빌드 도구(Gradle) 도입이 결정되면 Jackson 등으로 바꾼다.
 * <p>
 * 객체는 {@code Map<String, Object>}, 배열은 {@code List<Object>}, 정수는 {@code Long},
 * 소수는 {@code Double}, 나머지는 {@code String} / {@code Boolean} / {@code null} 로 읽는다.
 */
final class MiniJson {

	private final String src;
	private int pos;

	private MiniJson(String src) {
		this.src = src;
	}

	static Object parse(String text) {
		MiniJson p = new MiniJson(text);
		p.skipWs();
		Object v = p.value();
		p.skipWs();
		if (p.pos != p.src.length()) {
			throw p.error("JSON 뒤에 남은 문자");
		}
		return v;
	}

	private Object value() {
		skipWs();
		char c = peek();
		switch (c) {
		case '{':
			return object();
		case '[':
			return array();
		case '"':
			return string();
		case 't':
			expect("true");
			return Boolean.TRUE;
		case 'f':
			expect("false");
			return Boolean.FALSE;
		case 'n':
			expect("null");
			return null;
		default:
			return number();
		}
	}

	private Map<String, Object> object() {
		Map<String, Object> m = new LinkedHashMap<>();
		pos++;
		skipWs();
		if (peek() == '}') {
			pos++;
			return m;
		}
		while (true) {
			skipWs();
			String k = string();
			skipWs();
			if (src.charAt(pos++) != ':') {
				throw error("':' 가 필요함");
			}
			m.put(k, value());
			skipWs();
			char c = src.charAt(pos++);
			if (c == '}') {
				return m;
			}
			if (c != ',') {
				throw error("',' 또는 '}' 가 필요함");
			}
		}
	}

	private List<Object> array() {
		List<Object> a = new ArrayList<>();
		pos++;
		skipWs();
		if (peek() == ']') {
			pos++;
			return a;
		}
		while (true) {
			a.add(value());
			skipWs();
			char c = src.charAt(pos++);
			if (c == ']') {
				return a;
			}
			if (c != ',') {
				throw error("',' 또는 ']' 가 필요함");
			}
		}
	}

	private String string() {
		if (src.charAt(pos) != '"') {
			throw error("문자열이 필요함");
		}
		pos++;
		StringBuilder sb = new StringBuilder();
		while (true) {
			char c = src.charAt(pos++);
			if (c == '"') {
				return sb.toString();
			}
			if (c != '\\') {
				sb.append(c);
				continue;
			}
			char e = src.charAt(pos++);
			switch (e) {
			case 'n':
				sb.append('\n');
				break;
			case 't':
				sb.append('\t');
				break;
			case 'r':
				sb.append('\r');
				break;
			case 'b':
				sb.append('\b');
				break;
			case 'f':
				sb.append('\f');
				break;
			case 'u':
				sb.append((char) Integer.parseInt(src.substring(pos, pos + 4), 16));
				pos += 4;
				break;
			default:
				sb.append(e);
				break;
			}
		}
	}

	private Object number() {
		int start = pos;
		while (pos < src.length() && "+-0123456789.eE".indexOf(src.charAt(pos)) >= 0) {
			pos++;
		}
		String s = src.substring(start, pos);
		if (s.isEmpty()) {
			throw error("알 수 없는 값");
		}
		if (s.contains(".") || s.contains("e") || s.contains("E")) {
			return Double.parseDouble(s);
		}
		return Long.parseLong(s);
	}

	private void expect(String word) {
		if (!src.startsWith(word, pos)) {
			throw error("'" + word + "' 가 필요함");
		}
		pos += word.length();
	}

	private char peek() {
		if (pos >= src.length()) {
			throw error("예상보다 일찍 끝남");
		}
		return src.charAt(pos);
	}

	private void skipWs() {
		while (pos < src.length() && Character.isWhitespace(src.charAt(pos))) {
			pos++;
		}
	}

	private IllegalArgumentException error(String msg) {
		return new IllegalArgumentException(msg + " (위치 " + pos + ")");
	}
}
