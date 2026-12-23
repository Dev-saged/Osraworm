#!/usr/bin/env python3
# ui-audit-managed
# ui-audit-managed-v2 (Kotlin + Dart)
"""تدقيق واجهة Compose: شاشات بلا حركة، ألوان ثابتة، spinner بدل skeleton، ارتفاعات ثابتة،
إيموجي، أوصاف محتوى ناقصة، وحركة لا تحترم إزالة الحركات. نصائح فقط (يخرج 0) إلا مع --strict.
الاستخدام: python3 tools/ui_audit.py [المسار] [--json] [--strict]   (stdlib فقط)"""
import json
import os
import re
import sys

SKIP = {".git", "build", ".gradle", ".claude", ".idea", "node_modules", "releases", "docs"}
MOTION = re.compile(
    r"AnimatedContainer|AnimatedSwitcher|AnimatedOpacity|AnimatedScale|AnimatedSize|AnimatedPositioned|"
    r"TweenAnimationBuilder|StaggeredEntrance|PressScale|Skeleton\(|AnimatedNumber|AnimationController|Hero\(|"
    r"animate(?:Float|Dp|Color|Int|Size|Offset)AsState|AnimatedVisibility|AnimatedContent|Crossfade|"
    r"updateTransition|rememberInfiniteTransition|SharedTransitionLayout|sharedElement|"
    r"staggeredEntrance|pressScale|\.shimmer\(|animateItem|animateContentSize|Animatable")
SCREEN = re.compile(r"@Composable\s+(?:(?:private|internal)\s+)?fun\s+(\w*(?:Screen|Sheet|Page))\s*\(|class\s+(\w*(?:Screen|Sheet|Page))\s+extends\s+(?:Stateless|Stateful)Widget")
COLOR = re.compile(r"Color\(\s*0x[0-9A-Fa-f]{6,8}\s*\)|Colors\.(?!transparent)\w+")
FIXED_H = re.compile(r"\.height\(\s*\d+\.dp\s*\)|\bheight:\s*\d{2,}\b")
SPINNER = re.compile(r"CircularProgressIndicator|LinearProgressIndicator")
NO_DESC = re.compile(r"contentDescription\s*=\s*null|semanticLabel:\s*null")
EMOJI = re.compile("[\U0001F300-\U0001FAFF\u2600-\u27BF\u2B50\u2705]")
REDUCED = re.compile(r"ANIMATOR_DURATION_SCALE|rememberMotionEnabled|motionEnabled|disableAnimations")
THEME_HINT = re.compile(r"(theme|brand|config|color)", re.I)


def kt_files(root):
    for base, dirs, files in os.walk(root):
        dirs[:] = [d for d in dirs if d not in SKIP]
        for f in files:
            if f.endswith((".kt", ".dart")):
                yield os.path.join(base, f)


def audit(root):
    rep = {"files": 0, "screens": 0, "flat": [], "colors": {}, "fixed_height": {},
           "spinners": {}, "no_desc": {}, "emoji": {}, "ignores_reduced": [], "has_kit": False}
    uses_motion_anywhere = False
    for path in kt_files(root):
        rel = os.path.relpath(path, root)
        try:
            text = open(path, encoding="utf-8").read()
        except (OSError, UnicodeDecodeError):
            continue
        rep["files"] += 1
        if "object MotionSpecs" in text or "class MotionSpecs" in text:
            rep["has_kit"] = True
        screens = [m for m in SCREEN.findall(text) if any(m)]
        moves = bool(MOTION.search(text))
        uses_motion_anywhere = uses_motion_anywhere or moves
        if screens:
            rep["screens"] += len(screens)
            if not moves:
                rep["flat"].append(rel)
        if moves and not REDUCED.search(text):
            rep["ignores_reduced"].append(rel)
        if not THEME_HINT.search(rel):
            n = len(COLOR.findall(text))
            if n:
                rep["colors"][rel] = n
        for key, rx in (("fixed_height", FIXED_H), ("spinners", SPINNER),
                        ("no_desc", NO_DESC), ("emoji", EMOJI)):
            n = len(rx.findall(text))
            if n:
                rep[key][rel] = n
    rep["motion_anywhere"] = uses_motion_anywhere
    return rep


def top(d, n=6):
    return sorted(d.items(), key=lambda kv: -kv[1])[:n]


def render(rep):
    out = ["تدقيق الواجهة (مؤشرات تقريبية: راجع كل بند قبل الإصلاح، والإيموجي المقصود كبيانات ميزة يُستثنى)", "-------------",
           f"ملفات الكود: {rep['files']} | شاشات: {rep['screens']} | حزمة الحركة: {'موجودة' if rep['has_kit'] else 'غير مثبّتة'}"]
    out.append(f"شاشات بلا أي حركة: {len(rep['flat'])}" + ("" if not rep["flat"] else " -> " + ", ".join(rep["flat"][:8])))
    for key, title in (("colors", "ألوان ثابتة خارج الثيم"), ("fixed_height", "ارتفاعات ثابتة (خطر عند الخط 200%)"),
                       ("spinners", "spinner بدل skeleton"), ("no_desc", "contentDescription = null"),
                       ("emoji", "إيموجي في الكود")):
        d = rep[key]
        out.append(f"{title}: {sum(d.values())}" + ("" if not d else " -> " + ", ".join(f"{k}({v})" for k, v in top(d))))
    out.append(f"حركة لا تحترم إزالة الحركات: {len(rep['ignores_reduced'])}" +
               ("" if not rep["ignores_reduced"] else " -> " + ", ".join(rep["ignores_reduced"][:6])))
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
