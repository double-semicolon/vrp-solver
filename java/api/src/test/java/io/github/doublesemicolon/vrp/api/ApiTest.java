package io.github.doublesemicolon.vrp.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.doublesemicolon.vrp.Instance;
import io.github.doublesemicolon.vrp.Objective;
import io.github.doublesemicolon.vrp.Solution;
import io.github.doublesemicolon.vrp.search.Vnd;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalInt;
import java.util.Random;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * サーバを空いているポートで本当に起動し、HTTP で叩いて確かめる。
 *
 * <p>返ってきた解は、API の言い分 (cost・feasible) を信じずに、同じ入力から {@link Instance} を作って
 * 目的関数で採点し直す。core のテストと同じ考え方で、「検算する側は、検算される側のコードを通らない」。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ApiTest {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final HttpClient HTTP = HttpClient.newHttpClient();

    @Value("${local.server.port}")
    private int port;

    @Autowired
    private SolveService service;

    record Reply(int status, String contentType, String text) {
        JsonNode json() {
            return JSON.readTree(text);
        }
    }

    private Reply post(String body) throws IOException, InterruptedException {
        HttpRequest req = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/solve"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        return reply(HTTP.send(req, HttpResponse.BodyHandlers.ofString()));
    }

    private Reply get(String path) throws IOException, InterruptedException {
        HttpRequest req = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).GET().build();
        return reply(HTTP.send(req, HttpResponse.BodyHandlers.ofString()));
    }

    private static Reply reply(HttpResponse<String> res) {
        return new Reply(res.statusCode(), res.headers().firstValue("Content-Type").orElse(""), res.body());
    }

    // ---------------------------------------------------------------- 入力を作る

    /** シード固定のランダムな入力。depot は中央、需要は 1〜9、容量 30。 */
    record Problem(double[][] coords, int[] demands, int capacity) {
        static Problem random(int customers, long seed) {
            Random rnd = new Random(seed);
            double[][] coords = new double[customers + 1][];
            int[] demands = new int[customers + 1];
            coords[0] = new double[] {500, 500};
            for (int i = 1; i <= customers; i++) {
                coords[i] = new double[] {rnd.nextInt(1001), rnd.nextInt(1001)};
                demands[i] = 1 + rnd.nextInt(9);
            }
            return new Problem(coords, demands, 30);
        }

        Instance instance() {
            return new Instance("test", coords, demands, capacity, OptionalInt.empty());
        }

        /** extra は末尾に足す欄 (", \"solvers\": [...]" の形)。 */
        String json(String extra) {
            StringBuilder cs = new StringBuilder();
            StringBuilder ds = new StringBuilder();
            for (int i = 0; i < coords.length; i++) {
                cs.append(i == 0 ? "" : ",").append("[").append((long) coords[i][0]).append(",")
                        .append((long) coords[i][1]).append("]");
                ds.append(i == 0 ? "" : ",").append(demands[i]);
            }
            return "{\"coords\":[" + cs + "],\"demands\":[" + ds + "],\"capacity\":" + capacity + extra + "}";
        }
    }

    private static Solution solutionOf(JsonNode result) {
        List<List<Integer>> routes = new ArrayList<>();
        for (JsonNode r : result.get("routes")) {
            List<Integer> route = new ArrayList<>();
            for (JsonNode c : r) {
                route.add(c.intValue());
            }
            routes.add(route);
        }
        return new Solution(routes);
    }

    // ---------------------------------------------------------------- 解く

    @Test
    void everyReturnedSolutionIsFeasibleAndRescoresToTheReturnedCost() throws Exception {
        Problem p = Problem.random(60, 1);
        Reply res = post(p.json(",\"solvers\":[\"nn\",\"nn+2opt\",\"nn+vnd\",\"nn+alns\"],\"time_limit_sec\":0.3,\"seed\":7"));
        assertEquals(200, res.status(), res.text());
        JsonNode body = res.json();
        assertEquals(60, body.get("customers").intValue());
        JsonNode results = body.get("results");
        assertEquals(4, results.size());

        Instance inst = p.instance();
        List<Long> costs = new ArrayList<>();
        List<String> names = new ArrayList<>();
        for (JsonNode r : results) {
            Solution sol = solutionOf(r);
            assertEquals(List.of(), Objective.validate(inst, sol), r.get("solver").stringValue());
            assertEquals(Objective.solutionCost(inst, sol), r.get("cost").longValue());
            assertTrue(r.get("feasible").booleanValue());
            assertTrue(r.get("elapsed_sec").doubleValue() >= 0);
            names.add(r.get("solver").stringValue());
            costs.add(r.get("cost").longValue());
        }
        // 頼んだ順に返る。後ろのソルバほど前のソルバの解から始めて磨くので、悪くはならない
        assertEquals(List.of("nn", "nn+2opt", "nn+vnd", "nn+alns"), names);
        assertTrue(costs.get(1) <= costs.get(0) && costs.get(2) <= costs.get(1) && costs.get(3) <= costs.get(2),
                "コスト: " + costs);
        assertTrue(costs.get(3) < costs.get(0), "ALNS が最近傍法から何も改善していない: " + costs);

        // 反復の回数を持つのは ALNS だけ。時間で止めるので、制限は超えるが大きくは超えない
        assertTrue(results.get(3).get("iterations").longValue() > 0);
        assertFalse(results.get(0).has("iterations"));
        double alnsSec = results.get(3).get("elapsed_sec").doubleValue();
        assertTrue(alnsSec >= 0.3 && alnsSec < 0.3 + 2.0, "ALNS の時間: " + alnsSec);
    }

    @Test
    void apiReturnsExactlyWhatTheCoreSolverReturns() throws Exception {
        // API は core を呼ぶだけで、解に手を加えない。乱数を使わない VND で、直接呼んだ結果と比べる
        Problem p = Problem.random(80, 2);
        Reply res = post(p.json(",\"solvers\":[\"nn+vnd\"]"));
        assertEquals(200, res.status(), res.text());
        Solution direct = Vnd.solve(p.instance(), Vnd.Config.DEFAULT, "nn+vnd").solution();
        assertEquals(direct, solutionOf(res.json().get("results").get(0)));
    }

    @Test
    void solversAndTimeLimitHaveDefaults() throws Exception {
        Reply res = post(Problem.random(12, 3).json(""));
        assertEquals(200, res.status(), res.text());
        List<String> names = new ArrayList<>();
        res.json().get("results").forEach(r -> names.add(r.get("solver").stringValue()));
        assertEquals(Limits.DEFAULT_SOLVERS, names);
    }

    @Test
    void smallestInputsAreSolved() throws Exception {
        String all = ",\"solvers\":[\"nn\",\"nn+2opt\",\"nn+vnd\",\"nn+alns\"],\"time_limit_sec\":0.1";
        // 顧客 1 人
        Reply one = post("{\"coords\":[[0,0],[3,4]],\"demands\":[0,1],\"capacity\":1" + all + "}");
        assertEquals(200, one.status(), one.text());
        for (JsonNode r : one.json().get("results")) {
            assertEquals(10, r.get("cost").longValue());   // 3-4-5 の三角形を往復
            assertEquals(1, r.get("routes").size());
        }
        // 全員が depot と同じ場所にいる (総距離 0。焼きなましの温度が 0 になる)
        Reply same = post("{\"coords\":[[5,5],[5,5],[5,5],[5,5]],\"demands\":[0,2,2,2],\"capacity\":4" + all + "}");
        assertEquals(200, same.status(), same.text());
        for (JsonNode r : same.json().get("results")) {
            assertEquals(0, r.get("cost").longValue());
            assertTrue(r.get("feasible").booleanValue());
        }
    }

    // ---------------------------------------------------------------- 断る

    static Stream<Arguments> rejected() {
        String ok = "\"coords\":[[0,0],[3,4],[6,8]],\"demands\":[0,1,2],\"capacity\":5";
        StringBuilder many = new StringBuilder("{\"coords\":[[0,0]");
        StringBuilder manyDemands = new StringBuilder("\"demands\":[0");
        for (int i = 0; i < Limits.MAX_CUSTOMERS + 1; i++) {
            many.append(",[1,1]");
            manyDemands.append(",1");
        }
        many.append("],").append(manyDemands).append("],\"capacity\":5}");
        return Stream.of(
                Arguments.of("{}", "coords が無い"),
                Arguments.of("{\"coords\":[[0,0],[3,4]],\"capacity\":5}", "demands が無い"),
                Arguments.of("{\"coords\":[[0,0],[3,4]],\"demands\":[0,1]}", "capacity が無い"),
                Arguments.of("{\"coords\":[[0,0],[3,4]],\"demands\":[0],\"capacity\":5}", "長さが違う"),
                Arguments.of("{\"coords\":[[0,0]],\"demands\":[0],\"capacity\":5}", "顧客が 1 人もいない"),
                Arguments.of(many.toString(), "顧客は 200 人まで: 201 人"),
                Arguments.of("{\"coords\":[[0,0],[3,4]],\"demands\":[0,1],\"capacity\":0}", "capacity は 1 以上"),
                Arguments.of("{\"coords\":[[0,0],[3,4,5]],\"demands\":[0,1],\"capacity\":5}", "coords[1]"),
                Arguments.of("{\"coords\":[[0,0],[1e9,4]],\"demands\":[0,1],\"capacity\":5}", "coords[1]"),
                Arguments.of("{\"coords\":[[0,0],null],\"demands\":[0,1],\"capacity\":5}", "coords[1]"),
                Arguments.of("{\"coords\":[[0,0],[3,4]],\"demands\":[0,null],\"capacity\":5}", "demands[1]"),
                Arguments.of("{\"coords\":[[0,0],[3,4]],\"demands\":[0,-1],\"capacity\":5}", "demands[1] が負"),
                Arguments.of("{\"coords\":[[0,0],[3,4]],\"demands\":[2,1],\"capacity\":5}", "demands[0]"),
                Arguments.of("{\"coords\":[[0,0],[3,4],[6,8]],\"demands\":[0,1,6],\"capacity\":5}",
                        "demands[2] が capacity を超えている"),
                Arguments.of("{" + ok + ",\"solvers\":[]}", "solvers が空"),
                Arguments.of("{" + ok + ",\"solvers\":[\"bnb\"]}", "知らないソルバ: bnb"),
                Arguments.of("{" + ok + ",\"solvers\":[\"nn\",\"nn\"]}", "同じ名前が 2 回"),
                Arguments.of("{" + ok + ",\"time_limit_sec\":0}", "time_limit_sec"),
                Arguments.of("{" + ok + ",\"time_limit_sec\":5.1}", "time_limit_sec"),
                // ここから下は JSON を読む段階で落ちる (application.properties の厳格な設定)
                Arguments.of("{" + ok + ",\"extra\":1}", "extra"),
                Arguments.of("{\"coords\":[[0,0],[3,4]],\"demands\":[0,1],\"capacity\":3.7}", "JSON を読めない"),
                Arguments.of("{\"coords\":[[0,0],[3,4]],\"demands\":[0,1],\"capacity\":\"5\"}", "JSON を読めない"),
                Arguments.of("{\"coords\":[[0,0],[3,4]],\"demands\":[0,1.5],\"capacity\":5}", "JSON を読めない"),
                Arguments.of("{\"coords\":[[0,0],[3,4]],\"demands\":[0,1],\"capacity\":99999999999}", "JSON を読めない"),
                Arguments.of("{\"coords\":", "JSON を読めない"),
                Arguments.of("", "JSON を読めない"));
    }

    @ParameterizedTest
    @MethodSource("rejected")
    void badRequestsAreRejectedNamingTheField(String body, String expectedInError) throws Exception {
        Reply res = post(body);
        assertEquals(400, res.status(), res.text());
        String error = res.json().get("error").stringValue();
        assertTrue(error.contains(expectedInError), "error: " + error);
    }

    @Test
    void oversizedBodyIsRejectedBeforeItIsRead() throws Exception {
        // 中身は正しい JSON でも、大きさだけで断る (空白で水増しする)
        String padded = Problem.random(5, 4).json("") + " ".repeat((int) BodySizeFilter.MAX_BYTES);
        Reply res = post(padded);
        assertEquals(413, res.status(), res.text());
        assertTrue(res.json().get("error").stringValue().contains("本文が大きすぎる"));
    }

    @Test
    void refusesInsteadOfQueueingWhenTooManyAreSolving() throws Exception {
        String body = Problem.random(10, 5).json(",\"solvers\":[\"nn\"]");
        service.gate().acquire(Limits.MAX_CONCURRENT);   // 解いている最中のリクエストで埋まっている状態を作る
        try {
            Reply busy = post(body);
            assertEquals(503, busy.status(), busy.text());
            assertTrue(busy.json().get("error").stringValue().contains("混んでいます"));
            // 検査で落ちるリクエストは、混んでいても 400 (門を使わない)
            assertEquals(400, post("{}").status());
        } finally {
            service.gate().release(Limits.MAX_CONCURRENT);
        }
        assertEquals(200, post(body).status());
        assertEquals(Limits.MAX_CONCURRENT, service.gate().availablePermits(), "解き終えたら門を返す");
    }

    @Test
    void screenIsServedAtTheRootAndAsksOnlyForSolversTheApiHas() throws Exception {
        Reply page = get("/");
        assertEquals(200, page.status());
        assertTrue(page.contentType().startsWith("text/html"), page.contentType());
        assertTrue(page.text().contains("<title>vrp-solver デモ</title>"));
        // 画面は API を相対パスで呼ぶ (置き場所が変わっても動くように)
        assertTrue(page.text().contains("fetch('api/solve'") && page.text().contains("fetch('api/limits')"));
        // 画面が頼むソルバの名前は JavaScript に書いてある。API が知らない名前だと、解くたびに 400 になる
        var m = java.util.regex.Pattern.compile("solver: '([^']+)'").matcher(page.text());
        List<String> asked = new ArrayList<>();
        while (m.find()) {
            asked.add(m.group(1));
        }
        assertEquals(List.of("nn", "nn+vnd", "nn+alns"), asked);
        assertTrue(Limits.SOLVERS.containsAll(asked));
    }

    @Test
    void limitsAreServedForTheScreen() throws Exception {
        Reply res = get("/api/limits");
        assertEquals(200, res.status(), res.text());
        JsonNode body = res.json();
        assertEquals(Limits.MAX_CUSTOMERS, body.get("max_customers").intValue());
        assertEquals(Limits.MAX_TIME_LIMIT_SEC, body.get("max_time_limit_sec").doubleValue());
        assertEquals(4, body.get("solvers").size());
        assertEquals(3, body.get("default_solvers").size());
    }
}
