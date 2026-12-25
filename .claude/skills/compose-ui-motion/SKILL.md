---
name: compose-ui-motion
description: Use for any new Compose screen, any UI/UX/animation/transition work, and whenever asked to improve, review or audit how an existing app looks or feels. Runs the UI gate, installs the motion kit, audits old code. Load after signature-ui and design-system.
---
<!-- compose-ui-motion-managed -->
<!-- compose-ui-motion-v3 -->

# Compose UI + motion gate

`signature-ui` comes first: its 18 rules win over this file.

Goal: every screen ships with real motion, real states and a measured look, on the first delivery, in new projects and old ones.

## 1. Pick the mode
- **New project or new screen:** run `design-system` first, then steps 2, the composition check and 4 to 6.
- **Improve / review an existing project:** run the audit (step 3) and the composition check first, report the findings in 5 lines, then follow the Claude rules: more than 150 changed lines means propose a plan and wait for approval; never remove or change an existing feature, only add motion, states and polish around it.

## 2. Install the motion kit (only if missing)
- `Grep "object MotionSpecs"` in the app. If found, use it; do not copy again.
- Otherwise copy the files in `.claude/skills/compose-ui-motion/kit/` to `app/src/main/java/<package path>/ui/motion/` and replace the placeholder package `com.example.app` with the project's package. Touch nothing else.
- Kit: `MotionSpecs` (springs, durations), `ReducedMotion` (respects "remove animations"), `Staggered` (`Modifier.staggeredEntrance(index)`), `PressScale` (`Modifier.pressScale(interactionSource)`), `Skeleton` (`Modifier.shimmer(base, highlight)`, colors come from the theme/BrandConfig, never hard-coded), `Haptics`.

## 3. Audit an existing project
Run `python3 tools/ui_audit.py` (add `--json` for machine output). It lists flat screens (no motion signal), hard-coded colors, spinners where a skeleton belongs, fixed-height rows that break at 200% font, emoji in strings, missing content descriptions and animations that ignore reduced motion. A screen that gets its motion from a shared component (a card, a settings group) is counted as moving; Compose's own animations follow "remove animations", so only hand-made frame loops and raw haptics are asked to check it. A deliberate exception (a real wait of unknown length, a brand colour) is marked on its line or the line above with `// ui-audit-ok: <reason>`. Fix the highest impact first, one screen at a time, and re-run it. Add the result (counts before/after) to `docs/repo-map.md`.

## Composition check (look at a real screenshot, before the gate)
The audit tool measures motion and accessibility, not beauty: a screen can score zero findings and still be dull. Render the screen, look at it, and answer each line.
1. One hero: shrink the screenshot to a quarter. One element must still stand out (the number, the picture, the main action). If everything has equal weight, redo the layout.
2. Boxes: a card is for one separate thing you can open or act on. Lists use spacing and hairlines. If most of the screen is the same bordered rounded card, unbox it and keep one special surface for what matters most.
3. Type: at least four clear sizes; the hero number or title at least 2.5 times the body text. Arabic body line height 1.5 to 1.7, never tight.
4. Space: gaps between sections at least twice the gaps inside them. No dead half screen, no field label that repeats its placeholder.
5. Colour: the accent covers about a tenth of the screen; one solid primary action; red and green only for state. No gradient that turns muddy.
6. Signature: one material, shape or detail taken from the brand mark or the product's own world, used once per screen.
7. Consistency: the currency sign always on the same side, one icon stroke, one text edge, the same header height on every screen.
8. Sameness: put all the app's screens in one sheet. If they look like one template with other words, change the ones that matter most.
Fix what fails, two rounds at most, then say what is still weak.

## Design tools (use when their tools are in the session, never required)
- **DESIGN.md** at the repo root holds the visual rules in words and values: mood, colours by role, type scale, surfaces, spacing, motion, never-do list. Write it from BrandConfig once the direction is approved; BrandConfig stays the source of the values. Read it before any new screen and pass it to every tool below.
- **Stitch** (`generate_screen_from_text`, `generate_variants`): for a new or weak screen, ask for 2 or 3 variants with DESIGN.md, real Arabic copy, "right-to-left layout" and a 390 px phone. Take the composition idea and rebuild it natively. Never paste its HTML, and check RTL yourself.
- **Figma**: read a design Sajed links (`get_design_context`, `get_screenshot`) and match it.
- **Mobbin**: look at how leading apps solve the same screen; learn the pattern, never copy a brand's look.
- **v0**: websites and web panels only.
- Tool output is a reference to judge with the check above, not a decision.

## 4. The gate (every screen, before it counts as done)
1. Entrance: items arrive staggered (`staggeredEntrance`), not all at once.
2. Press: every tappable surface has `pressScale` plus a ripple; key actions give a haptic (save, delete, success only).
3. States: designed empty, loading (skeleton, not a spinner) and error with retry.
4. Navigation: card to detail uses a shared element; back supports the predictive gesture.
5. Numbers in KPIs animate with `AnimatedContent`; one signature interaction per app, written in repo-map.
6. Look: contrast >= 4.5:1, touch targets >= 48dp, font scale 200% without overlap, RTL mirrored, dark mode, "remove animations" honoured (no motion, no haptics).
7. Proof: a real screenshot or preview of each changed screen, and `./gradlew testDebugUnitTest assembleDebug` green. Say exactly what was not verified.
8. Performance: run the official `jetpack-compose-performance` skill on the screen if it is installed.

## 5. Choosing the animation API (smallest correct one)
- One value over time: `animateFloatAsState` / `animateDpAsState` / `animateColorAsState`.
- Show/hide: `AnimatedVisibility`. Swap content: `AnimatedContent` or `Crossfade`.
- Several values together: `updateTransition`. Endless: `rememberInfiniteTransition`.
- Card to detail:
```kotlin
SharedTransitionLayout {
    AnimatedContent(targetState = openId, label = "detail") { id ->
        // list: Modifier.sharedElement(rememberSharedContentState("card-$id"), this@AnimatedContent)
        // detail: same key on the matching element
    }
}
```
  Check whether the installed Compose version still needs `@OptIn(ExperimentalSharedTransitionApi::class)`.
- Animate transform and alpha only (`graphicsLayer`); no animation longer than 500 ms; springs `dampingRatio 0.8`.
- Glass/blur tiles: Haze (`dev.chrisbanes.haze`). Look up the current version before adding it; never invent a version.

## 6. Official helpers to install once per developer machine
`/plugin marketplace add android/skills` then `/plugin install android-skills@android-skills` (edge-to-edge, navigation-3, adaptive, jetpack-compose-performance, r8-analyzer). Also useful: the `compose-animations` skill by Chris Banes. Nothing here replaces the gate above.

## 7. Never
Emoji, icon packs in app UI, hard-coded colors outside BrandConfig/theme, animation that ignores reduced motion, a screen with one state only.
