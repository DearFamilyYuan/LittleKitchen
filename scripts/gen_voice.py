#!/usr/bin/env python3
"""Generate the bilingual voice lines for Little Kitchen with MiMo TTS.

Each line is synthesized twice:
  app/src/main/res/raw/<id>.ogg      -> English (default)
  app/src/main/res/raw-zh/<id>.ogg   -> Chinese (zh* locales)

Android's locale resource rule then picks the language automatically
(same convention as the sibling projects' prompt.wav).

The TTS CLI is passed via the MIMO_TTS environment variable (absolute
path to mimo_tts.py) so no machine-specific path is committed:

  MIMO_TTS=/path/to/mimo_tts.py python3 scripts/gen_voice.py

Requires: the MiMo TTS skill launcher (mimo_tts.py) and ffmpeg on PATH.
Re-runnable; existing outputs are skipped unless --force is given.
Parallel workers: TTS_WORKERS (default 4).
"""
import os
import re
import subprocess
import sys
import tempfile
from concurrent.futures import ThreadPoolExecutor, as_completed

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), ".."))
RAW = os.path.join(ROOT, "app", "src", "main", "res", "raw")        # English
RAW_ZH = os.path.join(ROOT, "app", "src", "main", "res", "raw-zh")  # Chinese

TTS = os.environ.get("MIMO_TTS", "")
WORKERS = int(os.environ.get("TTS_WORKERS", "4"))
FORCE = "--force" in sys.argv

ZH_STYLE = "活泼可爱的童声，语速稍慢，句尾上扬带着笑意"
EN_STYLE = ("A lively cheerful young child's voice, slightly slow, "
            "with a happy rising tone at the end of each sentence")
ZH_VOICE = "冰糖"
EN_VOICE = "Mia"

TARGET_PEAK_DB = -1.5
SILENCE_DB = "-45dB"
MIN_DUR, MAX_DUR = 0.5, 8.0

