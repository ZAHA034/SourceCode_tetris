# 공통 테스트 픽스처 형식

> 규칙 버전 `0.1` | 상태: 초안 | 규칙: [RULES.md](RULES.md)

Java `GameModel`과 Python 학습 환경이 같은 규칙을 구현했는지 확인하는 테스트 데이터이다. 두 쪽 테스트(JUnit 5, pytest)가 **같은 JSON 파일을 읽어** 같은 결과를 내야 한다.

## 1. 원칙

- 픽스처는 규칙의 일부이다. 규칙을 바꿀 때는 **픽스처를 먼저 고치고**, 두 구현이 모두 통과할 때까지 병합하지 않는다.
- 기대값은 가능하면 **손으로 계산해 검증할 수 있는 작은 사례**로 만든다. 구현이 뽑아낸 값을 그대로 기대값으로 붙여 넣지 않는다(버그까지 굳어진다). 불가피하면 `"source"`에 출처를 적고 다른 쪽 구현으로 교차 확인한다.
- 한 파일은 한 주제, 여러 사례(`cases`)를 담는다.

## 2. 디렉터리

```
fixtures/
  rng/         SplitMix64, 스트림 파생, 7-bag, 가비지 구멍
  rotation/    이동·회전·SRS 킥
  tspin/       T-spin 판정 (full / mini / 킥 4 승격 / 거리 0 하드드롭)
  attack/      공격·콤보·B2B·퍼펙트 클리어
  garbage/     상쇄, 받기, 상승(8줄 상한), 가비지 아웃
  placement/   PlacementFinder 정규화 키 집합
  topout/      블록 아웃, 락 아웃, 가비지 아웃
  game/        시드 + 조작 열 → 최종 상태 (통합)
```

## 3. 공통 머리

```json
{
  "rules_version": "0.1",
  "type": "tspin",
  "description": "파일 전체 설명",
  "source": "hand",
  "cases": [ { "id": "고유한 사례 이름", "...": "..." } ]
}
```

| 필드 | 설명 |
|---|---|
| `rules_version` | RULES.md의 규칙 버전과 같아야 한다. 다르면 테스트 러너가 실패 처리 |
| `type` | 디렉터리 이름과 같음. 테스트 러너가 이 값으로 사례 형식을 고른다 |
| `source` | `hand`(손 계산), `reference-ps`(PowerShell 참조 구현), `java`, `python` 중 하나 이상 |
| `cases[].id` | 파일 안에서 고유. 실패 메시지에 그대로 출력 |

## 4. 공통 값 표기

| 값 | 표기 |
|---|---|
| 보드 | 22개 문자열(0행이 맨 위), 각 10글자. `.` 빈칸, `IJLOSTZ` 블록, `G` 가비지, `#` 종류 무관 |
| 보드 비교 | 기본은 **채워짐/비어 있음만** 비교. `"compare": "exact"`이면 글자까지 비교 (`#`은 exact에서 쓰지 않음) |
| 빈 행 생략 | `"board_bottom": [...]`로 아래쪽 행만 적을 수 있다. 위쪽은 빈 행으로 채워 22행을 만든다. 숨김 영역처럼 위쪽 행을 적을 때는 `"board_top": [...]`(0행부터)을 쓰고, 둘을 함께 쓸 수 있다 |
| 블록 상태 | `{"piece": "T", "rotation": 2, "x": 3, "y": 18}` (박스 왼쪽 위 기준) |
| 조작 | `"L" "R" "CW" "CCW" "D" "HD" "H"` |
| 64비트 정수 | 10진 **문자열**로 쓴다(JSON 숫자는 2⁵³ 이상에서 정밀도가 깨진다) |

## 5. 사례 형식

### 5.1 `rng`

```json
{ "id": "...", "kind": "splitmix_raw",  "state": "0",  "expect_next": ["...", "..."] }
{ "id": "...", "kind": "stream_first",  "seed": 0, "stream": 1, "expect_next": ["..."] }
{ "id": "...", "kind": "bag_sequence",  "seed": 0, "expect": "ISOTJZL ZSTJOLI ..." }
{ "id": "...", "kind": "garbage_holes", "seed": 0, "stream": 2, "expect": [0, 7, 0] }
{ "id": "...", "kind": "scheduler_mix", "seed": 0, "expect": [3, 2, 3] }
```

