"""
作図のテスト。

画像そのものは比較しない。フォントや matplotlib のバージョンで容易に変わるので、
スナップショット比較はフレークの温床になる。ここで縛るのは「落ちずに描ける」と
「描かれた要素の数が解と対応している」の2つ。見た目の良し悪しは目で確かめるもの。
"""

from __future__ import annotations

import pytest

matplotlib = pytest.importorskip("matplotlib")
matplotlib.use("Agg")   # 画面のない環境で描くため。pyplot を読み込む前に呼ぶ

import matplotlib.pyplot as plt  # noqa: E402

from vrp import viz  # noqa: E402
from vrp.instances import TOY5, TOY8, random_instance  # noqa: E402
from vrp.benchmark import BenchRow  # noqa: E402
from vrp.result import Improvement, SolveResult  # noqa: E402
from vrp.solvers import SOLVERS, solve_nearest_neighbor, solve_nn_2opt  # noqa: E402

INSTANCES = [TOY5, TOY8, random_instance(50, seed=1), random_instance(50, seed=1, layout="clustered")]
IDS = [i.name for i in INSTANCES]


@pytest.fixture(autouse=True)
def close_figures():
    """作った Figure を必ず閉じる。閉じないと大量に開いて matplotlib が警告を出す。"""
    yield
    plt.close("all")


@pytest.mark.parametrize("inst", INSTANCES, ids=IDS)
def test_plot_solution_draws_one_line_per_route(inst):
    sol = solve_nn_2opt(inst).solution
    ax = viz.plot_solution(inst, sol)
    assert len(ax.get_lines()) == len(sol)


@pytest.mark.parametrize("inst", INSTANCES, ids=IDS)
def test_each_route_line_starts_and_ends_at_the_depot(inst):
    """depot との往復が線に含まれていること。抜けるとルートが途中で切れて見える。"""
    sol = solve_nn_2opt(inst).solution
    ax = viz.plot_solution(inst, sol)
    for line, route in zip(ax.get_lines(), sol):
        xs, ys = line.get_data()
        assert (xs[0], ys[0]) == (xs[-1], ys[-1]) == inst.coords[0]
        assert len(xs) == len(route) + 2


def test_plot_result_puts_the_cost_in_the_title():
    res = solve_nearest_neighbor(TOY8)
    ax = viz.plot_result(TOY8, res)
    assert str(res.cost) in ax.get_title()
    assert "実行不可能" not in ax.get_title()


def test_infeasible_result_is_marked_in_the_title():
    res = SolveResult.build(TOY5, "dummy", [[1, 2], [3], [4, 5]], elapsed_sec=0.0)
    assert not res.feasible
    assert "実行不可能" in viz.plot_result(TOY5, res).get_title()


def test_convergence_draws_one_series_per_result_even_without_history():
    """
    履歴を持たないソルバ (最近傍法) も点1つで描かれること。
    抜けると「比較図に出てこないソルバがある」ことになって紛らわしい。
    """
    results = [solve_nearest_neighbor(TOY8), solve_nn_2opt(TOY8)]
    assert not results[0].history and len(results[1].history) == 2
    ax = viz.plot_convergence(results)
    lines = ax.get_lines()
    assert [line.get_label() for line in lines] == ["nn", "nn+2opt"]
    assert len(lines[0].get_xdata()) == 1
    assert list(lines[1].get_ydata()) == [318, 303]


def test_plot_comparison_has_one_panel_per_solver_plus_the_convergence_panel():
    results = [spec.run(TOY8) for spec in SOLVERS.values()]
    fig = viz.plot_comparison(TOY8, results)
    visible = [ax for ax in fig.axes if ax.axison]
    assert len(visible) == len(results) + 1


def test_plot_comparison_survives_a_single_result():
    fig = viz.plot_comparison(TOY5, [solve_nearest_neighbor(TOY5)])
    assert len([ax for ax in fig.axes if ax.axison]) == 2


