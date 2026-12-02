# vrp-solver

[![CI](https://github.com/double-semicolon/vrp-solver/actions/workflows/ci.yml/badge.svg)](https://github.com/double-semicolon/vrp-solver/actions/workflows/ci.yml)

倉庫から何台かの車を出して、すべての顧客に荷物を届ける。車に積める量には上限がある。
このとき、どの車がどの顧客をどの順に回れば、走る距離の合計がいちばん短くなるかを求めるプログラム。

この問題は容量制約付き配送計画問題 (CVRP) と呼ばれる。顧客が 10 人ほどを超えると、すべての回り方を
試すことはできなくなる。そこで、全部を試す方法から始めて、短い時間で良い答えを出す方法へ、
段階を踏んで作り進めた。

![ブラウザの画面を操作している様子。「解く」を押すと、同じ問題を最近傍法・VND・ALNS で解いたルートが並ぶ](docs/images/web-demo.gif)

顧客 40 人の問題を 3 つの方法で解き、図をクリックして顧客を 3 人足してから解き直している。
右の方法ほど後の段階で作ったもので、走る距離の合計が短い (最初の問題では 10,501 → 8,944 → 8,538)。
この画面は[手元で動かせる](#動かし方)。

## 結果

研究で広く使われている問題集 (CVRPLib の X set。顧客 100〜1000 人の問題が 100 件) で、
これまでに知られている最良の解 (BKS) より何 % 長いかを測った。0% に近いほど良い。

| 方法 | BKS との差 | 1 件あたりの平均時間 |
|---|---|---|
| 最近傍法 (今いる場所から一番近い顧客へ進む) | +25.48% | 0.002 秒 |
| + 2-opt (1 台のルートの中で、回る順を直す) | +22.15% | 0.002 秒 |
| + VND (車の間で顧客を移す・入れ替えるなど 5 種類の手直しを、改善できなくなるまで繰り返す) | +7.24% | 0.09 秒 |
| + ALNS (解の一部を壊して入れ直すことを、制限時間まで繰り返す) | **+3.37%** | 4.13 秒 |

ALNS は顧客 1 人あたり 10 ms の時間制限で、乱数の種を変えた 5 回の平均。

1 台のルートの中の順を直すだけでは 3 ポイントしか縮まず、車の間で顧客を動かして初めて大きく縮む。
測り方、内訳、そこから読み取ったことは [docs/results.md](docs/results.md) に残している。

## 作者が書いた部分と、AI に任せた部分

| Step | 方針 (何を作るか、どの案を採るか) | 本体のコード |
|---|---|---|
| 0〜1 (Python の探索) | 作者 | 作者 |
| 2〜4 (評価の仕組み、Java 版) | 作者 | AI (Claude Code) |
| 5 (API と画面) | AI | AI |

どの Step でも、テスト、設定、入出力や作図などの足回り、CI、git の操作は AI に任せている。
Step 0〜1 のコードも、AI に添削と整形をしてもらった。多くはこのリポジトリに作り直す前の版で書いたもので、
ここに入れるときに AI と見直している。コミットの履歴には、AI を共著者として残している。

Step 2〜4 で、作者がしているのは次のこと。

- 題材と、段階の計画 (下の「段階」の表) を決める
- 作業は issue に分けて 1 つずつ進める。issue ごとに、何をどう変えるか・なぜそうするかを AI と確かめ、
  内容に納得してからコミットする
- 案が分かれるところを選ぶ

## 正しさの確かめ方

AI を使って書いたコードは、読んで正しそうに見えるだけでは信用できない。このリポジトリでは、正しさを
次の仕組みで確かめている。見てほしいのはここ。

- **全部を試した答えを正解にする。** 小さい問題は全探索で最適解を出し、その値をテストに固定する。
  後から足した枝刈り (branch and bound) は、同じ答えになることで確かめる
- **2 つの言語で書いて突き合わせる。** 最近傍法と 2-opt は Python 版と Java 版があり、X set の 100 件で、
  解・コスト・改善の履歴まで一致する ([Step 3](docs/results.md#step-3-java-版と-python-版の突き合わせ))
- **速い版を、遅いが単純な版と突き合わせる。** Java だけで書いた部分 (Step 4) は、定義どおりに書いた
  単純な版をテストの中に持ち、速い版と、出す手の集合・コストの差を比べる
- **コストは言い値を信用しない。** ソルバが計算の途中で積み上げたコストは使わず、できあがった解を
  採点し直す。API のテストも、サーバを実際に起動して、返ってきた解を採点し直す
- **テストが効くことを確かめる。** テストを足したら、実装を手でわざと壊して、そのテストが落ちることを確かめる

テストは Python と Java を合わせて 1,200 件以上あり、push のたびに CI で走る。

既定値は測ってから決めた。近くの何人までを調べるか、焼きなましの初期温度をいくつにするかなどは、
X set での比較で選び、比べた表と再現するコマンドを [docs/results.md](docs/results.md) に残している。
設計で守っている線引き (探索の本体は外部のライブラリに依存しない、JSON は厳格に読む、など) は
[docs/design.md](docs/design.md) にある。

## 段階

| | 作ったもの | 言語 | 状態 |
|---|---|---|---|
| Step 0 | 全探索 (顧客 5〜8 人で最適解を出す) と枝刈り | Python | 完了 |
| Step 1 | 最近傍法と 2-opt | Python | 完了 |
| Step 2 | 問題集 CVRPLib X set を読み込み、BKS との差で評価する仕組み | Python | 完了 |
| Step 3 | Java への移植。同じ入力に対する出力が Python 版と一致することを確認 | Java | 完了 |
| Step 4 | 車の間で顧客を動かす手直し 4 種類、VND、調べる範囲の絞り込み、ALNS | Java | 完了 |
| Step 5 | API とブラウザの画面。AWS への公開 | Java | API と画面は完了 (手元で動く)。AWS への公開は未着手 |

Python で小さく正しさを確かめ、速さが要る探索と API は Java で書く
(理由は [docs/design.md](docs/design.md))。進捗は GitHub Project で管理し、Step ごとにマイルストーンを置いている。

## API と画面

探索の本体 (`java/core`) を、HTTP の API (Spring Boot) とブラウザの画面から使えるようにした。

- `POST /api/solve`: 顧客の位置・荷物の量・車の容量を JSON で送ると、選んだ方法ごとにルートとコストが返る
- 画面 (`/`): 顧客をクリックで置くか、ランダムに置いて「解く」を押すと、3 つの方法のルートが並んで描かれる。
  ライブラリを使わない 1 枚の HTML で、上の API を呼ぶだけ

API は誰が何を送ってくるか分からないので、計算の重さを入力で決めさせない。

| 上限 | 値 | 超えたとき |
|---|---|---|
| 顧客数 | 200 人 | 400 |
| ALNS の時間 | 5 秒 | 400 |
| 本文の大きさ | 64 KB | 413 (中を読む前に断る) |
| 同時に解く数 | 2 件 | 503 (待たせずに断る) |

JSON の読み方、エラーの形、テストの方法は [docs/api.md](docs/api.md)。

## 動かし方

画面と API は JDK 21 があれば動く (Gradle は wrapper が取得するので入れなくてよい)。

```
cd java
./gradlew :api:bootRun
```

`Started ApiApplication` と出たら、ブラウザで http://localhost:8080 を開く。端末は `EXECUTING` と
表示したまま止まって見えるが、それがサーバの動いている状態。止めるときは Ctrl+C。
Windows のコマンドプロンプトでは `./gradlew` を `gradlew.bat` に読み替える (PowerShell はそのままでよい)。

テスト (Python 側は [uv](https://docs.astral.sh/uv/) が要る):

```
cd python && uv run pytest
cd java && ./gradlew test
```

### コマンドの一覧

測定や作図をやり直すためのコマンド。`python/` で実行する。作図には matplotlib が要る (`uv sync --extra viz`。開発用の環境には入っている)。

```
uv run vrp demo                                      toy5/toy8 で全探索・枝刈り・構築法・2-opt を並べる
uv run vrp compare --instance random -n 50 --plot    複数ソルバを比べ、ルート図と収束図を出す
uv run vrp compare --instance toy8 --save            結果を results/ に JSON で保存する
uv run vrp plot results/xxx.json                     保存した結果から作図し直す
uv run vrp bench -n 50 --seeds 20 --solvers nn nn+2opt   シード 20 個のランダムインスタンスで平均を取る
uv run vrp fetch-x                                   CVRPLib の X set を取得する
uv run vrp bench-x --max-n 300                       X set (顧客 300 件以下) で BKS との gap を測る
uv run vrp check-bench a.json b.json                 2 つのベンチマーク結果の解が一致するか確かめる
uv run vrp plot-bench a.json                         ベンチマーク結果 (Java 版も) から収束図を描く
```

Java 版は `java/` で実行する。

```
./gradlew :bench:run --args="--max-n 300"            X set (顧客 300 件以下) で BKS との gap を測る (Python 版の bench-x)
./gradlew :bench:run --args="--solvers nn+alns --seeds 5"   ALNS をシード 5 つで走らせる
```

## 構成

```
python/    Python 実装 (Step 0〜2)
java/      Java 実装 (Step 3〜5)。core (探索)・json (結果ファイル)・bench (ベンチマーク)・api (API と画面)
testdata/  両方の実装が使うテストデータ (インスタンスと期待値)
docs/      測定結果と考察 (results.md)・設計上の約束 (design.md)・API の詳細 (api.md)・図
           (冒頭の GIF は make_web_demo_gif.py で撮り直せる)
```
