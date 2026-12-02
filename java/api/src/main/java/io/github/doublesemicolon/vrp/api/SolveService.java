package io.github.doublesemicolon.vrp.api;

import io.github.doublesemicolon.vrp.Instance;
import io.github.doublesemicolon.vrp.SolveResult;
import io.github.doublesemicolon.vrp.alns.Alns;
import io.github.doublesemicolon.vrp.search.Vnd;
import io.github.doublesemicolon.vrp.solvers.NearestNeighbor;
import io.github.doublesemicolon.vrp.solvers.TwoOpt;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.OptionalInt;
import java.util.Set;
import java.util.concurrent.Semaphore;
import org.springframework.stereotype.Service;

/**
 * リクエストを検査して core のソルバに渡し、結果を返す形に直す。探索そのものはここには無い。
 *
 * <p>検査は core に渡す前に済ませる。{@link Instance} も入力を検査するが、あちらは「正しい使い方を
 * している呼び出し側」が相手で、顧客数の上限のような API の都合は知らない。どの欄が悪いかを
 * 名指しして返すのも、ここの役目。
 */
@Service
public class SolveService {
    private final Semaphore gate;

    public SolveService() {
        this(Limits.MAX_CONCURRENT);
    }

    SolveService(int concurrent) {
        this.gate = new Semaphore(concurrent);
    }

    /** 同時に解く数を数える門 (テストが塞いで確かめる)。 */
    Semaphore gate() {
        return gate;
    }

    /**
     * @throws InvalidRequestException 入力が受け付けられない (400 にする)
     * @throws BusyException           同時に解ける数を超えている (503 にする)
     */
    public SolveResponse solve(SolveRequest req) {
        Instance inst = toInstance(req);
        List<String> solvers = solvers(req);
        double timeLimitSec = timeLimit(req);
        long seed = req.seed() == null ? 0 : req.seed();

        // 検査で落ちるリクエストには門を使わせない。空きが無ければ待たずに断る
        if (!gate.tryAcquire()) {
            throw new BusyException();
        }
        try {
            List<SolveResponse.Result> results = new ArrayList<>();
            for (String name : solvers) {
                results.add(toResult(run(name, inst, timeLimitSec, seed)));
            }
            return new SolveResponse(inst.n(), results);
        } finally {
            gate.release();
        }
    }

    private static SolveResult run(String solver, Instance inst, double timeLimitSec, long seed) {
        return switch (solver) {
            case "nn" -> NearestNeighbor.solve(inst);
            case "nn+2opt" -> TwoOpt.solve(inst);
            case "nn+vnd" -> Vnd.solve(inst, Vnd.Config.DEFAULT, solver);
            case "nn+alns" -> Alns.solve(inst, Alns.Config.timed(inst, seed, timeLimitSec));
            default -> throw new IllegalStateException("検査を通った名前のはず: " + solver);
        };
    }

    private static SolveResponse.Result toResult(SolveResult r) {
        // ALNS だけが反復の回数を持つ。stats の整数は Long に揃えてある (SolveResult)
        Long iterations = r.stats().get("iterations") instanceof Long n ? n : null;
        return new SolveResponse.Result(r.solver(), r.cost(), r.feasible(), r.elapsedSec(), r.solution().routes(),
                iterations);
    }

    // ---------------------------------------------------------------- 検査

