package kr.ac.jbnu.se.tetris.audio;

import java.io.BufferedInputStream;
import java.io.InputStream;
import java.util.List;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;

/**
 * 녹음한 효과음(CC0, {@code src/main/resources/sfx/*.wav}, 출처는 그 폴더의 README.txt 와 CREDITS.md)을 읽는다. 합성으로는
 * 잘 안 되는 소리에만 쓴다: 부딪히는 소리(닿음, 고정, 하드드롭), 모래가 사각거리는 소리, K.O. 의 부서지는 소리, 메뉴 소리.
 * <p>
 * 파일은 16 비트 모노 44.1kHz WAV 이고, 크기는 파일에 굽지 않았다: {@link SoundBank} 가 다른 소리와 같은 기준(F100)으로
 * 맞춘다. 읽지 못하면(파일이 없음, 형식이 다름, 소리 라이브러리 문제) {@code null} 을 돌려주고, 그 소리는 예전처럼 코드로
 * 합성한다. 실행 옵션 {@code -Dtetris.sfx=synth} 를 주면 녹음을 하나도 쓰지 않는다(예전 소리와 견주어 들어 볼 때).
 */
final class Samples {

	/** 함께 배포하는 녹음 13 개의 이름 (확장자 없이). */
	static final List<String> NAMES = List.of("ui_move", "ui_select", "ui_back", "ui_deny", "land", "lock_1", "lock_2",
			"hard_drop_1", "hard_drop_2", "ko_crunch", "sand_land_1", "sand_land_2", "sand_land_3");

	/** 클래스패스 안의 폴더. */
	static final String FOLDER = "/sfx/";

	/** 이보다 긴 파일은 잘못 넣은 것으로 보고 읽지 않는다 (효과음은 모두 1초 안쪽). */
	static final int MAX_SECONDS = 5;

	/** 읽어서 바꿀 형식: 엔진과 같은 44.1kHz, 16 비트, 모노, 부호 있음, 작은 끝. */
	private static final AudioFormat MONO = new AudioFormat(Synth.RATE, 16, 1, true, false);

	private Samples() {
	}

	/** 녹음을 쓰는가. {@code -Dtetris.sfx=synth} 면 false (모든 소리를 합성). */
	static boolean enabled() {
		return !"synth".equalsIgnoreCase(System.getProperty("tetris.sfx", "").trim());
	}

	/**
	 * 녹음 {@code name} 을 -1 ~ 1 의 모노 표본으로 읽는다. 녹음을 쓰지 않게 했거나({@link #enabled()}) 읽지 못하면 null.
	 * 예외를 던지지 않는다.
	 */
	static float[] load(String name) {
		return enabled() ? read(name) : null;
	}

	/** {@link #load} 와 같지만 실행 옵션과 상관없이 읽는다 (시험, 들어 보기 도구). 읽지 못하면 null. */
	static float[] read(String name) {
		if (name == null || name.isEmpty() || name.contains("/") || name.contains("\\")) {
			return null;
		}
		InputStream raw = Samples.class.getResourceAsStream(FOLDER + name + ".wav");
		if (raw == null) {
			return null;
		}
		// jar 안의 스트림은 mark/reset 을 못 해서 AudioSystem 이 형식을 알아보지 못한다: 버퍼를 끼운다
		try (InputStream in = new BufferedInputStream(raw);
				AudioInputStream src = AudioSystem.getAudioInputStream(in)) {
			AudioInputStream pcm = matches(src.getFormat()) ? src : AudioSystem.getAudioInputStream(MONO, src);
			try {
				long frames = pcm.getFrameLength();
				if (frames > (long) MAX_SECONDS * Synth.RATE) {
					return null;
				}
				return toFloat(pcm.readAllBytes());
			} finally {
				if (pcm != src) {
					pcm.close();
				}
			}
		} catch (Exception | LinkageError e) {
			return null; // 합성한 소리로 대신한다
		}
	}

	/** 이미 엔진의 형식인가 (바꿀 필요가 없다). */
	private static boolean matches(AudioFormat f) {
		return AudioFormat.Encoding.PCM_SIGNED.equals(f.getEncoding()) && f.getSampleRate() == Synth.RATE
				&& f.getSampleSizeInBits() == 16 && f.getChannels() == 1 && !f.isBigEndian();
	}

	/** 16 비트 작은 끝 PCM → -1 ~ 1. 빈 파일이면 null. */
	private static float[] toFloat(byte[] b) {
		int n = b.length / 2;
		if (n == 0 || n > MAX_SECONDS * Synth.RATE) {
			return null;
		}
		float[] out = new float[n];
		for (int i = 0; i < n; i++) {
			out[i] = (short) ((b[2 * i] & 0xFF) | (b[2 * i + 1] << 8)) / 32768f;
		}
		return out;
	}
}
