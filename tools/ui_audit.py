#!/usr/bin/env python3
# ui-audit-managed
# ui-audit-managed-v3.2 (Kotlin + Dart, shared components, waivers on frame loops, template signs)
"""تدقيق واجهة Compose/Flutter: شاشات بلا حركة، ألوان ثابتة، انتظار غير محدد بدل skeleton، ارتفاعات ثابتة
تحمل نصاً، إيموجي، أزرار أيقونة بلا وصف، وحركة خام لا تفحص «إزالة الحركات». نصائح فقط (يخرج 0) إلا مع --strict.

الإصدار 3 يتتبّع الحركة عبر المكوّنات: شاشة تستدعي مكوّناً متحركاً (مثل ListCard أو SettingsGroup) ليست مسطحة،
ومكوّنات الحزمة تفحص الإعداد داخلها. في Compose تتبع دوال الحركة القياسية «إزالة الحركات» وحدها، فيُسأل فقط عن الحلقات اليدوية والاهتزاز.
الاستخدام: python3 tools/ui_audit.py [المسار] [--json] [--strict]   (stdlib فقط)"""
import json
import os
import re
import sys

SKIP = {".git", "build", ".gradle", ".claude", ".idea", "node_modules", "releases", "docs", "test", "androidTest"}

# حركة من الحزمة: تحترم «إزالة الحركات» بنفسها.
KIT = (r"staggeredEntrance|StaggeredEntrance|\.entrance\(|pressScale|PressScale|pressable\(|\.shimmer\(|Skeleton\(|"
       r"AnimatedNumber|rememberSkeletonVisible|rememberEntrance|EmptyScene\(|ListSkeleton\(|ThreadSkeleton\(")
# كل الحركة (للكشف عن الشاشات المسطحة).
RAW = (r"animate(?:Float|Dp|Color|Int|Size|Offset|Value)AsState|AnimatedVisibility|AnimatedContent|Crossfade|"
       r"updateTransition|rememberInfiniteTransition|Animatable\(|animateContentSize|sharedElement|sharedBounds|"
       r"SharedTransitionLayout|animateItem|AnimatedContainer|AnimatedSwitcher|AnimatedOpacity|AnimatedScale|"
       r"AnimatedSize|AnimatedPositioned|TweenAnimationBuilder|AnimationController|Hero\(")
# ما لا يتبع «إزالة الحركات» وحده فيحتاج فحصاً في الملف نفسه: في Compose الحلقات اليدوية والاهتزاز
# (دوال الحركة القياسية تتبع مقياس النظام، ويحرس ذلك AnimatorScaleTest)، وفي Flutter كل حركة.
UNSAFE_KT = re.compile(r"withFrameNanos|withFrameMillis|withInfiniteAnimationFrame|performHapticFeedback|Vibrator|vibrate\(")
UNSAFE_DART = re.compile(r"AnimatedContainer|AnimatedSwitcher|AnimatedOpacity|AnimatedScale|AnimatedSize|"
                         r"AnimatedPositioned|TweenAnimationBuilder|AnimationController|HapticFeedback\.")
MOTION = re.compile(f"{KIT}|{RAW}")
REDUCED = re.compile(r"ANIMATOR_DURATION_SCALE|rememberMotionEnabled|motionEnabled|disableAnimations|ReducedMotion|"
                     r"reduceMotion|LocalReduceMotion|MediaQuery\.of\(\w+\)\.disableAnimations")
SCREEN = re.compile(r"@Composable\s+(?:(?:private|internal)\s+)?fun\s+(\w*(?:Screen|Sheet|Page))\s*\(|"
                    r"class\s+(\w*(?:Screen|Sheet|Page))\s+extends\s+(?:Stateless|Stateful)Widget")
# بداية كل دالة على مستوى الملف (Kotlin) أو كل Widget (Dart)، لتقسيم الملف إلى مكوّنات.
FUN = re.compile(r"^(?:@Composable\s*\n)?(?:(?:private|internal|public)\s+)?fun\s+(?:Modifier\.)?(\w+)\s*\(|"
                 r"^class\s+(\w+)\s+extends\s+(?:Stateless|Stateful)Widget", re.M)
