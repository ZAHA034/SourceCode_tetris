import java.nio.file.Files
import org.gradle.api.tasks.testing.logging.TestExceptionFormat

plugins {
    application
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(21)
    }
}

// 저장소가 OneDrive 아래 있으면 OneDrive 가 폴더마다 읽기 전용 속성을 붙이고(파일은 그대로),
// Windows 는 읽기 전용 폴더를 지우지 못하게 해서 Gradle 이 "Unable to delete directory" 로 멈춘다.
// 그래서 빌드를 시작할 때 build/ 와 .gradle/ 아래 폴더의 읽기 전용 속성을 먼저 푼다.
// 한 번 푼 폴더에 OneDrive 가 다시 붙이지는 않는다(2026-10-01 확인). Windows 가 아니면 아무것도 하지 않는다.
if (System.getProperty("os.name").startsWith("Windows")) {
    listOf(layout.buildDirectory.get().asFile, file(".gradle"))
        .filter { it.isDirectory }
        .flatMap { root -> root.walkTopDown().filter { it.isDirectory }.toList() }
        .forEach { dir -> runCatching { Files.setAttribute(dir.toPath(), "dos:readonly", false) } }
}

repositories {
    mavenCentral()
}

dependencies {
    // Python 에서 학습해 ONNX 로 내보낸 모델을 게임 안에서 실행한다 (docs/MODEL_IO.md)
    implementation("com.microsoft.onnxruntime:onnxruntime:1.30.0")
    // JSON: 학습용 대전 계획·기록(docs/TRAINING.md 7장)과 테스트의 픽스처
    implementation("com.fasterxml.jackson.core:jackson-databind:2.22.3")

    // 테스트: JUnit 6 (JUnit 5 와 같은 Jupiter API)
    testImplementation(platform("org.junit:junit-bom:6.1.3"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

application {
    mainClass = "kr.ac.jbnu.se.tetris.ui.TetrisApp"
}

// gradlew run -Dtetris.fullscreen=true 처럼 준 tetris.* 설정을 게임 JVM 으로 넘긴다 (docs/GAME.md 4장, TRAINING.md 10.9).
tasks.named<JavaExec>("run") {
    jvmArgs("-Dstdout.encoding=UTF-8")
    systemProperties(System.getProperties().filterKeys { it.toString().startsWith("tetris.") }
        .mapKeys { it.key.toString() })
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.compilerArgs.add("-Xlint:all")
}

// 공통 픽스처 폴더. 다른 폴더로 돌려 보려면: gradlew test -PfixturesDir=<경로>
val fixturesDir: String = providers.gradleProperty("fixturesDir")
    .getOrElse(layout.projectDirectory.dir("fixtures").asFile.absolutePath)

// 시험과 화면 확인·벤치 도구가 사용자의 것을 건드리지 않게 하는 JVM 설정 (settings 패키지 설명 3장):
// 창 없이, 진짜 소리 장치를 열지 않고(tetris.sound), 사용자 설정 폴더의 저장 파일을 읽거나 쓰지 않고(tetris.config),
// 사람 대 AI 판을 끝까지 돌려도 runs/human 에 승률 자료를 남기지 않는다(tetris.records). 기록이 필요한 시험은 임시 폴더를 준다.
val sandboxProperties = mapOf(
    "java.awt.headless" to "true",
    "tetris.sound" to "off",
    "tetris.config" to "off",
    "tetris.records" to "off",
)
val sandboxJvmArgs = sandboxProperties.map { (k, v) -> "-D$k=$v" }

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
    systemProperty("fixtures.dir", fixturesDir)
    systemProperties(sandboxProperties)
    // 픽스처 JSON 이나 모델 묶음(models/, 묶음을 쓰는 시험)만 바뀌어도 테스트를 다시 돌리도록 입력으로 등록한다.
    inputs.dir(fixturesDir).withPropertyName("fixtures").withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.files(fileTree("models")).withPropertyName("models").withPathSensitivity(PathSensitivity.RELATIVE)
    testLogging {
        events("failed")
        exceptionFormat = TestExceptionFormat.FULL
    }
    addTestListener(object : TestListener {
        override fun beforeSuite(suite: TestDescriptor) {}
        override fun beforeTest(testDescriptor: TestDescriptor) {}
        override fun afterTest(testDescriptor: TestDescriptor, result: TestResult) {}
        override fun afterSuite(suite: TestDescriptor, result: TestResult) {
            if (suite.parent == null) {
                println("테스트 ${result.testCount}개: 통과 ${result.successfulTestCount}, " +
                    "실패 ${result.failedTestCount}, 건너뜀 ${result.skippedTestCount}")
            }
        }
    })
}

// 공통 픽스처만 돌린다 (docs/FIXTURES.md). `gradlew test` 와 `gradlew build` 에도 포함돼 있다.
tasks.register<Test>("fixtures") {
    group = "verification"
    description = "fixtures/ 의 공통 픽스처만 실행한다 (docs/FIXTURES.md)."
    testClassesDirs = sourceSets.test.get().output.classesDirs
    classpath = sourceSets.test.get().runtimeClasspath
    filter {
        includeTestsMatching("kr.ac.jbnu.se.tetris.fixture.FixtureTest")
    }
}

// 대전 계획 파일(plan-1)대로 AI 끼리 블록 동기 대전을 여러 스레드로 두고 기록(match-1)을 남긴다 (docs/TRAINING.md 6, 7장).
// 학습 루프가 세대마다 부른다. 예: gradlew match --args="runs/r01/gen-000/plan.json"
tasks.register<JavaExec>("match") {
    group = "application"
    description = "대전 계획 파일대로 AI 끼리 대전시키고 기록을 남긴다 (docs/TRAINING.md)."
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass = "kr.ac.jbnu.se.tetris.train.MatchMain"
    jvmArgs("-Dstdout.encoding=UTF-8")
}

// fixtures/match 를 다시 만든다 (docs/FIXTURES.md 5.10). 기록 형식이나 엔진을 바꿨을 때만 쓴다.
tasks.register<JavaExec>("matchFixture") {
    group = "verification"
    description = "Java 대전 러너로 fixtures/match 의 기록 사례를 다시 만든다."
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass = "kr.ac.jbnu.se.tetris.train.MatchFixtureTool"
    args(layout.projectDirectory.dir("fixtures/match").asFile.absolutePath)
    jvmArgs("-Dstdout.encoding=UTF-8")
}

// 배치 탐색 속도 측정과 경로 재생 검증. 예: gradlew bench --args="5000 1" (블록 수, 시드)
tasks.register<JavaExec>("bench") {
    group = "verification"
    description = "PlacementFinder 속도를 재고 모든 경로를 재생해 검증한다."
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass = "kr.ac.jbnu.se.tetris.fixture.PlacementBench"
    jvmArgs("-Dstdout.encoding=UTF-8")
    jvmArgs(sandboxJvmArgs)
}

// 화면을 창 없이 그림 파일(build/screens/*.png)로 그린다. 레이아웃 확인용 (docs/GAME.md 7장).
tasks.register<JavaExec>("screenshot") {
    group = "verification"
    description = "메뉴·대전·결과 화면을 build/screens 에 PNG 로 그린다."
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass = "kr.ac.jbnu.se.tetris.ui.ScreenshotTool"
    jvmArgs("-Dstdout.encoding=UTF-8")
    jvmArgs(sandboxJvmArgs)
}

// 게임의 난이도 단계를 가상 시간 모드로 잰다: 실행 실패율, 초당 블록 수, 이웃 단계 사이 승률 (docs/GAME.md 6장).
// 예: gradlew levelBench --args="runs/levels01/levels.json 16 3" (결과 파일, 짝마다 판 수, 스레드)
tasks.register<JavaExec>("levelBench") {
    group = "verification"
    description = "models/ 의 난이도 단계를 가상 시간 모드로 대전시켜 잰다."
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass = "kr.ac.jbnu.se.tetris.ai.LevelBench"
    jvmArgs("-Dstdout.encoding=UTF-8")
    jvmArgs(sandboxJvmArgs)
}

// AI 한 번의 결정 시간을 잰다 (docs/GAME.md 5장). 예: gradlew decisionBench --args="5 5 4 4 prefetch"
// (P1 단계, P2 단계, 판 수, 연산 스레드, prefetch 를 주면 실제 시간 + 미리 고르기)
tasks.register<JavaExec>("decisionBench") {
    group = "verification"
    description = "AI 의 결정 시간(가상 시간, 또는 실제 시간 + 미리 고르기)을 잰다."
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass = "kr.ac.jbnu.se.tetris.ai.DecisionBench"
    jvmArgs("-Dstdout.encoding=UTF-8")
    jvmArgs(sandboxJvmArgs)
}

// 사용자 설정 "AI 속도"(50~150%)로 바꾼 AI 를 가상 시간 모드로 잰다: 초당 블록 수, 실행 실패율, 생각 중 고정 (PLAN 4.3, 7장).
// 예: gradlew speedBench --args="build/speed.json 1,3,5 50,100,150 4 120 3" (결과 파일, 단계, 속도, 판 수, 판 상한 초, 스레드)
tasks.register<JavaExec>("speedBench") {
    group = "verification"
    description = "AI 속도마다 AI 의 초당 블록 수와 실행 실패율을 가상 시간 모드로 잰다."
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass = "kr.ac.jbnu.se.tetris.ai.SpeedBench"
    jvmArgs("-Dstdout.encoding=UTF-8")
    jvmArgs(sandboxJvmArgs)
}

// 실제 시간으로 판을 돌리며 화면이 겪는 멈춤(잠금 대기, 보드 늦음)과 미리 고르기 적중률을 잰다 (docs/GAME.md 5장).
// 예: gradlew realtimeBench --args="60 5 100" (초, 단계, AI 속도 %). 판 기록은 언제나 끈다.
tasks.register<JavaExec>("realtimeBench") {
    group = "verification"
    description = "실제 시간 판에서 화면의 잠금 대기와 보드 늦음을 잰다."
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass = "kr.ac.jbnu.se.tetris.ui.RealtimeBench"
    jvmArgs("-Dstdout.encoding=UTF-8")
    jvmArgs(sandboxJvmArgs)
}

// 설정·도움말 화면, 색 묶음, 아이콘을 창 없이 build/screens-prep 에 PNG 로 그린다 (ui.ScreensPreview).
tasks.register<JavaExec>("screensPreview") {
    group = "verification"
    description = "설정·도움말 화면, 색 묶음, 아이콘을 build/screens-prep 에 PNG 로 그린다."
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass = "kr.ac.jbnu.se.tetris.ui.ScreensPreview"
    jvmArgs("-Dstdout.encoding=UTF-8")
    jvmArgs(sandboxJvmArgs)
}

// 모든 효과음을 WAV 로 build/sfx-preview 에 쓰고 소리마다 들리는 크기를 찍는다 (audio.SoundPreview).
// 들어 보려면: gradlew soundPreview --args="build/sfx-preview play" (그때만 기본 소리 장치를 연다)
tasks.register<JavaExec>("soundPreview") {
    group = "verification"
    description = "효과음을 build/sfx-preview 에 WAV 로 쓰고 크기를 찍는다 (play 를 주면 들려준다)."
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass = "kr.ac.jbnu.se.tetris.audio.SoundPreview"
    jvmArgs("-Dstdout.encoding=UTF-8", "-Dtetris.config=off", "-Dtetris.records=off")
}

// 모래 AI 를 단계마다 가상 시간으로 두며 잰다 (sand/ai 패키지 설명). 예: gradlew sandBench --args="0-5 12 240 6"
// (단계, 판 수, 초, 스레드). -Dsand.weights=… 같은 sand.* 설정은 그대로 넘긴다.
tasks.register<JavaExec>("sandBench") {
    group = "verification"
    description = "모래 AI 를 단계마다 가상 시간으로 두며 잰다."
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass = "kr.ac.jbnu.se.tetris.sand.ai.SandAiBench"
    jvmArgs("-Dstdout.encoding=UTF-8")
    jvmArgs(sandboxJvmArgs)
    systemProperties(System.getProperties().filterKeys { it.toString().startsWith("sand.") }
        .mapKeys { it.key.toString() })
}
