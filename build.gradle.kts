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

    // 테스트: JUnit 6 (JUnit 5 와 같은 Jupiter API), 픽스처 JSON 읽기용 Jackson
    testImplementation(platform("org.junit:junit-bom:6.1.3"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
    testImplementation("com.fasterxml.jackson.core:jackson-databind:2.22.3")
}

application {
    mainClass = "kr.ac.jbnu.se.tetris.Tetris"
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.compilerArgs.add("-Xlint:all")
}

// 공통 픽스처 폴더. 다른 폴더로 돌려 보려면: gradlew test -PfixturesDir=<경로>
val fixturesDir: String = providers.gradleProperty("fixturesDir")
    .getOrElse(layout.projectDirectory.dir("fixtures").asFile.absolutePath)

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
    systemProperty("fixtures.dir", fixturesDir)
    // 픽스처 JSON 만 바뀌어도 테스트를 다시 돌리도록 입력으로 등록한다.
    inputs.dir(fixturesDir).withPropertyName("fixtures").withPathSensitivity(PathSensitivity.RELATIVE)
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

// 배치 탐색 속도 측정과 경로 재생 검증. 예: gradlew bench --args="5000 1" (블록 수, 시드)
tasks.register<JavaExec>("bench") {
    group = "verification"
    description = "PlacementFinder 속도를 재고 모든 경로를 재생해 검증한다."
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass = "kr.ac.jbnu.se.tetris.fixture.PlacementBench"
    jvmArgs("-Dstdout.encoding=UTF-8")
}