COLOR = re.compile(r"Color\(\s*0x[0-9A-Fa-f]{6,8}\s*\)|(?<![A-Za-z])Colors\.(?!transparent)\w+")
FIXED_H = re.compile(r"\.height\(\s*(\d+)\.dp\s*\)|\bheight:\s*(\d{2,})\b")
FIXED_H_OK = re.compile(r"Spacer|SizedBox\(|Canvas\(|Divider|\.width\(|width:|Image\(|Icon\(")
SPINNER = re.compile(r"CircularProgressIndicator|LinearProgressIndicator")
NO_DESC = re.compile(r"contentDescription\s*=\s*null|semanticLabel:\s*null")
EMOJI = re.compile("[\U0001F300-\U0001FAFF\u2600-\u27BF\u2B50\u2705]")
# علامات القالب الجاهز (مهارة signature-ui): أرقام للمراجعة بالعين، لا أحكام.
GRADIENT = re.compile(r"Brush\.(?:linear|vertical|horizontal|radial|sweep)Gradient|(?:Linear|Radial|Sweep)Gradient\(")
GLASS = re.compile(r"\.hazeEffect\(|\.hazeChild\(|\.blur\(|BackdropFilter\(|RenderEffect\.createBlurEffect")
STOCK_ICON = re.compile(r"(?<![\w.])Icons\.\w+(?:\.\w+)*|CupertinoIcons\.\w+")
DEFAULT_LOOK = re.compile(r"0xFF(?:6200EE|6650A4|6750A4|D0BCFF|3700B3|03DAC5)|dynamic(?:Light|Dark)ColorScheme|FontFamily\.Default", re.I)
RADIUS = re.compile(r"RoundedCornerShape\(\s*(\d+)\.dp|BorderRadius\.circular\(\s*(\d+)")
OWN_ICONS = re.compile(r"^\s*(?:object|class|enum class|enum)\s+Icons\b", re.M)
THEME_HINT = re.compile(r"(theme|brand|config|color)", re.I)
OK_MARK = "ui-audit-ok"  # استثناء مقصود موثّق على السطر نفسه أو السطر الذي قبله: // ui-audit-ok: السبب


def waived(text, pos):
    start = text.rfind("\n", 0, pos) + 1
    prev = text.rfind("\n", 0, max(start - 1, 0)) + 1
    return OK_MARK in text[prev:text.find("\n", pos)]


def code_files(root):
    for base, dirs, files in os.walk(root):
        dirs[:] = [d for d in dirs if d not in SKIP]
        for f in files:
            if f.endswith((".kt", ".dart")):
                yield os.path.join(base, f)


def chunks(text):
    """(اسم الدالة، نصّها) لكل دالة أو Widget على مستوى الملف."""
    marks = [(m.start(), m.group(1) or m.group(2)) for m in FUN.finditer(text)]
    for i, (start, name) in enumerate(marks):
        end = marks[i + 1][0] if i + 1 < len(marks) else len(text)
        yield name, text[start:end]


def call_rx(names):
    if not names:
        return None
    return re.compile(r"(?<![\w.])(?:" + "|".join(sorted(map(re.escape, names))) + r")\s*[({]|\.(?:" +
                      "|".join(sorted(map(re.escape, names))) + r")\(")


def movers(texts):
    """أسماء المكوّنات التي تتحرك بنفسها أو عبر مكوّن متحرك آخر (حتى الاستقرار)."""
    parts = [(name, body) for text in texts.values() for name, body in chunks(text)]
    moving = {name for name, body in parts if MOTION.search(body)}
    for _ in range(6):
        rx = call_rx(moving)
        added = {name for name, body in parts if name not in moving and rx and rx.search(body)}
        if not added:
            break
        moving |= added
    return moving


