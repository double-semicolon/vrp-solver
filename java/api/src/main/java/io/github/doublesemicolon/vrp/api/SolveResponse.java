package io.github.doublesemicolon.vrp.api;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

/**
 * POST /api/solve の返り値。results は頼まれたソルバの順。
 *
 * @param customers 顧客数 (depot を除く)
 */
public record SolveResponse(int customers, List<Result> results) {

    /**
     * ソルバ 1 つの結果。
     *
     * @param cost       総距離。core が目的関数で採点し直した値 (ソルバが積み上げた値ではない)
     * @param feasible   全顧客を 1 回ずつ訪問し、どのルートも容量に収まっているか
     * @param routes     ルートごとの顧客の添字 (depot の 0 は前後に暗黙で付くので含めない)
     * @param iterations ALNS の反復の回数。ほかのソルバでは出さない
     */
    public record Result(
            String solver,
            long cost,
            boolean feasible,
            @JsonProperty("elapsed_sec") double elapsedSec,
            List<List<Integer>> routes,
            @JsonInclude(JsonInclude.Include.NON_NULL) Long iterations) {}
}