- `stream_first`: 시드 `seed`에서 파생한 스트림(RULES 5.2)의 처음 몇 개 `next()` 출력.
- `bag_sequence`: 처음 몇 가방을 이어 붙인 블록 순서. 공백은 가방 경계 표시이며 비교할 때는 무시한다.
- `garbage_holes`: 해당 스트림으로 **송신량이 0이 아닌 공격을 연속으로 받았을 때** 각 덩어리의 구멍 열(RULES 5.4, 첫 공격은 `prev_hole = null`).
- `scheduler_mix`: `S-mix`가 차례로 보내는 줄 수(RULES 13).
- 기대값은 [tools/rng_reference.ps1](../tools/rng_reference.ps1)로 계산했다. Java 구현이 생기면 교차 확인하고 `source`에 `java`를 추가한다.

### 5.2 `rotation`

```json
{
  "id": "...",
  "board_bottom": ["..."],
  "start": { "piece": "I", "rotation": 1, "x": -2, "y": 10 },
  "ops": ["CW"],
  "expect": { "rotation": 2, "x": 0, "y": 10, "last_kick": 2 }
}
```

- 조작이 실패해야 하는 사례는 `"expect": { "unchanged": true }`로 적는다.

### 5.3 `tspin`

```json
{
  "id": "...",
  "board_bottom": ["..."],
  "start": "spawn",
  "piece": "T",
  "ops": ["CW", "D", "...", "CW", "HD"],
  "expect": {
    "locked_cells": [[19,3],[19,4],[19,5],[20,4]],
    "spin": "full",
    "lines": 2,
    "board_bottom_after": ["..."]
  }
}
```

- `ops`는 블록이 고정될 때까지의 전체 조작이다. 마지막은 보통 `HD`이다.
- `start`는 `"spawn"` 또는 블록 상태 객체.

### 5.4 `attack`

보드 없이 9장의 절차만 검사한다.

```json
{
  "id": "...",
  "before": { "combo": 0, "b2b": true },
  "event":  { "lines": 2, "spin": "full", "piece": "T", "perfect_clear": false },
  "expect": { "attack": 6, "combo": 1, "b2b": true }
}
```

### 5.5 `garbage`

구멍 열은 난수와 분리해 검사할 수 있도록 **덩어리에 직접 적는다**(받기 사례만 난수를 쓴다).

```json
{
  "id": "...",
  "board_bottom": ["..."],
  "queue": [ { "lines": 3, "hole": 2 }, { "lines": 1, "hole": 7 } ],
  "action": { "type": "cancel", "attack": 2 },
  "expect": { "queue": [ { "lines": 1, "hole": 2 }, { "lines": 1, "hole": 7 } ], "sent": 0 }
}
```

| `action.type` | 필드 | 기대 필드 |
|---|---|---|
| `cancel` | `attack` | `queue`, `sent` |
| `rise` | 없음 (줄 없는 고정 1회) | `queue`, `board_bottom`, `topout` |
| `receive` | `seed`, `player`, `attacks`(송신량 배열), `prev_hole`(없으면 `null`) | `queue` |

### 5.6 `placement`

```json
{
  "id": "...",
  "board_bottom": [],
  "piece": "O",
  "start": "spawn",
  "hold_allowed": false,
  "expect": {
    "count": 9,
    "keys": ["h0|none|20,0;20,1;21,0;21,1", "..."],
    "must_include": [],
    "must_exclude": []
  }
}
```

- `keys`가 있으면 **집합이 정확히 같아야** 한다. 너무 많아 다 적기 어려우면 `count`와 `must_include` / `must_exclude`만 쓴다.
- 경로(조작 열)는 비교하지 않는다. 필요하면 `"path_length": {"키": 길이}`로 최단 조작 수만 확인한다.

### 5.7 `topout`

```json
{ "id": "...", "board_top": ["..."], "event": { "type": "spawn", "piece": "T" }, "expect": { "topout": "block_out" } }
{ "id": "...", "board_top": ["..."], "event": { "type": "lock", "state": { "piece": "T", "rotation": 0, "x": 3, "y": 0 } }, "expect": { "topout": "lock_out" } }
```

