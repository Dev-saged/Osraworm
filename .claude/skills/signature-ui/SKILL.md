---
name: signature-ui
description: Foundation rules for every app, site or screen. Load FIRST on a new project, new screen, redesign or "improve the UI", so the result has its own identity and does not look AI-made or like Sajed's other apps.
---
<!-- signature-ui-managed -->
<!-- signature-ui-v1 -->

# Signature UI: the foundation

Goal: someone opening the app sees a product made for its people, not a template. These rules come first. `design-system` sets the look, `compose-ui-motion` or `flutter-ui-motion` builds and checks it. If one of them says something softer or different, this file wins. Never remove or change an existing feature to satisfy a rule.

## Step 0. Fingerprint (before any drawing)
1. Read the registry of Sajed's apps: `features/app-fingerprints.md` in Dev-saged/sajed-brain. If the brain is not reachable, say so and compare with the apps you can see.
2. Write this project's fingerprint in `DESIGN.md`, one line each: colour family, Arabic typeface, navigation form, hero form, corner and edge style, surface material, icon style, signature detail.
3. It must differ from every app in the registry on at least 5 of the 8 lines, and always on typeface and colour family. An existing app keeps its approved identity; the rule then applies to what you add.
4. The signature detail comes from the product's own world (a ledger's ruled margin, a stamp, a ticket edge, a loom pattern), never from a design trend.
5. After Sajed approves a direction, add the line to the registry.

## The 18 rules
**Identity**
1. No generic templates. Banned as the main layout: greeting line + stat cards + list of identical cards; a grid of icon tiles in coloured circles; three equal cards in a row; a default Material or shadcn look with the colour swapped. Start from the task and the data, not from a layout.
2. Own design system. Tokens for colour, type, space, radius, elevation and motion live in BrandConfig, described in `DESIGN.md`. A screen never holds a raw value.
3. One palette. One neutral family, one accent on about a tenth of the screen, plus ok, warn and danger for state only. No purple-blue default, no second accent without a job.
4. Custom icons. One hand-drawn family: 24 grid, same stroke, corners and ends, aligned by eye. No stock icon set, no emoji. The two or three icons of the core task carry the brand's shape.
5. Images that belong. Real photos of the product's people, places and goods, or an illustration style defined in `DESIGN.md`, all with the same treatment. Commercially free licence only. No stock handshakes, no generic 3D blobs, no AI-looking people. Without a fitting image, let type and data carry the screen.

**Restraint**
6. Gradients: none by default. At most one per screen, within one hue, with a reason (light, depth, data). Never on text or on every button.
7. Glass: only the floating control layer (bar, menu, floating button), one or two groups, and only over content that moves behind it. Content sits on solid surfaces.
8. No annoying motion. Nothing loops except a live state or loading. Nothing blocks a tap. What is seen dozens of times a day gets almost no motion. Under 300 ms, sheets up to 500 ms. "Remove animations" leaves only a light fade.

**Reading**
9. Typography. One Arabic typeface with its Latin match, two or three weights, one scale with at least four clear steps, body line height 1.5 to 1.7, tabular digits, no letter-spacing on Arabic, no orphan word in titles.
10. Visual hierarchy. One hero per screen, still clear when the screenshot is a quarter of its size. One solid primary action.
11. White space. A 4/8 grid, gaps between sections at least twice the gaps inside them. Group with space first, a hairline second, a box last.

**Use**
12. Micro interactions, each with a job: confirm a press, show a result, explain where something went. Press, save, delete, success, pull and swipe are covered; one signature interaction for the app.
13. Responsive. Works at 320 dp, 360 dp, 412 dp, tablet and landscape, with 200% font, RTL and mixed numbers. Nothing cut, nothing overlapping. Web also at 1280 and up.
14. Accessibility. Text contrast 4.5:1 and large text 3:1, targets 48 dp, labels for the screen reader, visible focus, never colour alone, errors that say what to do.
15. Loading speed. First useful content from local data under 1 s on a mid-range phone, skeleton only for real waits, images sized and cached, 60 fps scrolling, no heavy work on the main thread. Measure and report the number; never claim it.
16. Short journeys. Write the main task as steps, then cut: no step that asks for what the app knows, sensible defaults, resume after interruption, undo instead of "are you sure". The most frequent task takes three taps or fewer from launch.
17. Conversion, honestly. Name the one action that matters (sale recorded, order sent, sign-up), show its value before asking, ask for permission and account only when needed, one clear next step on every empty and success state. No fake urgency, no fake numbers or reviews, no hidden cost.
18. Full audit before "done": the table below, on real screenshots.

**Words.** The interface speaks like a person from the user's place: the button says the action ("سجّل البيع", not "إرسال"), no filler such as "مرحباً بك في تطبيقنا الرائع", no "حلول ذكية" or "تجربة سلسة". Sample data uses real names, amounts and dates from the product's world.

## The audit (rule 18)
Run `python3 tools/ui_audit.py` for the countable part, then render every changed screen and judge it by eye. Report one table: rule number, pass or fail, evidence (screenshot, number or file), fix. Fix the worst three, two rounds at most, then list what still fails or was not checked. A rule nobody checked is reported as "not checked", never as a pass.
Last question, answered in writing: "If the name and logo were removed, could this be another app of Sajed's?" If yes, the work is not finished.

## Order of work
New project or full redesign: fingerprint, references for the same kind of screen, three directions that differ in layout, type, colour and navigation, look at them and fix the worst, stop for Sajed's choice, `DESIGN.md`, build, audit.
Existing app: screenshots, audit, worst three problems, "now and proposed" for one screen, then the Working rules in CLAUDE.md decide whether to wait for approval.