# (id, Chinese text, English text)
LINES = [
    # ---- flow prompts ----
    ("prompt_select_dish", "今天做什么菜呀？点一个吧！", "What should we cook today? Tap one!"),
    ("select_tomato_egg", "番茄炒蛋！好香呀！", "Tomato and egg! Yummy!"),
    ("select_veg_soup", "蔬菜汤！好香呀！", "Veggie soup! Yummy!"),
    ("select_fruit_salad", "水果沙拉！甜甜的！", "Fruit salad! So sweet!"),
    ("select_cookies", "小饼干！香香的！", "Little cookies! Smells good!"),
    ("select_noodles", "面条！滑溜溜！", "Noodles! Slurp slurp!"),
    ("select_tomato_soup", "番茄蛋汤！好香呀！", "Tomato egg soup! Yummy!"),
    ("select_carrot_egg", "胡萝卜炒蛋！好香呀！", "Carrot and eggs! Yummy!"),
    ("select_egg_pancake", "鸡蛋饼！香香的！", "Egg pancake! Smells good!"),
    ("select_potato_pancake", "土豆饼！香香的！", "Potato pancake! Smells good!"),
    ("select_banana_pancake", "香蕉饼！甜甜的！", "Banana pancake! So sweet!"),
    ("select_strawberry_cookie", "草莓饼干！甜甜的！", "Berry cookies! So sweet!"),
    ("select_veg_salad", "蔬菜沙拉！脆脆的！", "Veggie salad! So crunchy!"),
    ("select_egg_noodles", "鸡蛋面！滑溜溜！", "Egg noodles! Slurp slurp!"),
    ("select_tomato_noodles", "番茄拌面！好香呀！", "Tomato noodles! Yummy!"),
    ("select_fruit_soup", "水果甜汤！甜甜的！", "Fruit soup! So sweet!"),
    # ---- wash ----
    ("wash_start", "脏脏的，帮它洗一洗吧！", "It is muddy. Wash it clean!"),
    ("wash_rub", "洗呀洗～", "Washy washy~"),
    ("wash_retry", "再擦擦看～", "Wipe it some more~"),
    ("wash_done", "洗干净啦！真棒！", "All clean! Great job!"),
    # ---- cut ----
    ("cut_tomato", "把番茄切小块吧！", "Cut the tomato into little pieces!"),
    ("cut_carrot", "把胡萝卜切小块吧！", "Cut the carrot into little pieces!"),
    ("cut_potato", "把土豆切小块吧！", "Cut the potato into little pieces!"),
    ("cut_apple", "把苹果切小块吧！", "Cut the apple into little pieces!"),
    ("cut_banana", "把香蕉切小块吧！", "Cut the banana into little pieces!"),
    ("tear_greens", "把青菜撕开吧！", "Tear the greens apart!"),
    ("cut_praise", "切得真好！", "Nice cutting!"),
    ("cut_done", "切好啦！真整齐！", "All cut! So neat!"),
    # ---- crack egg ----
    ("egg_start", "把鸡蛋打进去吧！", "Crack the eggs in!"),
    ("egg_hit", "打进去啦！", "In it goes!"),
    ("egg_done", "鸡蛋准备好啦！", "The eggs are ready!"),
    # ---- add ingredients ----
    ("add_tomato", "把番茄放进锅里～", "Put the tomato in the pot~"),
    ("add_egg", "把鸡蛋放进锅里～", "Put the eggs in the pot~"),
    ("add_scallion", "把葱放进锅里～", "Put the green onion in the pot~"),
    ("add_carrot", "把胡萝卜放进锅里～", "Put the carrot in the pot~"),
    ("add_potato", "把土豆放进锅里～", "Put the potato in the pot~"),
    ("add_greens", "把青菜放进锅里～", "Put the greens in the pot~"),
    ("add_apple", "把苹果放进碗里～", "Put the apple in the bowl~"),
    ("add_banana", "把香蕉放进碗里～", "Put the banana in the bowl~"),
    ("add_strawberry", "把草莓放进碗里～", "Put the strawberry in the bowl~"),
    ("add_flour", "把面粉放进碗里～", "Put the flour in the bowl~"),
    ("add_sugar", "把糖放进碗里～", "Put the sugar in the bowl~"),
    ("add_noodles", "把面条放进锅里～", "Put the noodles in the pot~"),
    ("add_retry", "再试试看～", "Try again~"),
    ("add_done", "食材都齐啦！", "Everything is in!"),
    ("ok_tomato", "番茄进去啦！", "The tomato is in!"),
    ("ok_egg", "鸡蛋进去啦！", "The eggs are in!"),
    ("ok_scallion", "葱进去啦！", "The green onion is in!"),
    ("ok_carrot", "胡萝卜进去啦！", "The carrot is in!"),
    ("ok_potato", "土豆进去啦！", "The potato is in!"),
    ("ok_greens", "青菜进去啦！", "The greens are in!"),
    ("ok_apple", "苹果进去啦！", "The apple is in!"),
    ("ok_banana", "香蕉进去啦！", "The banana is in!"),
    ("ok_strawberry", "草莓进去啦！", "The strawberry is in!"),
    ("ok_flour", "面粉进去啦！", "The flour is in!"),
    ("ok_sugar", "糖进去啦！", "The sugar is in!"),
    ("ok_noodles", "面条进去啦！", "The noodles are in!"),
    # ---- stir ----
    ("stir_fry", "炒呀炒～炒呀炒～", "Stir-fry, stir-fry~"),
    ("stir_soup", "搅呀搅～搅呀搅～", "Stir and stir~"),
    ("stir_mix", "拌呀拌～拌呀拌～", "Mix and mix~"),
    ("stir_knead", "揉呀揉～揉呀揉～", "Knead and knead~"),
    ("stir_boil", "煮呀煮～煮呀煮～", "Boil and boil~"),
    ("stir_done", "好香呀！熟啦！", "Smells yummy! All done!"),
    # ---- plate & serve ----
    ("plate_start", "盛到盘子里吧！", "Put it on the plate!"),
    ("plate_done", "哇，摆得真好看！", "Wow, looks beautiful!"),
    ("serve_start", "端给妈妈吃吧！", "Serve it to Mom!"),
    ("serve_eat", "哇！太好吃了！谢谢你！", "Yum! So delicious! Thank you!"),
    ("serve_again", "再喂一口！", "One more bite!"),
    # ---- session ----
    ("session_end", "今天做饭结束啦，明天再来！", "Cooking is done today. See you tomorrow!"),
    ("timer_notice", "小宝贝，游戏时间到了，把手机还给爸爸妈妈吧",
     "Sweetie, game time is up. Give the phone back to Mom and Dad, please."),
]


