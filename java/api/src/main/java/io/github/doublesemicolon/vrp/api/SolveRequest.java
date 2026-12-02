package io.github.doublesemicolon.vrp.api;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

/**
 * POST /api/solve の本文。インスタンスの形 (coords・demands・capacity) は結果ファイル (vrp-run/1) と同じで、
 * 添字 0 が depot。
 * <pre>
 * {
 *   "coords": [[500, 500], [120, 340], [760, 80]],
 *   "demands": [0, 3, 5],
 *   "capacity": 30,
 *   "solvers": ["nn", "nn+vnd", "nn+alns"],
 *   "time_limit_sec": 1.0,
 *   "seed": 0
 * }
 * </pre>
 * solvers・time_limit_sec・seed は省略できる (既定は {@link Limits})。値の検査は {@link SolveService} が行う。
 * ここでは「無い」ことを null で受け取りたいので、int や double ではなく箱の型にしている。
 *
 * @param timeLimitSec ALNS の時間制限 (秒)。ほかのソルバは局所最適になった時点で止まるので使わない
 * @param seed         ALNS の乱数のシード
 */
public record SolveRequest(
        List<List<Double>> coords,
        List<Integer> demands,
        Integer capacity,
        List<String> solvers,
        @JsonProperty("time_limit_sec") Double timeLimitSec,
        Long seed) {}