def indeterminate(text):
    """مؤشرات انتظار بلا نسبة: التقدّم المحدد (progress / value) تقدّم حقيقي لا يُستبدل بهيكل."""
    n = 0
    for m in SPINNER.finditer(text):
        line_start = text.rfind("\n", 0, m.start()) + 1
        if waived(text, m.start()) or text.startswith(("import ", "import'"), line_start):
            continue
        depth, i, call = 0, m.end(), ""
        while i < len(text):
            c = text[i]
            depth += c == "("
            depth -= c == ")"
            call += c
            if depth == 0 and c in ")\n" and call.strip():
                break
            i += 1
        if not re.search(r"\bprogress\s*=|\bvalue:", call):
            n += 1
    return n


def missing_desc(text):
    """أيقونة بلا وصف تكون وحدها هدف الضغط (لا نص بجانبها). الزخرفية بجانب نص سليمة."""
    n = 0
    for m in NO_DESC.finditer(text):
        if waived(text, m.start()):
            continue
        before, around = text[max(0, m.start() - 220):m.start()], text[max(0, m.start() - 300):m.end() + 300]
        tappable = re.search(r"IconButton\(|\.clickable|onClick|onTap|onPressed", before)
        labelled = re.search(r"Text\(|text\s*=|label\s*=|contentDescription\s*=\s*\w*[lL]abel|semantics", around)
        if tappable and not labelled:
            n += 1
    return n


def fixed_heights(text):
    n = 0
    for m in FIXED_H.finditer(text):
        line = text[text.rfind("\n", 0, m.start()) + 1:text.find("\n", m.end())]
        value = int(m.group(1) or m.group(2))
        if value <= 4 or FIXED_H_OK.search(line) or waived(text, m.start()):
            continue
        n += 1
    return n


def audit(root):
    rep = {"files": 0, "screens": 0, "flat": [], "via_components": [], "colors": {}, "fixed_height": {},
           "spinners": {}, "no_desc": {}, "emoji": {}, "ignores_reduced": [], "has_kit": False}
    texts = {}
    for path in code_files(root):
        try:
            with open(path, encoding="utf-8") as f:
                texts[os.path.relpath(path, root)] = f.read()
        except (OSError, UnicodeDecodeError):
            continue
    moving = movers(texts)
    rx = call_rx(moving)
    any_motion = False
    for rel, text in texts.items():
        rep["files"] += 1
        if "object MotionSpecs" in text or "class MotionSpecs" in text:
            rep["has_kit"] = True
        own = bool(MOTION.search(text))
        borrowed = bool(rx and rx.search(text))
        any_motion = any_motion or own
        screens = [m for m in SCREEN.findall(text) if any(m)]
        if screens:
            rep["screens"] += len(screens)
            if not own and not borrowed:
                rep["flat"].append(rel)
            elif not own:
                rep["via_components"].append(rel)
        unsafe = UNSAFE_DART if rel.endswith(".dart") else UNSAFE_KT
        live = [m for m in unsafe.finditer(text)
                if not text[text.rfind("\n", 0, m.start()) + 1:m.start()].lstrip().startswith("import")
                and not waived(text, m.start())]
        if live and not REDUCED.search(text):
            rep["ignores_reduced"].append(rel)
        if not THEME_HINT.search(rel):
            n = sum(1 for m in COLOR.finditer(text) if not waived(text, m.start()))
            if n:
                rep["colors"][rel] = n
        for key, fn in (("fixed_height", fixed_heights), ("spinners", indeterminate), ("no_desc", missing_desc),
                        ("emoji", lambda t: len(EMOJI.findall(t)))):
            n = fn(text)
            if n:
                rep[key][rel] = n
    own_icons = any(OWN_ICONS.search(t) for t in texts.values())
    signs = {"gradients": GRADIENT, "glass": GLASS, "stock_icons": STOCK_ICON, "default_look": DEFAULT_LOOK}
    rep["template_signs"] = {}
    for key, sign in signs.items():
        hits = {}
        for rel, text in texts.items():
            if key == "stock_icons" and own_icons and "androidx.compose.material.icons" not in text:
                continue
            n = sum(1 for m in sign.finditer(text)
                    if not text[text.rfind("\n", 0, m.start()) + 1:m.start()].lstrip().startswith("import")
                    and not waived(text, m.start()))
            if n:
                hits[rel] = n
        rep["template_signs"][key] = hits
    radii = [int(a or b) for t in texts.values() for a, b in RADIUS.findall(t)]
    common = max(set(radii), key=radii.count) if radii else 0
    rep["same_radius"] = {"value": common, "share": round(radii.count(common) / len(radii), 2) if radii else 0, "count": len(radii)}
    rep["motion_anywhere"] = any_motion
    rep["moving_components"] = len(moving)
    return rep


