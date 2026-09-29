package kr.ac.jbnu.se.tetris.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;

import ai.onnxruntime.OrtException;
import kr.ac.jbnu.se.tetris.core.Grid;

/** 모델 꼬리표 확인(MODEL_IO.md 5장)과 빈 입력 처리. 모델 실행 결과 자체는 fixtures/model_io 가 확인한다. */
class OnnxScorerTest {

	private static final Path DIR = Path.of(System.getProperty("fixtures.dir", "fixtures"), "model_io");

	@Test
	void rejectsModelWithOtherRulesVersion() {
		IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
				() -> OnnxScorer.load(DIR.resolve("linear_v1_wrong_rules.onnx")));
		assertTrue(e.getMessage().contains("tetris.rules"), e.getMessage());
	}

	@Test
	void rejectsFileThatIsNotAModel() {
		assertThrows(OrtException.class, () -> OnnxScorer.load(DIR.resolve("linear_v1.json")));
	}

	@Test
	void emptyCandidatesGiveEmptyScores() throws OrtException {
		try (OnnxScorer s = OnnxScorer.load(DIR.resolve("linear_v1.onnx"))) {
			assertEquals(0, s.score(List.of()).length);
			assertTrue(s.name().contains("linear_v1.onnx"), s.name());
		}
	}

	@Test
	void sameCandidateTwiceGivesSameScore() throws OrtException {
		Afterstate a = new Afterstate(new Grid(), List.of(), null, -1, false, 0, 0, 0);
		try (OnnxScorer s = OnnxScorer.load(DIR.resolve("linear_v1.onnx"))) {
			double[] v = s.score(List.of(a, a));
			assertEquals(v[0], v[1], 0.0);
			// 빈 보드, 빈 대기열, 모든 특징 0 이면 편향값만 남는다 (make_test_model.py 의 bias = 0.25).
			assertEquals(0.25, v[0], 1e-6);
		}
	}
}