- `spawn`: 해당 블록을 스폰 위치에 놓을 수 있는지(블록 아웃).
- `lock`: 주어진 상태로 곧바로 고정했을 때 락 아웃인지. 놓을 수 있는 자리인지는 검사하지 않는다.
- 가비지 아웃은 `garbage`의 `rise` 사례로 검사한다.
- `topout` 값: `"none" "block_out" "lock_out" "garbage_out"`.

### 5.8 `game` (통합)

```json
{
  "id": "...",
  "seed": 12345,
  "mode": "timeless",
  "scheduler": "S-3",
  "placements": [ { "hold": false, "cells": [[20,3],[21,3],[21,4],[21,5]] } ],
  "expect": {
    "board": ["... 22행"],
    "queue_preview": ["...", "..."],
    "hold": null,
    "combo": -1,
    "b2b": false,
    "pending": [3],
    "lines_total": 0,
    "attack_total": 0,
    "topout": "none"
  }
}
```

- 시간 없는 모드에서 **배치(칸 집합) 열**을 순서대로 적용한다. 배치가 PlacementFinder 결과에 없으면 테스트 실패로 본다.
- 통합 사례는 손으로 만들기 어렵다. Java 구현으로 생성하고 Python으로 교차 확인한 뒤 `"source": ["java", "python"]`으로 표시한다.

## 6. 테스트 러너 요구 사항

- `fixtures/` 아래 모든 `*.json`을 찾아 `type`별 검사기로 넘긴다. 모르는 `type`은 실패 처리한다(조용히 건너뛰지 않는다).
- 실패 메시지에는 파일 경로, `id`, 기대값, 실제값을 모두 출력한다.
- **Java (지금):** [test/…/fixture/FixtureRunner.java](../test/kr/ac/jbnu/se/tetris/fixture/FixtureRunner.java). 빌드 도구가 정해지기 전까지 쓰는 `main` 러너이고 외부 라이브러리가 없다. 실행은 `powershell -ExecutionPolicy Bypass -File tools\run-fixtures.ps1`이며, 실패가 있으면 종료 코드 1을 돌려준다.
- **Java (Gradle 도입 후):** 같은 검사를 JUnit 5 `@TestFactory`로 옮겨 사례마다 동적 테스트를 만든다.
- **Python:** `tests/test_fixtures.py` (`pytest.mark.parametrize`로 사례마다 테스트 생성). 아직 없음.
- 아직 러너가 지원하지 않는 필드: `placement`의 `hold_allowed: true`, `garbage` `receive`의 `prev_hole`. 이런 사례는 실패로 처리된다.

## 7. 현재 픽스처와 남은 사례

규칙 버전 0.1 기준 **10개 파일, 45개 사례**가 core 엔진에서 모두 통과한다(2026-09-29).

| 주제 | 있음 | 아직 없음 |
|---|---|---|
| `rng` | SplitMix64 검증값, 시드 2개의 스트림·가방 3개·구멍 수열·스케줄러 | Python 구현으로 교차 확인 |
| `rotation` | I·T 벽 킥, I 바닥 킥(킥 4), 모든 킥 실패(시계·반시계) | S·Z·J·L 킥, 스폰 직후 회전 |
| `tspin` | TSD, 킥 4 승격 TSD, mini 싱글, 회전 뒤 한 칸 내려와 spin이 사라지는 사례 | 줄 없는 T-spin(보드 사례), mini 더블, TST |
| `attack` | 9장 절차의 모든 분기 | — |
| `garbage` | 부분 상쇄, 전부 상쇄 후 송신, 8줄 상한과 잘린 덩어리, 삽입 순서, 가비지 아웃, 받기 | `prev_hole` 이어받기 |
| `placement` | 빈 보드의 O·I·T, TSD 자리가 있는 보드 | 홀드 포함 사례, 경로 길이 확인 |
| `topout` | 블록 아웃(T, I), 락 아웃, 락 아웃 아님 | — |
| `game` | — | 시드 + 배치 열 통합 사례 (GameModel 필요) |
