package io.github.doublesemicolon.vrp.api;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * 解く API と画面を出すサーバ。
 * <pre>
 *   ./gradlew :api:bootRun
 *   http://localhost:8080          画面 (resources/static/index.html)
 *   POST /api/solve                解く ({@link SolveController})
 *   GET  /api/limits               受け付ける大きさの上限
 * </pre>
 */
@SpringBootApplication
public class ApiApplication {
    public static void main(String[] args) {
        SpringApplication.run(ApiApplication.class, args);
    }
}
