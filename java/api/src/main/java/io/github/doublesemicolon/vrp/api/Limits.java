package io.github.doublesemicolon.vrp.api;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

/**
 * 受け付ける大きさの上限と既定値。
 *
 * <p>API は誰が何を送ってくるか分からないので、計算の重さを入力で決めさせない。
 * 距離行列は (顧客数 + 1)^2 の大きさになり、ALNS は時間制限まで走り続けるので、
 * 顧客数・時間・同時に解く数の 3 つに上限を付ける。
 */
public final class Limits {
    private Limits() {}

    /** 顧客数の上限。VND は 200 件で数ミリ秒、距離行列は 4 万要素で済む。 */
    public static final int MAX_CUSTOMERS = 200;

    /** ALNS の時間制限の上限 (秒)。 */
    public static final double MAX_TIME_LIMIT_SEC = 5.0;

    /** ALNS の時間制限の既定 (秒)。 */
    public static final double DEFAULT_TIME_LIMIT_SEC = 1.0;

    /** 座標の絶対値の上限。距離を int に収め、差分の計算も long で溢れさせない。 */
    public static final double MAX_COORD = 1_000_000;

    /** 容量の上限。 */
    public static final int MAX_CAPACITY = 1_000_000;

    /** 同時に解くリクエストの数。超えたら待たせず 503 を返す (待たせるとスレッドが溜まる)。 */
    public static final int MAX_CONCURRENT = 2;

    /** 選べるソルバ。 */
    public static final List<String> SOLVERS = List.of("nn", "nn+2opt", "nn+vnd", "nn+alns");

    /** solvers を省略したときに掛けるソルバ。 */
    public static final List<String> DEFAULT_SOLVERS = List.of("nn", "nn+vnd", "nn+alns");

    /** GET /api/limits の返り値。画面が入力欄の上限に使う。 */
    public record View(
            @JsonProperty("max_customers") int maxCustomers,
            @JsonProperty("max_time_limit_sec") double maxTimeLimitSec,
            @JsonProperty("default_time_limit_sec") double defaultTimeLimitSec,
            @JsonProperty("max_capacity") int maxCapacity,
            List<String> solvers,
            @JsonProperty("default_solvers") List<String> defaultSolvers) {}

    public static View view() {
        return new View(MAX_CUSTOMERS, MAX_TIME_LIMIT_SEC, DEFAULT_TIME_LIMIT_SEC, MAX_CAPACITY, SOLVERS, DEFAULT_SOLVERS);
    }
}
