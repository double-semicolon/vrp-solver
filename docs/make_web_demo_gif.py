"""README の冒頭の GIF (docs/images/web-demo.gif) を、画面を実際に操作して撮り直す。

使い方 (リポジトリの一番上で):

    cd java && ./gradlew :api:bootRun        サーバを起動しておく (別の端末で)
    uv run --no-project --with playwright --with pillow python docs/make_web_demo_gif.py

出力先を変えるときは、最後にファイル名を足す。ブラウザは Windows に入っている Edge を使う。

操作の流れ: 顧客 40 人の最初の画面 → 「解く」 → 図をクリックして顧客を 3 人足す → 「解く」。
カーソルとクリックの印は画面に出ないので、このスクリプトが重ねて描いている。
ALNS は時間で止めるので、撮り直すとコストが変わることがある。README の説明文の数字
(最初の問題のコスト) は、撮り直したら端末に出る「1 回目」の行と合わせ直す。
"""
import io
import sys
from pathlib import Path

from PIL import Image
from playwright.sync_api import sync_playwright

URL = "http://localhost:8080/"
DEFAULT_OUT = Path(__file__).parent / "images" / "web-demo.gif"
W, H = 1250, 850      # ブラウザの表示領域 (CSS ピクセル)。0.8 倍で描かせるので、画像は 1000 x 680
SCALE = 0.8
STEP_MS = 50          # カーソルが動いている間の 1 コマの表示時間
ADD_AT = [(0.44, 0.10), (0.84, 0.30), (0.42, 0.91)]   # 顧客を足す場所 (左の図の中での割合)

# カーソルと、クリックの印 (青い輪) を画面に重ねる
OVERLAY_JS = """
(() => {
  const c = document.createElement('div');
  c.style.cssText = 'position:fixed;left:0;top:0;width:28px;height:28px;z-index:99999;pointer-events:none;';
  c.innerHTML = '<svg width="28" height="28" viewBox="0 0 22 22"><path d="M3 2 L3 17 L7.2 13.4 L10 19.6 L12.6 18.4 L9.8 12.4 L15.4 12.2 Z" fill="#111" stroke="#fff" stroke-width="1.4" stroke-linejoin="round"/></svg>';
  document.body.appendChild(c);
  const ring = document.createElement('div');
  ring.style.cssText = 'position:fixed;width:38px;height:38px;margin:-19px 0 0 -19px;border-radius:50%;' +
    'border:3px solid rgba(31,111,235,.75);background:rgba(31,111,235,.15);z-index:99998;pointer-events:none;display:none;';
  document.body.appendChild(ring);
  window.__cursor = (x, y) => { c.style.transform = 'translate(' + (x - 4) + 'px,' + (y - 3) + 'px)'; };
  window.__ring = (x, y, on) => { ring.style.left = x + 'px'; ring.style.top = y + 'px'; ring.style.display = on ? 'block' : 'none'; };
})();
"""


class Recorder:
    """画面を操作しながら、(画像, 表示時間) のコマを貯める。"""

    def __init__(self, page):
        self.page = page
        self.frames = []      # (PNG のバイト列, 表示時間 ms)
        self.pos = (W * 0.62, H * 0.50)
        page.evaluate("([x, y]) => window.__cursor(x, y)", list(self.pos))

    def shot(self, ms):
        self.frames.append((self.page.screenshot(), ms))

    def move(self, x, y, steps=9):
        x0, y0 = self.pos
        for i in range(1, steps + 1):
            t = i / steps
            t = t * t * (3 - 2 * t)                       # ゆっくり始めてゆっくり止まる
            cx, cy = x0 + (x - x0) * t, y0 + (y - y0) * t
            self.page.mouse.move(cx, cy)
            self.page.evaluate("([x, y]) => window.__cursor(x, y)", [cx, cy])
            self.shot(STEP_MS)
        self.pos = (x, y)

    def press(self):
        """今の位置で押す。押す直前に、印を 1 コマ見せる。"""
        x, y = self.pos
        self.page.evaluate("([x, y]) => window.__ring(x, y, true)", [x, y])
        self.shot(120)
        self.page.mouse.click(x, y)
        self.page.evaluate("([x, y]) => window.__ring(x, y, false)", [x, y])

    def add_customer(self, x, y):
        self.move(x, y, steps=8)
        self.press()
        self.shot(450)

    def solve(self, hold_ms):
        """「解く」を押し、結果が出た画面を hold_ms だけ見せる。画面の 1 行の要約を返す。"""
        b = self.page.locator("#solve").bounding_box()
        # ボタンの文字にカーソルが被らないよう、中心より右下を押す
        self.move(b["x"] + b["width"] * 0.80, b["y"] + b["height"] * 0.74)
        self.press()
        self.page.wait_for_function("document.getElementById('solve').disabled")
        self.shot(1000)       # 「解いています…」。ALNS の時間 (1 秒) と同じだけ見せる
        self.page.wait_for_function("!document.getElementById('solve').disabled", timeout=20000)
        self.page.wait_for_timeout(100)
        self.shot(hold_ms)
        return self.page.locator("#status").inner_text()


def record():
    with sync_playwright() as p:
        browser = p.chromium.launch(channel="msedge", headless=True)
        page = browser.new_page(viewport={"width": W, "height": H}, color_scheme="light",
                                locale="ja-JP", device_scale_factor=SCALE)
        page.goto(URL)
        page.wait_for_function("document.querySelectorAll('canvas').length === 3")
        page.evaluate(OVERLAY_JS)
        rec = Recorder(page)

        rec.shot(1200)
        print("1 回目:", rec.solve(hold_ms=3200))

        box = page.locator("canvas").first.bounding_box()
        for fx, fy in ADD_AT:
            rec.add_customer(box["x"] + box["width"] * fx, box["y"] + box["height"] * fy)
        print("2 回目:", rec.solve(hold_ms=4000))

        browser.close()
    return rec.frames


def save_gif(frames, out):
    images = [Image.open(io.BytesIO(png)).convert("RGB") for png, _ in frames]
    durations = [ms for _, ms in frames]
    # 色は全コマで同じ 255 色にそろえる (ルートの色が全部出ている最後のコマから作る)。
    # 散らし (dither) を掛けないので、動いていない部分はコマ間で同じ画素になり、ファイルが小さくなる
    palette = images[-1].quantize(colors=255, method=Image.Quantize.MEDIANCUT, dither=Image.Dither.NONE)
    quantized = [im.quantize(palette=palette, dither=Image.Dither.NONE) for im in images]
    quantized[0].save(out, save_all=True, append_images=quantized[1:], duration=durations,
                      loop=0, optimize=False, disposal=1)
    print(f"{out}: {len(images)} コマ, {sum(durations) / 1000:.1f} 秒, {out.stat().st_size / 1024:.0f} KB")


if __name__ == "__main__":
    save_gif(record(), Path(sys.argv[1]) if len(sys.argv) > 1 else DEFAULT_OUT)
