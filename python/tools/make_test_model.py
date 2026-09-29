"""시험용 선형 모델과 공통 픽스처를 만든다 (docs/MODEL_IO.md 7장).

    python python/tools/make_test_model.py

만드는 파일:
    fixtures/model_io/linear_v1.onnx               가중치를 식으로 정한 선형 모델 (학습하지 않음)
    fixtures/model_io/linear_v1.json               encode / run / metadata 사례
    fixtures/model_io/linear_v1_wrong_rules.onnx     꼬리표의 규칙 버전만 틀린 모델 (거부 시험용)
    fixtures/model_io/linear_v1_wrong_model_io.onnx  꼬리표의 형식 버전만 틀린 모델 (거부 시험용)
    fixtures/model_io/linear_v1_flat_output.onnx     출력 value 가 [N, 1] 이 아니라 [N] 인 모델 (거부 시험용)

run 사례의 기대값은 Python onnxruntime 이 계산한 값이다. 같은 값을 numpy 로 직접 계산해
두 값이 일치하는지 먼저 확인하고, Java 쪽 테스트는 이 기대값과 자기 onnxruntime 결과를 비교한다.
"""

from __future__ import annotations

import json
import sys
from pathlib import Path

import numpy as np
import onnx
import onnxruntime as ort
from onnx import TensorProto, helper, numpy_helper

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "python"))

from tetris_ai.model_io import (  # noqa: E402
    FEATURES,
    HEIGHT,
    MODEL_IO_VERSION,
    RULES_VERSION,
    WIDTH,
    afterstate_from_json,
    encode_batch,
    encode_board,
    encode_features,
)

OUT_DIR = ROOT / "fixtures" / "model_io"
MODEL_NAME = "linear_v1.onnx"
OPSET = 17
TOLERANCE = 1e-5

METADATA = {
    "tetris.model_io": MODEL_IO_VERSION,
    "tetris.rules": RULES_VERSION,
    "tetris.persona": "neutral",
    "tetris.stage": "test-linear",
    "tetris.description": "시험용 선형 모델. 가중치는 make_test_model.py 의 식으로 정했고 학습하지 않았다.",
}


def weights() -> tuple[np.ndarray, np.ndarray, np.ndarray]:
    """칸·특징마다 다른 값이 되도록 식으로 정한 가중치. 순서가 틀리면 결과가 달라진다."""
    wb = np.array([((i % 7) - 3) * 0.01 for i in range(HEIGHT * WIDTH)], dtype=np.float32).reshape(-1, 1)
    wf = np.array([((i % 5) - 2) * 0.05 for i in range(FEATURES)], dtype=np.float32).reshape(-1, 1)
    bias = np.array([0.25], dtype=np.float32)
    return wb, wf, bias


def build_model(metadata: dict[str, str] = METADATA, flat_output: bool = False) -> onnx.ModelProto:
    """flat_output=True 이면 value 를 [N, 1] 대신 [N] 으로 내보낸다(MODEL_IO.md 4장 위반, 거부 시험용)."""
    wb, wf, bias = weights()
    board = helper.make_tensor_value_info("board", TensorProto.FLOAT, ["N", HEIGHT, WIDTH])
    features = helper.make_tensor_value_info("features", TensorProto.FLOAT, ["N", FEATURES])
    value = helper.make_tensor_value_info("value", TensorProto.FLOAT, ["N"] if flat_output else ["N", 1])
    inits = [
        numpy_helper.from_array(np.array([-1, HEIGHT * WIDTH], dtype=np.int64), "flat_shape"),
        numpy_helper.from_array(np.array([-1], dtype=np.int64), "value_flat_shape"),
        numpy_helper.from_array(wb, "w_board"),
        numpy_helper.from_array(wf, "w_features"),
        numpy_helper.from_array(bias, "bias"),
    ]
    last = "value_2d" if flat_output else "value"
    nodes = [
        helper.make_node("Reshape", ["board", "flat_shape"], ["board_flat"]),
        helper.make_node("MatMul", ["board_flat", "w_board"], ["board_score"]),
        helper.make_node("MatMul", ["features", "w_features"], ["feature_score"]),
        helper.make_node("Add", ["board_score", "feature_score"], ["sum"]),
        helper.make_node("Add", ["sum", "bias"], [last]),
    ]
    if flat_output:
        nodes.append(helper.make_node("Reshape", ["value_2d", "value_flat_shape"], ["value"]))
    else:
        inits = [i for i in inits if i.name != "value_flat_shape"]
    graph = helper.make_graph(nodes, "tetris_linear_v1", [board, features], [value], inits)
    model = helper.make_model(graph, opset_imports=[helper.make_opsetid("", OPSET)], producer_name="make_test_model.py")
    model.ir_version = 9  # ONNX Runtime 1.15 이상이 읽을 수 있는 IR 버전
    for k, v in metadata.items():
        entry = model.metadata_props.add()
        entry.key, entry.value = k, v
    onnx.checker.check_model(model)
    return model


