#!/usr/bin/env python3
# screens-managed-v2
"""معرض صور الشاشات لكل بناء، يُفتح من الموبايل: github.com/<المالك>/<المستودع>/tree/screens
  emulator OUT APK   يفتح التطبيق في المحاكي ويصوّر الشاشة الأولى والتبويبات (فاتح، داكن، خط كبير)
  publish OUT        ينشر الصور في مجلد الفرع الحالي داخل فرع screens"""
import glob
import html
import os
import re
import shutil
import subprocess
import sys
import tempfile
import time
import urllib.parse
import xml.etree.ElementTree as ET

SIZE = (1080, 2280)


def run(*cmd, check=False, binary=False, cwd=None):
    r = subprocess.run(cmd, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, cwd=cwd, timeout=300)
    if check and r.returncode:
        raise SystemExit(f"{' '.join(cmd[:3])}: {r.stdout.decode(errors='replace')[-600:]}")
    return r.stdout if binary else r.stdout.decode(errors="replace")


def shell(*cmd):
    return run("adb", "shell", *cmd)


def nodes():
    for _ in range(3):
        said = shell("uiautomator", "dump", "/sdcard/ui.xml")
        if "dumped" in said:
            break
        print("uiautomator:", said.strip()[:200])
        time.sleep(2)
    else:
        return []
    text = run("adb", "exec-out", "cat", "/sdcard/ui.xml")
    start = text.find("<?xml")
    try:
        return list(ET.fromstring(text[start:].encode()).iter("node")) if start >= 0 else []
    except ET.ParseError:
        return []


def bounds(node):
    return tuple(map(int, re.findall(r"-?\d+", node.get("bounds", "0 0 0 0"))[:4]))


