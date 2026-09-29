plugins {
    application
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(21)
    }
}

repositories {
    mavenCentral()
}

application {
    mainClass = "kr.ac.jbnu.se.tetris.Tetris"
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.compilerArgs.add("-Xlint:all")
}

// 공통 픽스처(fixtures/)를 core 규칙 엔진으로 돌린다. `gradlew check` 에 포함된다.
// 임시 main 러너이며, 다음 단계에서 JUnit 테스트로 옮긴다.
val fixtures = tasks.register<JavaExec>("fixtures") {
    group = "verification"
    description = "fixtures/ 의 공통 픽스처를 모두 실행한다 (docs/FIXTURES.md)."
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass = "kr.ac.jbnu.se.tetris.fixture.FixtureRunner"
    args(layout.projectDirectory.dir("fixtures").asFile.absolutePath)
    jvmArgs("-Dstdout.encoding=UTF-8")
}

tasks.check {
    dependsOn(fixtures)
}

// 아직 JUnit 테스트가 없다(픽스처는 위의 main 러너로 돈다). JUnit 으로 옮기면 지운다.
tasks.test {
    failOnNoDiscoveredTests = false
}

// 배치 탐색 속도 측정과 경로 재생 검증. 예: gradlew bench --args="5000 1" (블록 수, 시드)
tasks.register<JavaExec>("bench") {
    group = "verification"
    description = "PlacementFinder 속도를 재고 모든 경로를 재생해 검증한다."
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass = "kr.ac.jbnu.se.tetris.fixture.PlacementBench"
    jvmArgs("-Dstdout.encoding=UTF-8")
}
