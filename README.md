# SourceCode_tetris

2인용 테트리스 팀 프로젝트. 플레이어가 **난이도**와 **AI 페르소나**(공격형·수비형·T-spin 전문 등)를 골라 AI와 대전하는 게임을 만든다. AI는 Java 휴리스틱 AI에서 출발해 **딥러닝 가치망**으로 확장하고, 페르소나는 **학습된 임베딩의 클러스터링**으로 나눈다. 관전용으로 **실시간 예상 승률**도 보여 준다.

> 이 문서는 팀원 공유용 요약이다. 자세한 내용은 [docs/](docs/)의 문서에 있다(13장). 또한 **설치하거나 사용하는 도구를 모두** 적는 곳이므로, 도구·라이브러리를 추가하거나 바꾸면 같은 커밋에서 이 문서도 고친다.

---

## 목차

1. [한눈에 보기](#1-한눈에-보기)
2. [확정된 설계 결정](#2-확정된-설계-결정)
3. [지금까지 구현된 것](#3-지금까지-구현된-것)
4. [검증 결과](#4-검증-결과)
5. [아직 안 된 것과 다음 작업](#5-아직-안-된-것과-다음-작업)
6. [처음 받았을 때](#6-처음-받았을-때)
7. [알아 두면 좋은 개념](#7-알아-두면-좋은-개념)
8. [팀 작업 규칙](#8-팀-작업-규칙)
9. [빌드·실행 명령](#9-빌드실행-명령)
10. [설치와 사용 도구](#10-설치와-사용-도구)
11. [Python 환경 (학습·분석)](#11-python-환경-학습분석)
12. [폴더 구조](#12-폴더-구조)
13. [문서 지도](#13-문서-지도)
14. [커밋 기록 요약](#14-커밋-기록-요약)

---

## 1. 한눈에 보기

| 영역 | 상태 |
|---|---|
| 대전 규칙 명세 ([RULES.md](docs/RULES.md) 0.3) | **완료**. 10 × 24 보드, 7-bag, SRS 회전, T-spin, 공격·가비지, 패배 판정, 진행 방식까지. 일부 시간 관련 수치는 `[초안]` |
| 규칙 엔진 (`core` 패키지) | **완료·검증**. 규칙대로 한 판을 끝까지 진행하는 `GameModel`, AI가 둘 수 있는 모든 자리를 찾는 `PlacementFinder` 포함 |
| 학습 모델 실행 통로 (`ai` 패키지) | **완료·검증**. Python에서 만든 ONNX 모델을 Java가 실행하고, 두 언어의 결과가 같은 것까지 확인 |
| 빌드·테스트 | **완료**. Gradle 9.8, Java 21, 테스트 93개 전부 통과, 경고 0 |
| 휴리스틱 AI, 자동 대전·자기 대국 러너 | 미착수 (**다음 작업**) |
| 딥러닝 학습 (가치망, 페르소나 임베딩, 승률 예측망) | 설계 완료([PLAN.md](docs/PLAN.md) 9장), 구현 전 |
| 게임 화면 | **아직 예전 1인용 게임 그대로**다. 새 규칙 엔진에 연결하는 작업이 남아 있다 |

과제 기능표와의 대응:

| 과제 항목 | 이 프로젝트에서 | 상태 |
|---|---|---|
| **1번** 딥러닝 AI와 난이도별 대결, 학습 가중치 클러스터링으로 페르소나 | 딥러닝 가치망 + 학습된 페르소나 임베딩 클러스터링 + 난이도 5단계 | 기반 완료, AI·학습 구현 전 |
| **2번** (가능하면) 사전 학습 + 실시간 예상 승률 | 백그라운드 AI 대전 기록으로 학습하는 딥러닝 승률 예측망 | 설계 완료 |
| **3번** 한 줄 지우면 상대에게 한 줄 공격 | 규칙 0.3: 지운 줄 수만큼 공격 (1/2/3/4) | **완료** |
| 13번 다음 블록 3~4개 + 원하는 블록으로 교체 | 반영하지 않음 (미리보기 5개 + 홀드 유지) | — |

## 2. 확정된 설계 결정

| 항목 | 결정 | 이유 |
|---|---|---|
| 기준 코드 | 이 저장소에 09-26 리팩터링([REFACTORING.md](REFACTORING.md))을 반영한 코드 | 버그 5건이 이미 고쳐져 있다 |
| 보드 | **10열 × 24행** (위 4행은 숨김 영역, 아래 20행이 화면) | 위쪽 여유가 있어야 쓰레기 줄 때문에 억울하게 지지 않는다 |
| 언어 | **Java가 메인**(게임, 규칙, 휴리스틱 AI). Python은 학습·분석만 | 게임 실행 중에는 Python이 필요 없다 |
| 학습 모델 | **애프터스테이트 딥러닝 가치망**("이 자리에 놓은 뒤의 판이 얼마나 좋은가"를 배우는 신경망, TD-Gammon식) | 규칙을 이미 아는 게임이라 MuZero처럼 규칙까지 배울 필요가 없다. MuZero는 과제상 필수가 아니어서 주 경로에서 뺐고, 여유가 있으면 AlphaZero식 탐색으로 확장 |
| 학습 루프 | **Java가 두고 Python이 배운다.** Java가 현재 모델로 자기 대국 기록을 쌓고, Python(PyTorch)이 학습해 ONNX로 내보내는 것을 백그라운드로 반복 | 검증된 Java 엔진이 빠르고 규칙이 어긋날 위험이 없다 |
| 모델 실행 | 학습한 모델을 **ONNX 파일**로 내보내 Java가 **ONNX Runtime**으로 실행 | 모델이 맞지 않거나 실행에 실패하면 휴리스틱 AI로 자동 대체 |
| 페르소나 | 보상 비율이 다른 여러 AI가 신경망을 공유하며 각자 **페르소나 임베딩**을 학습 → 임베딩을 클러스터링 → 실제 행동 지표로 검증 | 신경망 전체 가중치와 달리 임베딩은 같은 좌표계라 클러스터링이 의미 있다 |
| 예상 승률 | **딥러닝 승률 예측망**(두 판의 상태 → 승리 확률) | 백그라운드 대전 기록이 쌓일수록 좋아진다 |
| 공격 규칙 | 일반 클리어 **1/2/3/4**, T-spin 2/4/6, T-spin mini 1/2, 연속 보너스(B2B) +1, 콤보, 퍼펙트 클리어 +10 | 과제 3번. 한 줄만 지워도 공격이 되므로 콤보가 강하다 |
| 도구 | Gradle·외부 라이브러리 모두 사용, Java 21 | 사용한 도구는 모두 이 문서(10·11장)에 기록 |

## 3. 지금까지 구현된 것

### 3.1 규칙 엔진 — `src/main/java/kr/ac/jbnu/se/tetris/core/`

화면과 무관한 순수 규칙 코드다. [RULES.md](docs/RULES.md)를 그대로 옮겼고, 같은 시드와 같은 선택이면 언제나 같은 결과가 나온다.

| 클래스 | 하는 일 |
|---|---|
| `GameModel` | **한 판 진행.** 블록 순서, 미리보기 5개, 홀드, 고정 처리 전체(줄 삭제 → 공격 → 상쇄 → 쓰레기 줄 상승 → 패배 판정), 1인 연습용 쓰레기 줄 공급(`S-3`, `S-mix`), 상대 공격 받기, 통계, **상태 통째 복사**(AI가 몇 수 앞을 미리 계산할 때) |
| `PlacementFinder` | 지금 블록을 놓을 수 있는 **모든 최종 자리와 조작 순서**를 찾는다(홀드 포함 블록당 평균 42곳, 탐색 약 0.4ms). AI의 "손" |
| `Grid` | 10 × 24 보드, 줄 삭제, 쓰레기 줄 삽입 |
| `PieceType`, `PieceState`, `Op`, `Movement`, `Kicks` | 블록 7종의 회전 모양, 이동·회전 조작, SRS 벽 킥 |
| `TSpinDetector`, `Spin` | T-spin / mini 판정 (3코너 규칙, 킥 4 승격) |
| `Locking` | 고정, 락 아웃, 블록 아웃 판정 |
| `Attack` | 공격량, 콤보, B2B 계산 |
| `GarbageQueue` | 받을 쓰레기 줄 대기열, 상쇄, 한 번에 최대 8줄 상승 |
| `SevenBag`, `SplitMix64` | 시드로 정해지는 블록 순서와 난수. 두 플레이어가 같은 순서의 블록을 받는다 |
| `Rules` | 엔진이 구현한 규칙 버전(`0.3`) |

### 3.2 AI 부품 — `src/main/java/kr/ac/jbnu/se/tetris/ai/`

| 클래스 | 하는 일 |
|---|---|
| `PlacementScorer` | "후보 자리마다 점수를 매긴다"는 공통 인터페이스. 휴리스틱·딥러닝·기준 AI가 모두 이것을 구현한다 |
| `Afterstate`, `AfterstateBuilder` | 후보 자리에 놓은 **직후의 상태**(애프터스테이트)를 만든다. 모델에 넣을 정보다 |
| `FeatureEncoder` | 애프터스테이트를 모델 입력 숫자(보드 24×10 + 특징 48개)로 바꾼다. 형식은 [MODEL_IO.md](docs/MODEL_IO.md) |
| `OnnxScorer` | ONNX 모델을 불러 점수를 매긴다. 모델 꼬리표(형식·규칙 버전)와 입력·출력 모양을 확인하고, 맞지 않으면 거부한다 |
| `BaselineScorer` | 가장 단순한 비상용 AI(높이·구멍·울퉁불퉁함·지운 줄). 휴리스틱 AI가 생기기 전까지의 안전장치 |

### 3.3 Python — `python/`

| 파일 | 하는 일 |
|---|---|
| `tetris_ai/model_io.py` | 모델 입력 인코더. Java `FeatureEncoder`와 **같은 숫자**를 만든다 |
| `tools/make_test_model.py` | 시험용 ONNX 모델과 공통 테스트 사례를 만든다(학습하지 않은 선형 모델, 거부 시험용 모델 포함) |

### 3.4 공통 테스트 데이터 — `fixtures/`

Java와 (앞으로의) Python이 **같은 JSON을 읽어 같은 결과를 내야 하는** 테스트 사례다. 형식은 [FIXTURES.md](docs/FIXTURES.md).

| 폴더 | 사례 수 | 확인하는 것 |
|---|---|---|
| `rng/` | 11 | 난수, 블록 순서, 쓰레기 줄 구멍 위치 |
| `rotation/` | 6 | 벽·바닥 킥, 모든 킥 실패, O 회전 |
| `tspin/` | 4 | T-spin 더블, mini, 킥 4 승격, 회전 뒤 내려와 spin이 사라지는 경우 |
| `attack/` | 13 | 공격표, 콤보, B2B, 퍼펙트 클리어 |
| `garbage/` | 6 | 상쇄, 받기, 8줄 상한, 삽입 순서, 쓰레기 줄 패배 |
| `placement/` | 4 | 빈 보드와 T-spin 자리에서 찾은 자리 목록 |
| `topout/` | 5 | 블록 아웃, 락 아웃 |
| `game/` | 4 | 한 판 진행(홀드, 테트리스 + 퍼펙트 클리어 뒤 쓰레기 줄, 패배 두 종류) |
| `model_io/` | 7 | 모델 입력 인코딩, ONNX 실행 결과(Python 계산값과 비교), 꼬리표 |

### 3.5 문서 — `docs/`

계획서(v5), 규칙 명세(0.3), 픽스처 형식, 모델 입출력 형식, 진행 보고서. 13장 참고.

## 4. 검증 결과

| 검사 | 결과 |
|---|---|
| `gradlew build` | **테스트 93개 통과**, 컴파일 경고 0, Gradle 경고 0 |
| 공통 테스트 사례 | 12개 파일, **60개 사례** 모두 통과 |
| 독립 검증 | 엔진 코드를 보지 않은 검증 에이전트 4개가 규칙서만 보고 사례 35개의 답을 다시 계산 → **불일치 0** (규칙 0.2 당시). 이때 찾은 모호한 문장 30여 건을 규칙서에 반영 |
| 테스트가 오류를 잡는가 | 기대값을 일부러 틀리게 바꾼 복사본으로 시험: 규칙 오류 6/6, 규칙+형식 오류 10/10, 모델 입출력 오류 2/2 모두 검출 |
| Java ↔ Python 모델 | 입력 48개 값 **정확히 일치**, ONNX 실행 결과 **오차 10⁻⁵ 이내** |
| 자리 찾기 경로 | 자기 플레이 수천 블록에서 찾은 경로 수십만 건을 처음부터 재생해 모두 같은 자리에 도착 |
| 새로 clone해서 재현 | GitHub에서 새로 받아 이 문서대로 따라 해 빌드와 Python 환경 구성이 되는 것을 확인. 이 과정에서 한국어 Windows의 pip 설치 문제를 찾아 고쳤다 |
| 독립 리뷰 | 문서 일관성·코드 버그·모델 입출력 세 관점의 리뷰 에이전트가 지적을 내고, 지적마다 다른 에이전트가 반박을 시도(에이전트 총 23개). 반박을 견딘 18건을 고쳤다 |

**아직 확인하지 못한 것:** macOS에서의 빌드, 게임 창을 실제로 띄운 확인, Python으로 규칙을 따로 구현해 교차 검증하는 것.

## 5. 아직 안 된 것과 다음 작업

**다음 작업 (권장 순서)**

1. **성격별 휴리스틱 AI** (공격형·수비형·T-spin형 가중치, 1수 탐색 → 최고 난이도는 2~3수 앞 탐색)
2. **Java 러너:** AI끼리 자동 대전(블록 동기 모드)과 1인 자기 대국, 기록(JSONL). 기록 형식은 `docs/TRAINING.md`로 먼저 정한다
3. **Python 학습기(PyTorch):** 가치망 → 휴리스틱 흉내 사전학습 → 자기 대국 학습 루프 → 페르소나 임베딩 → 승률 예측망
4. **대결 화면:** 옛 `Board`를 `GameModel` 위로 옮기기, 2보드 화면, 난이도·페르소나 선택, 조작 속도, 예상 승률 막대

**아직 없는 것:** 시간 규칙(중력·락 딜레이), 키 입력 개선, 게임 화면 연결, 휴리스틱 AI, 학습, 클러스터링 분석.

**남은 결정 (팀 회의 필요)**

- 옛 `Board` 코드를 얼마나 크게 바꿔도 되는지
- 규칙서의 `[초안]` 항목(중력 단계표, 락 딜레이 세부, 쓰레기 줄 구멍 열 등). 시간 모드 구현 전에 정해야 한다
- 과제 기능표의 다른 항목을 규칙에 더 넣을지. 규칙이 바뀌면 학습 모델을 다시 만들어야 하므로 **학습 시작 전에** 정하는 것이 좋다
- 학습용 GPU(학과 서버, Colab 등). CPU로 시작은 가능
- 역할 분담 ([PLAN.md](docs/PLAN.md) 12장)
- 학습 모델을 시연할 PC: **Windows 또는 Apple Silicon Mac**이어야 한다(ONNX Runtime이 Intel Mac을 지원하지 않음)

자세한 진행 상황은 [docs/PROGRESS.md](docs/PROGRESS.md) 0장.

## 6. 처음 받았을 때

1. **JDK 21**을 설치한다(10장). Git도 필요하다.
2. 저장소를 받는다.
   ```bash
   git clone https://github.com/ZAHA034/SourceCode_tetris.git
   cd SourceCode_tetris
   ```
3. 빌드와 테스트를 돌린다. 처음에는 Gradle과 라이브러리를 내려받느라 몇 분 걸린다.
   ```bash
   .\gradlew.bat build     # Windows PowerShell
   ./gradlew build         # macOS / Linux
   ```
   끝에 `테스트 93개: 통과 93, 실패 0, 건너뜀 0`이 나오면 정상이다. Intel Mac에서는 ONNX 관련 테스트가 "건너뜀"으로 나오는데, 이것도 정상이다.
4. IDE에서 연다(9장 끝). 게임은 `gradlew run`으로 띄울 수 있다(아직 예전 게임).
5. 학습·분석 작업을 맡는다면 Python 환경을 만든다(11장).

## 7. 알아 두면 좋은 개념

| 개념 | 설명 |
|---|---|
| **좌표** | 문서·JSON·`core` 코드 모두 **0행이 맨 위, 23행이 바닥**이다. 0~3행은 화면에 안 보이는 숨김 영역. 칸은 `[행, 열]`로 쓴다. 옛 `Board` 코드만 y = 0이 바닥이라 반대다 |
| **회전 박스 위치 `(x, y)`** | 블록 모양이 들어 있는 3×3(I·O는 4×4) 박스의 **왼쪽 위 칸의 (열, 행)**. 칸 좌표와 순서가 반대이니 주의 |
| **배치 키** | AI가 고르는 "자리"의 이름. 예: `h0\|full\|21,3;21,4;21,5;22,4` = 홀드 안 씀, 정식 T-spin, 칸 4개. 같은 칸이라도 T-spin 여부가 다르면 다른 자리다 |
| **애프터스테이트** | 블록을 놓고 줄 삭제·공격 계산까지 끝낸 직후의 상태. 딥러닝 모델은 이것의 좋고 나쁨을 점수로 매긴다 |
| **시드** | 같은 시드면 블록 순서와 난수가 늘 같다. 두 플레이어는 같은 시드로 같은 블록을 받는다 |
| **픽스처** | `fixtures/`의 JSON 테스트 사례. 규칙의 일부로 취급한다 |
| **모델 꼬리표** | ONNX 파일 안에 적는 형식 버전과 규칙 버전. 게임의 규칙 버전과 다르면 그 모델을 쓰지 않는다 |

## 8. 팀 작업 규칙

- **규칙을 바꿀 때는 순서를 지킨다:** `fixtures/`의 사례를 먼저 고치고 → [RULES.md](docs/RULES.md)의 규칙 버전을 올리고 → Java·Python 코드를 고친다. 규칙 버전이 바뀌면 학습한 모델도 다시 만들어야 한다.
- **커밋 전에 `gradlew build`가 통과하고 경고가 0인지 확인한다.**
- **도구·라이브러리를 추가하면 같은 커밋에서 이 README(10·11장)를 고친다.**
- **모델 입력 형식을 바꿀 때는** [MODEL_IO.md](docs/MODEL_IO.md) → `fixtures/model_io/` → Java·Python 코드 순서로 고치고, `python/tools/make_test_model.py`로 시험 모델을 다시 만든다.
- 손으로 만든 테스트 사례에는 계산 과정을 `note`에 남긴다. 구현이 낸 값을 그대로 기대값으로 붙여 넣지 않는다.
- 줄바꿈은 `.gitattributes`가 LF로 맞춘다(Windows 배치 파일만 CRLF). `python/.venv/`, `build/`, `.idea/`는 올리지 않는다.
- `python/requirements.txt`는 **ASCII로만** 쓴다(한국어 Windows에서 pip이 한글을 읽지 못한다).

## 9. 빌드·실행 명령

JDK 21만 설치돼 있으면 된다. Gradle은 `gradlew`가 처음 실행될 때 자동으로 내려받는다.

```bash
# Windows PowerShell (Windows 11 기본 터미널). 앞의 .\ 가 필요하다
.\gradlew.bat run      # 게임 실행
.\gradlew.bat build    # 컴파일 + 모든 테스트

# Windows 명령 프롬프트(cmd)
gradlew run
gradlew build

# macOS / Linux
./gradlew run
./gradlew build
```

아래 표의 `gradlew`는 줄여 쓴 것이다. PowerShell에서는 `.\gradlew.bat`, macOS·Linux에서는 `./gradlew`로 입력한다.

| 명령 | 하는 일 |
|---|---|
| `gradlew run` | 게임 실행 (`kr.ac.jbnu.se.tetris.Tetris`, 아직 예전 게임) |
| `gradlew build` | 컴파일과 모든 테스트(공통 픽스처 포함) |
| `gradlew test` | 모든 테스트. 끝에 `테스트 N개: 통과 …, 실패 …` 요약이 나오고, 자세한 결과는 `build/reports/tests/test/index.html` |
| `gradlew fixtures` | 공통 픽스처(`fixtures/`)만 실행. 규칙 엔진이 [RULES.md](docs/RULES.md)대로 동작하는지 확인 |
| `gradlew test -PfixturesDir=<경로>` | 다른 폴더의 픽스처로 테스트 (픽스처를 고치기 전에 시험할 때) |
| `gradlew bench --args="5000 1"` | 자리 찾기 속도 측정과 경로 검증 (블록 수, 시드) |

> **저장소를 OneDrive 아래(바탕 화면 등)에 두어도 된다.** OneDrive는 폴더마다 읽기 전용 속성을 붙이는데, Windows에서는 읽기 전용 폴더를 지울 수 없어 Gradle이 `Unable to delete directory`로 멈춘다. `build.gradle.kts`가 빌드를 시작할 때 `build/`와 `.gradle/` 아래 폴더의 이 속성을 먼저 풀어 준다.

**IDE**

- **IntelliJ IDEA:** `File > Open`으로 저장소 폴더(또는 `build.gradle.kts`)를 열면 Gradle 프로젝트로 인식한다. 프로젝트 JDK는 21로 맞춘다. `.idea/`, `*.iml`은 저장소에 올리지 않는다.
- **VS Code:** "Extension Pack for Java"와 "Gradle for Java" 확장을 설치하고 폴더를 연다.

## 10. 설치와 사용 도구

### 10.1 설치해야 하는 것

| 도구 | 버전 | 용도 | 설치 |
|---|---|---|---|
| **JDK** | 21 | Java 컴파일·실행, Gradle 실행 | Windows: `winget install EclipseAdoptium.Temurin.21.JDK` / macOS: `brew install --cask temurin@21` / 또는 [adoptium.net](https://adoptium.net) |
| **Git** | 2.x | 소스 관리 | Windows: `winget install Git.Git` / macOS: `xcode-select --install` 또는 `brew install git` |
| **Python** | 3.11 | 학습 AI, 데이터 분석 (게임 실행에는 필요 없음) | Windows: `winget install Python.Python.3.11` / macOS: `brew install python@3.11` |

- JDK 21이 아닌 다른 버전이 설치돼 있어도 괜찮다. Gradle이 JDK 21을 찾지 못하면 자동으로 내려받는다(아래 foojay 플러그인). 다만 Gradle 자체를 실행하려면 JDK 17 이상이 하나는 있어야 한다.
- Windows에서 설치 직후에는 **새 터미널을 열어야** PATH가 반영된다.

### 10.2 자동으로 받아지는 것 (설치 불필요)

| 도구·라이브러리 | 버전 | 용도 | 설정 위치 |
|---|---|---|---|
| Gradle (Wrapper) | 9.8.0 | 빌드 도구. `gradlew`가 내려받고 SHA-256을 확인한다 | [gradle/wrapper/gradle-wrapper.properties](gradle/wrapper/gradle-wrapper.properties) |
| foojay-resolver-convention | 1.0.0 | JDK 21이 없으면 자동으로 내려받는 Gradle 플러그인 | [settings.gradle.kts](settings.gradle.kts) |
| JUnit (Jupiter) | 6.1.3 | 테스트 프레임워크. JUnit 5와 같은 API(`@Test`, `@TestFactory`)이며 Java 17 이상 필요 | [build.gradle.kts](build.gradle.kts) (테스트 전용) |
| Jackson Databind | 2.22.3 | JSON 읽기·쓰기. 지금은 픽스처를 읽는 테스트에서만 쓴다 | [build.gradle.kts](build.gradle.kts) (테스트 전용) |
| ONNX Runtime (Java) | 1.30.0 | Python에서 학습해 내보낸 `.onnx` 모델을 게임 안에서 실행 ([docs/MODEL_IO.md](docs/MODEL_IO.md)) | [build.gradle.kts](build.gradle.kts) |

라이브러리는 [Maven Central](https://central.sonatype.com)에서 받는다. 버전을 올릴 때는 `build.gradle.kts`와 이 표를 함께 고친다.

> **ONNX Runtime이 도는 플랫폼:** jar 안에 **Windows x64, Linux x64·arm64, macOS Apple Silicon(M1 이후)** 용 실행 파일만 들어 있다. **Intel Mac**과 ARM Windows에서는 쓸 수 없다. 이런 PC에서도 `gradlew build`는 통과하지만 ONNX 테스트는 "건너뜀"으로 표시되고, 게임에서는 학습 모델 대신 휴리스틱 AI가 쓰인다.

### 10.3 보조 도구

| 파일 | 용도 | 실행 |
|---|---|---|
| [tools/rng_reference.ps1](tools/rng_reference.ps1) | 난수 픽스처 기대값을 따로 계산하는 참조 구현 | Windows PowerShell: `powershell -ExecutionPolicy Bypass -File tools\rng_reference.ps1` |
| [python/tools/make_test_model.py](python/tools/make_test_model.py) | 시험용 ONNX 모델과 `fixtures/model_io` 사례 생성 | 11장의 Python 환경에서 `python python/tools/make_test_model.py` |

## 11. Python 환경 (학습·분석)

게임 실행에는 필요 없다. 학습 모델을 만들거나 분석할 때만 쓴다. 가상환경은 `python/.venv`에 만들고 저장소에는 올리지 않는다.

**Windows (PowerShell)**

```powershell
py -3.11 -m venv python\.venv                 # 가상환경 만들기 (처음 한 번)

# 가상환경 켜기. 처음 한 번은 스크립트 실행을 허용해야 한다(현재 사용자에게만 적용)
Set-ExecutionPolicy -Scope CurrentUser RemoteSigned
python\.venv\Scripts\Activate.ps1

python -m pip install --upgrade pip
python -m pip install -r python\requirements.txt
python python\tools\make_test_model.py        # 시험용 ONNX 모델과 fixtures/model_io 사례 다시 만들기
```

실행 정책을 바꾸고 싶지 않으면 켜지 말고 `python\.venv\Scripts\python.exe -m pip ...`처럼 가상환경의 python을 직접 불러도 된다. cmd에서는 `python\.venv\Scripts\activate.bat`로 켠다.

**macOS / Linux**

```bash
python3.11 -m venv python/.venv               # Homebrew 는 python 이 아니라 python3.11 명령을 만든다
source python/.venv/bin/activate              # 켠 뒤에는 python 명령을 쓸 수 있다

python -m pip install --upgrade pip
python -m pip install -r python/requirements.txt
python python/tools/make_test_model.py
```

| 패키지 | 버전 | 용도 |
|---|---|---|
| numpy | 2.4.6 | 모델 입력 텐서 만들기 |
| onnx | 1.23.0 | ONNX 모델 만들기·검사 |
| onnxruntime | 1.30.0 | 내보낸 모델을 Python에서 실행해 확인. Java 쪽 ONNX Runtime과 같은 버전으로 맞춘다 |

버전은 [python/requirements.txt](python/requirements.txt)에 고정한다. 학습 단계가 시작되면 **PyTorch** 등이 추가된다(그때 이 표도 고친다).

## 12. 폴더 구조

```
build.gradle.kts, settings.gradle.kts, gradlew*   Gradle 빌드 설정
src/main/java/kr/ac/jbnu/se/tetris/                게임 (Swing, 아직 예전 코드: Board, Shape, Tetris, Tetrominoes)
src/main/java/kr/ac/jbnu/se/tetris/core/           규칙 엔진 (화면과 무관, RULES.md 구현, GameModel 포함)
src/main/java/kr/ac/jbnu/se/tetris/ai/             AI 부품: 애프터스테이트, 모델 입력 인코더, 점수 매기기(ONNX, 기준 AI)
src/test/java/kr/ac/jbnu/se/tetris/                테스트: 공통 픽스처(FixtureTest), GameModel·AI 단위 테스트, 성능 측정(PlacementBench)
fixtures/                                          Java·Python 공통 테스트 데이터 (JSON, 시험용 .onnx)
python/tetris_ai/                                  Python 패키지 (모델 입력 형식)
python/tools/                                      Python 보조 스크립트
docs/                                              계획서, 규칙 명세, 픽스처 형식, 모델 입출력 형식, 진행 상황
tools/                                             보조 스크립트
REFACTORING.md                                     기존 코드 정리 기록 (2026-09-26)
```

## 13. 문서 지도

| 문서 | 내용 | 이런 때 읽는다 |
|---|---|---|
| [docs/PROGRESS.md](docs/PROGRESS.md) | 진행 상황, 결정 기록, 다음 작업 | 지금 어디까지 왔는지 알고 싶을 때 (0장부터) |
| [docs/PLAN.md](docs/PLAN.md) | 구현 계획서 v5 (목표, 구조, 난이도, 클러스터링, 학습 설계, 일정, 리스크) | 전체 설계를 알고 싶을 때. 학습 AI는 9장 |
| [docs/RULES.md](docs/RULES.md) | 대전 규칙 명세 0.3. Java와 Python이 똑같이 구현해야 하는 유일한 기준 | 규칙 관련 코드를 짜거나 고칠 때 |
| [docs/FIXTURES.md](docs/FIXTURES.md) | 공통 테스트 사례 형식 | 테스트 사례를 추가할 때 |
| [docs/MODEL_IO.md](docs/MODEL_IO.md) | 학습 모델(ONNX) 입력·출력 형식, 꼬리표, 페르소나 모델 파일 | 모델을 학습·내보내기하거나 Java에서 불러올 때 |
| [REFACTORING.md](REFACTORING.md) | 09-26 기존 코드 정리 기록 | 옛 게임 코드를 고칠 때 |

## 14. 커밋 기록 요약

| 커밋 | 내용 |
|---|---|
| `afe399b` | 기존 코드 리팩터링 반영 (버그 5건 수정) |
| `5be8677` | 규칙 명세, 규칙 엔진, 공통 테스트 사례 추가 |
| `0c0c807` | 보드 10 × 24 확정, 규칙 0.2, 독립 검증 반영 |
| `80b526d` | Gradle 도입, 표준 폴더 구조 |
| `85d6955` | 테스트를 JUnit 6 + Jackson으로 |
| `2c7a2c0` | 학습 모델(ONNX) 실행 준비: 입력 형식, Java 실행기, Python 환경 |
| `00ed4c3`, `2d5d505` | 계획서 v4, 진행 보고서, 재현 시험과 독립 리뷰에서 나온 문제 수정 |
| `a990d7e` | `GameModel`: 한 판 진행 |
| `46a97ef` | 규칙 0.3: 과제 3번(지운 줄 수만큼 공격) |
| `fbf4521` | 계획서 v5: 딥러닝 학습 설계 확정 |
