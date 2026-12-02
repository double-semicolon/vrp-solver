package io.github.doublesemicolon.vrp.alns;

import java.util.Random;

/**
 * 焼きなましの受理基準。今の解より悪い候補も、確率 exp(-(候補 - 今) / T) で受け入れる。
 *
 * <p>温度 T は探索の進み具合 p (0 = 始め、1 = 終わり) で決め、T = T0 × {@link #END_RATIO}^p とする。
 * 初期温度 T0 は「初期解より startWorse (既定 {@link #START_WORSE} = 0.2%) 悪い候補を確率 0.5 で受け入れる」
 * 温度で、終わりにはその 0.2% まで下がる (Ropke &amp; Pisinger の 25000 反復・冷却率 0.99975 で下がる割合とほぼ同じ)。
 *
 * <p>R&amp;P の初期温度は 5% だが、ここでは 0.2% にした。R&amp;P は 25000 反復回すのに対し、時間制限
 * (顧客 1 人 10 ms) の下では顧客 500 人以上で 1000 反復も回らない。5% だと序盤に今の解が最良解から
 * 大きく離れ、温度が下がりきる終盤まで戻ってこないので、最良解をほとんど更新できなかった
 * (X set の 10 件・3 シードで 5% +3.65%、1% +3.56%、0.2% +2.68%、0.05% +3.14%)。
 * 反復の回数で止めるなら p は「済んだ反復 / 全反復」、時間で止めるなら「経過時間 / 時間制限」。
 * 前者は毎反復一定の比で下げるのと同じで、どちらでも始めと終わりの温度は変わらない。
 */
final class Annealing {
    static final double START_WORSE = 0.002;
    static final double START_PROBABILITY = 0.5;
    static final double END_RATIO = 0.002;

    private final double start;
    private double temperature;

    Annealing(double start) {
        this.start = start;
        this.temperature = start;
    }

    /** 初期解より startWorse (割合) 悪い候補を確率 0.5 で受け入れる温度から始める。 */
    static Annealing of(long initialCost, double startWorse) {
        return new Annealing(-startWorse * initialCost / Math.log(START_PROBABILITY));
    }

    double temperature() {
        return temperature;
    }

    /** 進み具合 p に合わせて温度を決める。p は [0, 1] に丸める (時間で止めるときは 1 を少し超えうる)。 */
    void progress(double p) {
        temperature = start * Math.pow(END_RATIO, Math.min(1, Math.max(0, p)));
    }

    /** 悪くならない候補は必ず受け入れる (乱数は使わない)。悪い候補のときだけ乱数を 1 つ使う。 */
    boolean accept(long candidate, long current, Random rnd) {
        if (candidate <= current) {
            return true;
        }
        return temperature > 0 && rnd.nextDouble() < Math.exp(-(candidate - current) / temperature);
    }
}