    static Instance toInstance(SolveRequest req) {
        if (req.coords() == null) {
            throw new InvalidRequestException("coords が無い");
        }
        if (req.demands() == null) {
            throw new InvalidRequestException("demands が無い");
        }
        if (req.capacity() == null) {
            throw new InvalidRequestException("capacity が無い");
        }
        int m = req.coords().size();
        if (req.demands().size() != m) {
            throw new InvalidRequestException("coords と demands の長さが違う: " + m + " と " + req.demands().size());
        }
        if (m < 2) {
            throw new InvalidRequestException("顧客が 1 人もいない (coords の 0 番は depot)");
        }
        if (m - 1 > Limits.MAX_CUSTOMERS) {
            throw new InvalidRequestException("顧客は " + Limits.MAX_CUSTOMERS + " 人まで: " + (m - 1) + " 人");
        }
        int capacity = req.capacity();
        if (capacity < 1 || capacity > Limits.MAX_CAPACITY) {
            throw new InvalidRequestException("capacity は 1 以上 " + Limits.MAX_CAPACITY + " 以下: " + capacity);
        }

        double[][] coords = new double[m][];
        int[] demands = new int[m];
        for (int i = 0; i < m; i++) {
            List<Double> c = req.coords().get(i);
            if (c == null || c.size() != 2 || c.get(0) == null || c.get(1) == null) {
                throw new InvalidRequestException("coords[" + i + "] が [x, y] の形でない");
            }
            double x = c.get(0);
            double y = c.get(1);
            // NaN と無限大も、この比較で落ちる
            if (!(Math.abs(x) <= Limits.MAX_COORD) || !(Math.abs(y) <= Limits.MAX_COORD)) {
                throw new InvalidRequestException("coords[" + i + "] は絶対値が " + (long) Limits.MAX_COORD + " 以下の数");
            }
            coords[i] = new double[] {x, y};

            Integer d = req.demands().get(i);
            if (d == null) {
                throw new InvalidRequestException("demands[" + i + "] が整数でない");
            }
            if (d < 0) {
                throw new InvalidRequestException("demands[" + i + "] が負: " + d);
            }
            if (i == 0 && d != 0) {
                throw new InvalidRequestException("demands[0] (depot の需要) は 0: " + d);
            }
            if (d > capacity) {
                throw new InvalidRequestException("demands[" + i + "] が capacity を超えている: " + d + " > " + capacity);
            }
            demands[i] = d;
        }
        try {
            // 車両数は上限なし (X set と同じ規約)。1 人ずつ別の車に乗せれば必ず解があるので、解けない入力は無い
            return new Instance("api", coords, demands, capacity, OptionalInt.empty());
        } catch (IllegalArgumentException e) {
            throw new InvalidRequestException(e.getMessage());
        }
    }

    static List<String> solvers(SolveRequest req) {
        if (req.solvers() == null) {
            return Limits.DEFAULT_SOLVERS;
        }
        if (req.solvers().isEmpty()) {
            throw new InvalidRequestException("solvers が空");
        }
        Set<String> seen = new HashSet<>();
        for (String name : req.solvers()) {
            if (name == null || !Limits.SOLVERS.contains(name)) {
                throw new InvalidRequestException("知らないソルバ: " + name + " (使えるのは " + String.join(", ", Limits.SOLVERS) + ")");
            }
            if (!seen.add(name)) {
                throw new InvalidRequestException("solvers に同じ名前が 2 回ある: " + name);
            }
        }
        return List.copyOf(req.solvers());
    }

    static double timeLimit(SolveRequest req) {
        if (req.timeLimitSec() == null) {
            return Limits.DEFAULT_TIME_LIMIT_SEC;
        }
        double t = req.timeLimitSec();
        if (!(t > 0) || t > Limits.MAX_TIME_LIMIT_SEC) {
            throw new InvalidRequestException("time_limit_sec は 0 より大きく " + Limits.MAX_TIME_LIMIT_SEC + " 以下: " + t);
        }
        return t;
    }

    /** 入力が受け付けられない。メッセージはそのまま利用者に返すので、どの欄が悪いかを書く。 */
    public static final class InvalidRequestException extends RuntimeException {
        private static final long serialVersionUID = 1L;

        public InvalidRequestException(String message) {
            super(message);
        }
    }

    /** 同時に解ける数を超えている。 */
    public static final class BusyException extends RuntimeException {
        private static final long serialVersionUID = 1L;

        public BusyException() {
            super("混んでいます。少し待ってからもう一度送ってください");
        }
    }
}