def top(d, n=6):
    return sorted(d.items(), key=lambda kv: -kv[1])[:n]


def render(rep):
    out = ["تدقيق الواجهة v3.2 (مؤشرات: راجع كل بند قبل الإصلاح، والإيموجي المقصود كبيانات ميزة يُستثنى)", "-------------",
           f"ملفات الكود: {rep['files']} | شاشات: {rep['screens']} | مكوّنات متحركة: {rep['moving_components']} | "
           f"حزمة الحركة: {'موجودة' if rep['has_kit'] else 'غير مثبّتة'}"]
    out.append(f"شاشات بلا أي حركة: {len(rep['flat'])}" + ("" if not rep["flat"] else " -> " + ", ".join(rep["flat"][:8])))
    if rep["via_components"]:
        out.append(f"شاشات حركتها من مكوّنات مشتركة (سليمة): {len(rep['via_components'])}")
    for key, title in (("colors", "ألوان ثابتة خارج الثيم"), ("fixed_height", "ارتفاعات ثابتة لحاويات قد تحمل نصاً"),
                       ("spinners", "انتظار غير محدد (فكّر في skeleton)"), ("no_desc", "أزرار أيقونة بلا وصف"),
                       ("emoji", "إيموجي في الكود")):
        d = rep[key]
        out.append(f"{title}: {sum(d.values())}" + ("" if not d else " -> " + ", ".join(f"{k}({v})" for k, v in top(d))))
    out.append(f"حلقات يدوية أو اهتزاز لا يفحص إزالة الحركات: {len(rep['ignores_reduced'])}" +
               ("" if not rep["ignores_reduced"] else " -> " + ", ".join(rep["ignores_reduced"][:6])))
    out.append("علامات القالب الجاهز (تُراجع بالعين حسب signature-ui):")
    for key, title in (("gradients", "تدرجات لونية"), ("glass", "زجاج وتمويه"), ("stock_icons", "أيقونات جاهزة"),
                       ("default_look", "ألوان أو خط Material الافتراضي")):
        d = rep["template_signs"][key]
        out.append(f"  {title}: {sum(d.values())}" + ("" if not d else " -> " + ", ".join(f"{k}({v})" for k, v in top(d, 4))))
    r = rep["same_radius"]
    if r["count"] >= 8 and r["share"] >= 0.6:
        out.append(f"  زاوية واحدة لكل شيء: {r['value']} في {round(r['share'] * 100)}% من الأشكال")
    out.append("")
    if not rep["has_kit"]:
        out.append("التالي: ثبّت حزمة الحركة (kit في مهارة compose-ui-motion أو lib/ui/motion في قالب Flutter) ثم عالج الشاشات المسطحة أولاً.")
    elif rep["flat"]:
        out.append("التالي: عالج الشاشات المسطحة أولاً (دخول متتابع، ضغط، حالات).")
    else:
        out.append("لا شاشات مسطحة. راجع البنود الباقية.")
    return "\n".join(out)


def main(argv):
    args = [a for a in argv if not a.startswith("--")]
    root = args[0] if args else "."
    rep = audit(root)
    if "--json" in argv:
        print(json.dumps(rep, ensure_ascii=False, indent=2))
    else:
        print(render(rep))
    return 1 if "--strict" in argv and rep["flat"] else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