def test_plot_comparison_rejects_no_results():
    with pytest.raises(ValueError):
        viz.plot_comparison(TOY5, [])


def test_save_creates_the_parent_directory_and_closes_the_figure(tmp_path):
    fig = viz.plot_comparison(TOY5, [solve_nearest_neighbor(TOY5)])
    path = viz.save(fig, tmp_path / "a" / "b.png")
    assert path.read_bytes()[:8] == b"\x89PNG\r\n\x1a\n"
    assert not plt.fignum_exists(fig.number)


@pytest.mark.parametrize("k", [3, 10, 15, 20, 40])
def test_route_colors_never_repeat(k):
    """tab10/tab20 の色数を超えても、全てのルートが別の色になること。"""
    colors = viz._colors(k)
    assert len(colors) == k
    assert len({tuple(c) for c in colors}) == k


# ---------------------------------------------------------------- ベンチマークの収束 (#29)


def _res(solver: str, cost: int, elapsed: float, history: list[tuple[float, int, int]]) -> SolveResult:
    return SolveResult(instance="x", solver=solver, solution=[], cost=cost, feasible=True, elapsed_sec=elapsed,
                       history=[Improvement(t, c, i) for t, c, i in history])


def _rows() -> list[BenchRow]:
    def row(name: str, n: int) -> BenchRow:
        return BenchRow(name, n, 1000, [
            _res("nn", 1300, 0.001, []),
            _res("nn+alns-s0", 1040, 1.0, [(0.0, 1300, 0), (0.01, 1100, 0), (0.5, 1040, 200)]),
            _res("nn+alns-s1", 1050, 1.2, [(0.0, 1300, 0), (0.3, 1050, 90)]),
        ])
    return [row("C", 300), row("A", 100), row("B", 200), row("D", 200)]


@pytest.mark.parametrize("name, base", [
    ("nn+alns-s3", "nn+alns"), ("nn+alns-uniform-vnd-s12", "nn+alns-uniform-vnd"), ("nn", "nn"),
    ("nn+alns-s01", "nn+alns-s01"), ("nn+alns-t10", "nn+alns-t10"), ("nn+alns-t10-s0", "nn+alns-t10"),
])
def test_seed_base_strips_only_the_seed_suffix_xbench_adds(name, base):
    assert viz.seed_base(name) == base


def test_default_instances_are_the_smallest_median_and_largest():
    rows = _rows()
    assert viz.default_instances(rows) == ["A", "D", "C"]   # 顧客数順 A, B, D, C (同数は名前順) の 0, 2, 3 番目
    assert viz.default_instances(rows[:1]) == ["C"]
    with pytest.raises(ValueError):
        viz.default_instances([])


def test_bench_convergence_draws_every_seed_in_one_color_with_one_legend_entry():
    fig = viz.plot_bench_convergence(_rows(), ["A", "C"])
    panels = [ax for ax in fig.axes if ax.axison]
    assert [ax.get_title() for ax in panels] == ["A (顧客 100 件)", "C (顧客 300 件)"]
    ax = panels[0]
    nn, s0, s1 = ax.get_lines()
    assert len(nn.get_xdata()) == 1 and list(nn.get_ydata()) == [30.0]
    # 階段は終了時刻まで伸ばす。縦軸は BKS との gap
    assert list(s0.get_xdata()) == [1e-4, 0.01, 0.5, 1.0]
    assert list(s0.get_ydata()) == pytest.approx([30.0, 10.0, 4.0, 4.0])
    assert s0.get_color() == s1.get_color() != nn.get_color()
    assert [t.get_text() for t in ax.get_legend().get_texts()] == ["nn", "nn+alns"]
    assert ax.get_xscale() == "log"
    assert ax.get_ylim() == pytest.approx((0, 45.0))   # 最終的な gap の最大 (nn の 30%) の 1.5 倍


def test_bench_convergence_rejects_unknown_instances():
    with pytest.raises(ValueError, match="Z"):
        viz.plot_bench_convergence(_rows(), ["A", "Z"])