def run(cmd):
    p = subprocess.run(cmd, capture_output=True, text=True)
    if p.returncode != 0:
        raise RuntimeError(f"{' '.join(cmd)}\n{p.stderr[-1500:]}")
    return p


def probe(path):
    p = subprocess.run(["ffmpeg", "-y", "-i", path, "-f", "null", "-"],
                       capture_output=True, text=True)
    m = re.search(r"Duration: (\d+):(\d+):(\d+\.\d+)", p.stderr)
    dur = int(m.group(1)) * 3600 + int(m.group(2)) * 60 + float(m.group(3))
    mv = re.search(r"max_volume: (-?\d+\.\d+) dB", p.stderr)
    peak = float(mv.group(1)) if mv else 0.0
    return dur, peak


def synth_one(line_id, text, lang):
    out_dir = RAW if lang == "en" else RAW_ZH
    out = os.path.join(out_dir, f"{line_id}.ogg")
    if os.path.exists(out) and not FORCE:
        return line_id, lang, "skip"
    os.makedirs(out_dir, exist_ok=True)
    voice = ZH_VOICE if lang == "zh" else EN_VOICE
    style = ZH_STYLE if lang == "zh" else EN_STYLE
    with tempfile.TemporaryDirectory() as td:
        raw = os.path.join(td, "raw.wav")
        run(["python3", TTS, text, "--voice", voice, "--style", style,
             "--out", raw])
        # trim silence both ends (areverse trick) + 15 ms fades
        trimmed = os.path.join(td, "trim.wav")
        run(["ffmpeg", "-y", "-i", raw,
             "-af", f"silenceremove=start_periods=1:start_threshold={SILENCE_DB}:"
                    f"start_silence=0.05,areverse,"
                    f"silenceremove=start_periods=1:start_threshold={SILENCE_DB}:"
                    f"start_silence=0.05,areverse,"
                    f"afade=t=in:st=0:d=0.015,areverse,afade=t=in:st=0:d=0.015,"
                    f"areverse",
             "-ar", "44100", "-ac", "1", "-sample_fmt", "s16", trimmed])
        # peak-normalize to TARGET_PEAK_DB, ship as ogg (wav is stored
        # uncompressed inside the APK and blows up its size)
        _, peak = probe(trimmed)
        gain = TARGET_PEAK_DB - peak
        run(["ffmpeg", "-y", "-i", trimmed,
             "-af", f"volume={gain:.1f}dB",
             "-ar", "44100", "-ac", "1",
             "-c:a", "libvorbis", "-q:a", "4", out])
    dur, peak = probe(out)
    if not (MIN_DUR <= dur <= MAX_DUR):
        print(f"WARN {line_id} ({lang}): duration {dur:.2f}s out of range")
    return line_id, lang, f"{dur:.2f}s peak {peak:.1f}dB"


def main():
    if not TTS or not os.path.exists(TTS):
        sys.exit("Set MIMO_TTS=/absolute/path/to/mimo_tts.py first")
    jobs = [(lid, text, lang) for lid, zh, en in LINES
            for lang, text in (("zh", zh), ("en", en))]
    todo = [j for j in jobs
            if FORCE or not os.path.exists(
                os.path.join(RAW if j[2] == "en" else RAW_ZH, f"{j[0]}.ogg"))]
    print(f"{len(jobs)} outputs total, {len(todo)} to synthesize "
          f"({WORKERS} workers)")
    errors = 0
    with ThreadPoolExecutor(max_workers=WORKERS) as ex:
        futs = {ex.submit(synth_one, *j): j for j in todo}
        for fut in as_completed(futs):
            lid, lang, info = None, None, None
            try:
                lid, lang, info = fut.result()
                print(f"[{lang}] {lid}: {info}", flush=True)
            except Exception as e:
                errors += 1
                j = futs[fut]
                print(f"ERROR {j[0]} ({j[2]}): {e}", flush=True)
    if errors:
        sys.exit(f"{errors} lines failed")
    print("done ->", RAW, "|", RAW_ZH)


if __name__ == "__main__":
    main()
