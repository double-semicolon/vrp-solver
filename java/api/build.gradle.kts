// 解く API と、ブラウザで試す画面 (Step 5)。Spring Boot を使うのはこのサブプロジェクトだけ。
//   ./gradlew :api:bootRun      http://localhost:8080 で画面、POST /api/solve で API
// 探索は core を呼ぶだけで、ここには書かない。JSON は Spring が持っている Jackson で読み書きするので、
// 結果ファイル用の json には依存しない。
plugins {
    id("org.springframework.boot") version "4.1.3"
}

dependencies {
    implementation(project(":core"))
    // ライブラリの版は Spring Boot が決めた組み合わせに揃える
    implementation(platform(org.springframework.boot.gradle.plugin.SpringBootPlugin.BOM_COORDINATES))
    implementation("org.springframework.boot:spring-boot-starter-webmvc")

    testImplementation("org.springframework.boot:spring-boot-starter-webmvc-test")
}
