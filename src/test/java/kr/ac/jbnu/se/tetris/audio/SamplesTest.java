package kr.ac.jbnu.se.tetris.audio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;

import org.junit.jupiter.api.Test;

/**
 * 함께 배포하는 녹음 (Samples): 13 개 모두 읽히고, 1초 안쪽이며, 소리가 2ms 안에 시작하고, 엔진의 형식(44.1kHz 모노)으로
 * 바뀐다. 없는 이름이나 이상한 이름은 null 이고(엔진은 합성음으로 대신한다), {@code -Dtetris.sfx=synth} 면 읽지 않는다.
 */
class SamplesTest {

	@Test
	void allThirteenRecordingsLoadShortWithAnEarlyOnset() {
		assertEquals(13, Samples.NAMES.size());
		for (String name : Samples.NAMES) {
			float[] x = Samples.read(name);
			assertNotNull(x, name + ": 읽힌다");
			double ms = x.length * 1000.0 / Synth.RATE;
			assertTrue(ms > 30 && ms <= 1000, name + ": 1초 안쪽 (" + ms + "ms)");
			float peak = Synth.peak(x);
			assertEquals(Math.pow(10, -1 / 20.0), peak, 0.01, name + ": 파일은 가장 큰 표본 -1dBFS 로 준비했다");
			int onset = 0;
			while (Math.abs(x[onset]) <= peak * 0.01) { // -40dB
				onset++;
			}
			assertTrue(onset * 1000.0 / Synth.RATE <= 2, name + ": 소리가 2ms 안에 시작한다 (" + onset + " 표본)");
			for (float v : x) {
				assertTrue(v >= -1 && v <= 1, name + ": -1 ~ 1");
			}
		}
	}

	@Test
	void theRecordingsDifferFromEachOther() {
		float[] a = Samples.read("lock_1");
		float[] b = Samples.read("lock_2");
		assertNotNull(a);
		assertNotNull(b);
		assertFalse(a.length == b.length && Arrays.equals(a, b), "고정 소리 두 녹음은 서로 다르다");
	}

	@Test
	void missingOrOddNamesReturnNull() {
		assertNull(Samples.read("no_such_sound"), "없는 파일");
		assertNull(Samples.read(""), "빈 이름");
		assertNull(Samples.read(null));
		assertNull(Samples.read("../sfx/land"), "폴더 밖을 가리키는 이름");
		assertNull(Samples.read("README"), "WAV 가 아닌 파일(README.txt)은 찾지 않는다");
	}

	@Test
	void theSynthOptionTurnsRecordingsOff() {
		String old = System.getProperty("tetris.sfx");
		try {
			System.clearProperty("tetris.sfx");
			assertTrue(Samples.enabled());
			assertNotNull(Samples.load("land"));
			System.setProperty("tetris.sfx", " Synth ");
			assertFalse(Samples.enabled(), "-Dtetris.sfx=synth 면 녹음을 쓰지 않는다 (대소문자·빈칸 무시)");
			assertNull(Samples.load("land"), "그때는 load 가 null: 엔진은 합성음을 쓴다");
			assertNotNull(Samples.read("land"), "read 는 옵션과 상관없이 읽는다 (시험, 들어 보기 도구)");
		} finally {
			if (old == null) {
				System.clearProperty("tetris.sfx");
			} else {
				System.setProperty("tetris.sfx", old);
			}
		}
	}
}
