# SourceCode_tetris

2인용 테트리스 팀 프로젝트. 플레이어가 **난이도**와 **AI 페르소나**(공격형·수비형·T-spin 전문)를 골라 AI와 대전하는 게임을 목표로 한다.

- 게임과 휴리스틱 AI는 **Java**로 작성한다.
- 학습 기반 AI는 **Python**에서 학습해 ONNX 파일로 내보내고, Java에서 불러 실행한다(게임 실행 중에는 Python이 필요 없다).
- 전체 계획은 [docs/PLAN.md](docs/PLAN.md), 규칙은 [docs/RULES.md](docs/RULES.md), 진행 상황은 [docs/PROGRESS.md](docs/PROGRESS.md).

> 이 문서는 **설치하거나 사용하는 도구를 모두** 적는 곳이다. 도구·라이브러리를 추가하거나 바꾸면 같은 커밋에서 이 문서도 고친다.

---

## 1. 빠른 시작

JDK 21만 설치돼 있으면 된다. Gradle은 `gradlew`가 처음 실행될 때 자동으로 내려받는다.

```bash
# Windows (PowerShell, cmd)
gradlew.bat run        # 게임 실행
gradlew.bat build      # 컴파일 + 공통 픽스처 검사

# macOS / Linux
./gradlew run
./gradlew build
```

| 명령 | 하는 일 |
|---|---|
| `gradlew run` | 게임 실행 (`kr.ac.jbnu.se.tetris.Tetris`) |
| `gradlew build` | 컴파일과 모든 테스트(공통 픽스처 포함) |
| `gradlew test` | 모든 테스트. 끝에 `테스트 N개: 통과 …, 실패 …` 요약이 나오고, 자세한 결과는 `build/reports/tests/test/index.html` |
| `gradlew fixtures` | 공통 픽스처(`fixtures/`)만 실행. 규칙 엔진이 [RULES.md](docs/RULES.md)대로 동작하는지 확인 |
| `gradlew test -PfixturesDir=<경로>` | 다른 폴더의 픽스처로 테스트 (픽스처를 고치기 전에 시험할 때) |
| `gradlew bench --args="5000 1"` | 배치 탐색 속도 측정과 경로 검증 (블록 수, 시드) |

처음 실행할 때는 Gradle 배포본(약 150MB)과 라이브러리를 내려받으므로 인터넷 연결이 필요하고 시간이 조금 걸린다.

## 2. 설치해야 하는 것

| 도구 | 버전 | 용도 | 설치 |
|---|---|---|---|
| **JDK** | 21 | Java 컴파일·실행, Gradle 실행 | Windows: `winget install EclipseAdoptium.Temurin.21.JDK` / macOS: `brew install --cask temurin@21` / 또는 [adoptium.net](https://adoptium.net) |
| **Git** | 2.x | 소스 관리 | Windows: `winget install Git.Git` / macOS: `xcode-select --install` 또는 `brew install git` |
| **Python** | 3.11 | 학습 AI, 데이터 분석 (게임 실행에는 필요 없음) | Windows: `winget install Python.Python.3.11` / macOS: `brew install python@3.11` |

- JDK 21이 아닌 다른 버전이 설치돼 있어도 괜찮다. Gradle이 JDK 21을 찾지 못하면 자동으로 내려받는다(아래 foojay 플러그인). 다만 Gradle 자체를 실행하려면 JDK 17 이상이 하나는 있어야 한다.
- Windows에서 설치 직후에는 **새 터미널을 열어야** PATH가 반영된다.

## 3. 자동으로 받아지는 것 (설치 불필요)

| 도구·라이브러리 | 버전 | 용도 | 설정 위치 |
|---|---|---|---|
| Gradle (Wrapper) | 9.8.0 | 빌드 도구. `gradlew`가 내려받고 SHA-256을 확인한다 | [gradle/wrapper/gradle-wrapper.properties](gradle/wrapper/gradle-wrapper.properties) |
| foojay-resolver-convention | 1.0.0 | JDK 21이 없으면 자동으로 내려받는 Gradle 플러그인 | [settings.gradle.kts](settings.gradle.kts) |
| JUnit (Jupiter) | 6.1.3 | 테스트 프레임워크. JUnit 5와 같은 API(`@Test`, `@TestFactory`)이며 Java 17 이상 필요 | [build.gradle.kts](build.gradle.kts) (테스트 전용) |
| Jackson Databind | 2.22.3 | JSON 읽기·쓰기. 지금은 픽스처를 읽는 테스트에서만 쓴다 | [build.gradle.kts](build.gradle.kts) (테스트 전용) |

라이브러리는 [Maven Central](https://central.sonatype.com)에서 받는다. 버전을 올릴 때는 `build.gradle.kts`와 이 표를 함께 고친다.

## 4. IDE

- **IntelliJ IDEA:** `File > Open`으로 저장소 폴더(또는 `build.gradle.kts`)를 열면 Gradle 프로젝트로 인식한다. 프로젝트 JDK는 21로 맞춘다. `.idea/`, `*.iml`은 저장소에 올리지 않는다.
- **VS Code:** "Extension Pack for Java"와 "Gradle for Java" 확장을 설치하고 폴더를 연다.

## 5. 폴더 구조

```
build.gradle.kts, settings.gradle.kts, gradlew*   Gradle 빌드 설정
src/main/java/kr/ac/jbnu/se/tetris/                게임 (Swing)
src/main/java/kr/ac/jbnu/se/tetris/core/           규칙 엔진 (화면과 무관, RULES.md 구현)
src/test/java/kr/ac/jbnu/se/tetris/fixture/        공통 픽스처 테스트(FixtureTest), 성능 측정(PlacementBench)
fixtures/                                          Java·Python 공통 테스트 데이터 (JSON)
docs/                                              계획서, 규칙 명세, 픽스처 형식, 진행 상황
tools/                                             보조 스크립트
REFACTORING.md                                     기존 코드 정리 기록 (2026-09-26)
```

## 6. 보조 도구

| 파일 | 용도 | 실행 |
|---|---|---|
| [tools/rng_reference.ps1](tools/rng_reference.ps1) | 난수 픽스처 기대값을 따로 계산하는 참조 구현 | Windows PowerShell: `powershell -ExecutionPolicy Bypass -File tools\rng_reference.ps1` |

## 7. 문서

| 문서 | 내용 |
|---|---|
| [docs/PLAN.md](docs/PLAN.md) | 구현 계획서 |
| [docs/RULES.md](docs/RULES.md) | 대전 규칙 명세. Java와 Python이 똑같이 구현해야 하는 유일한 기준 |
| [docs/FIXTURES.md](docs/FIXTURES.md) | 공통 픽스처 형식 |
| [docs/PROGRESS.md](docs/PROGRESS.md) | 진행 상황과 결정 사항 |