def tabs(tree, package, size=SIZE):
    """شريط التنقل فقط: ثلاثة عناصر فأكثر قابلة للضغط في صف واحد أسفل الشاشة. لا يُضغط أي زر آخر."""
    width, height = size
    rows = {}
    for n in tree:
        if n.get("package") != package or n.get("clickable") != "true":
            continue
        x1, y1, x2, y2 = bounds(n)
        if y1 < height * 0.84 or x2 - x1 > width * 0.45 or x2 <= x1:
            continue
        rows.setdefault(round((y1 + y2) / 2 / 40), {})[(x1 + x2) // 2] = (y1 + y2) // 2
    row = max(rows.values(), key=len, default={})
    if not 3 <= len(row) <= 6:
        return []
    return [(x, row[x]) for x in sorted(row, reverse=True)]


def emulator(out, apk):
    os.makedirs(out, exist_ok=True)
    tools = sorted(glob.glob(os.path.join(os.environ["ANDROID_HOME"], "build-tools", "*", "aapt2")))
    package = re.search(r"package: name='([^']+)'", run(tools[-1], "dump", "badging", apk)).group(1)
    for scale in ("window_animation_scale", "transition_animation_scale"):
        shell("settings", "put", "global", scale, "0")
    shell("settings", "put", "global", "hide_error_dialogs", "1")
    # بلا إنترنت: لا نافذة تحديث تغطي الشاشة، ولا اتصال بخوادم حقيقية
    shell("cmd", "connectivity", "airplane-mode", "enable")
    shell("wm", "size", "%dx%d" % SIZE)
    shell("wm", "density", "440")
    result = run("adb", "install", "-r", "-g", apk)
    if "Success" not in result:
        raise SystemExit("install: " + result[-400:])
    shell("cmd", "locale", "set-app-locales", package, "--locales", "ar")

    def snap(name):
        data = run("adb", "exec-out", "screencap", "-p", binary=True)
        if data.startswith(b"\x89PNG"):
            open(os.path.join(out, name + ".png"), "wb").write(data)
            return int.from_bytes(data[16:20], "big"), int.from_bytes(data[20:24], "big")
        return SIZE

    def launch():
        shell("am", "force-stop", package)
        run("adb", "logcat", "-c")
        shell("monkey", "-p", package, "-c", "android.intent.category.LAUNCHER", "1")
        time.sleep(12)
        if not shell("pidof", package).strip():
            crash = re.findall(r"AndroidRuntime: (.*)", run("adb", "logcat", "-d", "-s", "AndroidRuntime:E"))
            raise SystemExit("التطبيق أُغلق عند الفتح: " + " | ".join(crash[1:4]))

    # أول فتح يهيّئ التطبيق (قاعدة، WebView): لا يُصوَّر
    launch()
    time.sleep(10)
    for mode, night, font in (("light", "no", "1.0"), ("dark", "yes", "1.0"), ("large-text", "no", "1.6")):
        shell("cmd", "uimode", "night", night)
        shell("settings", "put", "system", "font_scale", font)
        time.sleep(2)
        launch()
        size = snap(f"01-first-{mode}")
        bar = []
        for _ in range(3):
            bar = bar or tabs(nodes(), package, size)
        print(mode, size, "tabs:", len(bar))
        for i, (x, y) in enumerate(bar[1:], 2):
            shell("input", "tap", str(x), str(y))
            time.sleep(3)
            snap(f"{i:02d}-tab-{mode}")


def slug(branch):
    return re.sub(r"[^A-Za-z0-9._-]+", "-", branch).strip("-.") or "branch"


def page(branch, names, commit, link):
    rows = []
    for i in range(0, len(names), 2):
        cells = "".join(
            f'<td align="center" width="50%"><img src="{urllib.parse.quote(n)}" width="100%"><br><code>{html.escape(n[:-5])}</code></td>'
            for n in names[i:i + 2])
        rows.append(f"<tr>{cells}</tr>")
    return (f'<div dir="rtl">\n\n# شاشات {html.escape(branch)}\n\n{html.escape(commit)}\n\n'
            f'<a href="{html.escape(link)}">صفحة البناء والـAPK</a>\n\n</div>\n\n<table>\n' + "\n".join(rows) + "\n</table>\n")


def publish(out):
    from PIL import Image
    files = sorted(glob.glob(os.path.join(out, "**", "*.png"), recursive=True))
    if not files:
        print("::notice::لا صور لنشرها")
        return
    repo, branch = os.environ["GITHUB_REPOSITORY"], os.environ["GITHUB_REF_NAME"]
    remote = run("git", "remote", "get-url", "origin").strip()
    auth = run("git", "config", "--get", "http.https://github.com/.extraheader").strip()
    commit = run("git", "log", "-1", "--format=%h %s").strip()
    link = f"https://github.com/{repo}/actions/runs/{os.environ.get('GITHUB_RUN_ID', '')}"
    live = {slug(l.split("refs/heads/")[1]) for l in run("git", "ls-remote", "--heads", "origin").splitlines() if "refs/heads/" in l}
    live.add(slug(branch))
    for attempt in range(4):
        with tempfile.TemporaryDirectory() as work:
            def git(*a, check=True):
                extra = ["-c", f"http.https://github.com/.extraheader={auth}"] if auth else []
                return run("git", *extra, *a, check=check, cwd=work)
            git("init", "-q", "-b", "screens")
            git("remote", "add", "origin", remote)
            git("fetch", "-q", "--depth", "1", "origin", "screens", check=False)
            old = git("rev-parse", "-q", "--verify", "FETCH_HEAD", check=False).strip()
            old = old if re.fullmatch(r"[0-9a-f]{40}", old) else ""
            if old:
                git("checkout", "-q", old, "--", ".")
            for d in os.listdir(work):
                if d != ".git" and os.path.isdir(os.path.join(work, d)) and d not in live:
                    shutil.rmtree(os.path.join(work, d))
            target = os.path.join(work, slug(branch))
            shutil.rmtree(target, ignore_errors=True)
            os.makedirs(target)
            names = []
            for f in files:
                name = os.path.splitext(os.path.basename(f))[0] + ".webp"
                image = Image.open(f).convert("RGB")
                if image.width > 720:
                    image = image.resize((720, round(image.height * 720 / image.width)), Image.LANCZOS)
                if image.height > 16000:
                    continue
                image.save(os.path.join(target, name), quality=82)
                if name not in names:
                    names.append(name)
            with open(os.path.join(target, "README.md"), "w", encoding="utf-8") as fh:
                fh.write(page(branch, names, commit, link))
            folders = sorted((d for d in os.listdir(work) if d != ".git" and os.path.isdir(os.path.join(work, d))),
                             key=lambda d: (d != "main", d))
            with open(os.path.join(work, "README.md"), "w", encoding="utf-8") as fh:
                fh.write('<div dir="rtl">\n\n# شاشات آخر بناء\n\n' + "\n".join(f"- [{d}]({d}/README.md)" for d in folders) + "\n\n</div>\n")
            git("add", "-A")
            git("-c", "user.name=github-actions[bot]", "-c", "user.email=41898282+github-actions[bot]@users.noreply.github.com",
                "commit", "-q", "-m", f"screens: {slug(branch)} [skip ci]")
            pushed = subprocess.run(
                ["git", *(["-c", f"http.https://github.com/.extraheader={auth}"] if auth else []), "push", "-q",
                 f"--force-with-lease=refs/heads/screens:{old}", "origin", "HEAD:refs/heads/screens"],
                cwd=work, capture_output=True)
            if pushed.returncode == 0:
                url = f"https://github.com/{repo}/tree/screens/{slug(branch)}"
                print(f"::notice::{len(names)} صورة: {url}")
                if os.environ.get("GITHUB_STEP_SUMMARY"):
                    open(os.environ["GITHUB_STEP_SUMMARY"], "a", encoding="utf-8").write(f"## [افتح صور الشاشات ({len(names)})]({url})\n")
                return
        time.sleep(3 * (attempt + 1))
    raise SystemExit("تعذّر نشر الصور: " + pushed.stderr.decode(errors="replace")[-300:])


if __name__ == "__main__":
    if sys.argv[1:2] == ["emulator"] and len(sys.argv) == 4:
        emulator(sys.argv[2], sys.argv[3])
    elif sys.argv[1:2] == ["publish"] and len(sys.argv) == 3:
        publish(sys.argv[2])
    else:
        sys.exit(__doc__)
