package kr.ac.jbnu.se.tetris.ai;

import java.nio.FloatBuffer;
import java.nio.file.Path;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;
import kr.ac.jbnu.se.tetris.core.Grid;
import kr.ac.jbnu.se.tetris.core.Rules;

/**
 * Python 에서 학습해 ONNX 로 내보낸 애프터스테이트 가치 모델로 점수를 매긴다 (docs/MODEL_IO.md).
 * <p>
 * 불러올 때 모델 꼬리표(MODEL_IO.md 5장)의 형식 버전과 규칙 버전을 확인하고, 맞지 않으면 예외를 던진다.
 * 호출한 쪽은 그 경우 휴리스틱 AI 로 대신한다.
 */
public final class OnnxScorer implements PlacementScorer {

	public static final String KEY_MODEL_IO = "tetris.model_io";
	public static final String KEY_RULES = "tetris.rules";
	public static final String KEY_PERSONA = "tetris.persona";
	public static final String KEY_STAGE = "tetris.stage";

	private static final String INPUT_BOARD = "board";
	private static final String INPUT_FEATURES = "features";
	private static final String OUTPUT_VALUE = "value";

	private final OrtEnvironment env;
	private final OrtSession session;
	private final Map<String, String> metadata;
	private final String name;

	private OnnxScorer(OrtEnvironment env, OrtSession session, Map<String, String> metadata, String name) {
		this.env = env;
		this.session = session;
		this.metadata = metadata;
		this.name = name;
	}

	/**
	 * @throws OrtException             파일을 읽을 수 없거나 ONNX 모델이 아닐 때
	 * @throws IllegalArgumentException 꼬리표가 없거나 버전이 맞지 않을 때, 입력·출력 이름이 약속과 다를 때
	 */
	public static OnnxScorer load(Path model) throws OrtException {
		OrtEnvironment env = OrtEnvironment.getEnvironment();
		OrtSession session = env.createSession(model.toString(), new OrtSession.SessionOptions());
		try {
			Map<String, String> meta = Collections.unmodifiableMap(new HashMap<>(session.getMetadata().getCustomMetadata()));
			require(meta, KEY_MODEL_IO, FeatureEncoder.MODEL_IO_VERSION);
			require(meta, KEY_RULES, Rules.VERSION);
			if (!session.getInputNames().containsAll(List.of(INPUT_BOARD, INPUT_FEATURES))
					|| !session.getOutputNames().contains(OUTPUT_VALUE)) {
				throw new IllegalArgumentException("입력은 board, features, 출력은 value 여야 함: 입력 "
						+ session.getInputNames() + ", 출력 " + session.getOutputNames());
			}
			String persona = meta.getOrDefault(KEY_PERSONA, "neutral");
			String stage = meta.getOrDefault(KEY_STAGE, "?");
			return new OnnxScorer(env, session, meta, "onnx:" + model.getFileName() + "(" + persona + ", " + stage + ")");
		} catch (RuntimeException | OrtException e) {
			closeQuietly(session);
			throw e;
		}
	}

	private static void closeQuietly(OrtSession session) {
		try {
			session.close();
		} catch (OrtException e) {
			// 닫는 중의 오류는 게임 진행에 영향이 없으므로 무시한다.
		}
	}

	private static void require(Map<String, String> meta, String key, String expected) {
		String actual = meta.get(key);
		if (!expected.equals(actual)) {
			throw new IllegalArgumentException("모델 꼬리표 " + key + " 가 " + actual + " (필요: " + expected + ")");
		}
	}

	@Override
	public double[] score(List<Afterstate> candidates) {
		int n = candidates.size();
		if (n == 0) {
			return new double[0];
		}
		long[] boardShape = { n, Grid.HEIGHT, Grid.WIDTH };
		long[] featureShape = { n, FeatureEncoder.FEATURES };
		try (OnnxTensor board = OnnxTensor.createTensor(env, FloatBuffer.wrap(FeatureEncoder.boards(candidates)), boardShape);
				OnnxTensor features = OnnxTensor.createTensor(env, FloatBuffer.wrap(FeatureEncoder.features(candidates)),
						featureShape);
				OrtSession.Result result = session.run(Map.of(INPUT_BOARD, board, INPUT_FEATURES, features))) {
			float[][] value = (float[][]) result.get(OUTPUT_VALUE)
					.orElseThrow(() -> new IllegalStateException("출력 value 가 없음")).getValue();
			double[] out = new double[n];
			for (int i = 0; i < n; i++) {
				out[i] = value[i][0];
			}
			return out;
		} catch (OrtException e) {
			throw new IllegalStateException("모델 실행 실패: " + e.getMessage(), e);
		}
	}

	/** 모델 꼬리표 전체. */
	public Map<String, String> metadata() {
		return metadata;
	}

	@Override
	public String name() {
		return name;
	}

	@Override
	public void close() {
		closeQuietly(session);
	}
}