# 사례로 쓸 애프터스테이트. 칸이 흩어져 있어야 행·열 순서가 틀렸을 때 값이 달라진다.
SAMPLES = {
    "empty": {"board_bottom": [], "queue": ["T", "I", "O", "S", "L"]},
    "tsd-after": {
        "board_bottom": ["####......", ".#########"],
        "queue": ["I", "J", "L"],
        "hold": "T",
        "combo": 2,
        "b2b": True,
        "lines": 2,
        "attack": 5,
        "pending": 0,
    },
    "garbage-rises": {
        "board_top": ["..........", "..........", "..........", "....#....."],
        "board_bottom": ["#.#.#.#.#.", ".#.#.#.#.#", "##########"],
        "queue": ["Z", "S", "O", "J"],
        "hold": "S",
        "combo": -1,
        "b2b": True,
        "lines": 0,
        "attack": 0,
        "pending": 3,
    },
    # 테트리스(4) + B2B(1) + COMBO[10](5) = 10. 실제로 나올 수 있는 값만 쓴다(RULES 9.3).
    "big-combo": {
        "board_bottom": ["#########.", "#########.", "#.#######."],
        "queue": ["L", "L", "Z", "T", "O"],
        "combo": 10,
        "b2b": True,
        "lines": 4,
        "attack": 10,
        "pending": 1,
    },
}


def main() -> None:
    OUT_DIR.mkdir(parents=True, exist_ok=True)
    model = build_model()
    model_path = OUT_DIR / MODEL_NAME
    onnx.save(model, model_path)
    # Java 가 거부해야 하는 모델들 (OnnxScorerTest).
    onnx.save(build_model({**METADATA, "tetris.rules": "0.1"}), OUT_DIR / "linear_v1_wrong_rules.onnx")
    onnx.save(build_model({**METADATA, "tetris.model_io": "2"}), OUT_DIR / "linear_v1_wrong_model_io.onnx")
    onnx.save(build_model(flat_output=True), OUT_DIR / "linear_v1_flat_output.onnx")

    states = {name: afterstate_from_json(d) for name, d in SAMPLES.items()}
    boards, feats = encode_batch(states.values())

    session = ort.InferenceSession(str(model_path), providers=["CPUExecutionProvider"])
    (values,) = session.run(["value"], {"board": boards, "features": feats})
    meta = session.get_modelmeta().custom_metadata_map
    # 읽어 온 꼬리표가 쓴 것과 같은지 먼저 확인한다. 그래야 metadata 사례가 "쓴 값을 그대로 읽는지"만이 아니라
    # "필요한 값이 들어 있는지"도 확인하게 된다.
    if meta != METADATA:
        raise SystemExit(f"꼬리표가 다름: {meta}")
    if values.shape != (len(states), 1):
        raise SystemExit(f"출력 모양이 [N, 1] 이 아님: {values.shape}")

    wb, wf, bias = weights()
    closed_form = boards.reshape(len(states), -1).astype(np.float64) @ wb.astype(np.float64)
    closed_form += feats.astype(np.float64) @ wf.astype(np.float64) + float(bias[0])
    diff = np.max(np.abs(values.astype(np.float64) - closed_form))
    if diff > TOLERANCE:
        raise SystemExit(f"onnxruntime 결과와 직접 계산이 다름: 최대 차이 {diff}")

    cases = []
    for name, a in states.items():
        cases.append({
            "id": f"encode-{name}",
            "kind": "encode",
            "afterstate": SAMPLES[name],
            "expect": {
                "board_filled": int(encode_board(a).sum()),
                "features": [int(x) for x in encode_features(a)],
            },
        })
    cases.append({
        "id": "run-batch",
        "kind": "run",
        "afterstates": list(SAMPLES.values()),
        "expect": {"values": [round(float(v), 7) for v in values[:, 0]], "tolerance": TOLERANCE},
    })
    cases.append({
        "id": "run-single",
        "kind": "run",
        "afterstates": [SAMPLES["garbage-rises"]],
        "expect": {"values": [round(float(values[2, 0]), 7)], "tolerance": TOLERANCE},
    })
    cases.append({
        "id": "metadata",
        "kind": "metadata",
        "expect": {k: meta[k] for k in ("tetris.model_io", "tetris.rules", "tetris.persona")},
    })

    fixture = {
        "rules_version": RULES_VERSION,
        "type": "model_io",
        "description": "MODEL_IO.md 형식 1 의 인코딩과 시험용 선형 모델 실행 (python/tools/make_test_model.py 로 생성)",
        "source": ["python"],
        "model": MODEL_NAME,
        "cases": cases,
    }
    json_path = OUT_DIR / "linear_v1.json"
    json_path.write_text(json.dumps(fixture, ensure_ascii=False, indent=2) + "\n", encoding="utf-8", newline="\n")

    print(f"모델 {model_path.relative_to(ROOT)} ({model_path.stat().st_size} bytes), opset {OPSET}")
    print(f"사례 {json_path.relative_to(ROOT)}: {len(cases)}개")
    print(f"출력 {[round(float(v), 6) for v in values[:, 0]]}, numpy 직접 계산과 최대 차이 {diff:.2e}")


if __name__ == "__main__":
    main()
