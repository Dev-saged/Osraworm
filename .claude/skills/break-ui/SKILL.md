---
name: break-ui
description: Try to break a screen with realistic worst-case Arabic data (long and one-letter names, huge amounts, zero items, missing fields, 200% font, small phone) and report what broke. Use before calling any new or changed screen done, and when asked to test or stress a UI.
---
<!-- break-ui-managed -->
<!-- break-ui-v1 -->
<!-- Idea and method adapted from github.com/emilkowalski/skills break-ui (MIT, Copyright (c) 2026 Emil Kowalski); Arabic data, Compose and Flutter causes written for Sajed's projects. -->

# Break the UI

Demo data is chosen to look good. Undo that, one field at a time, with values a real user could produce. "ااااااا" proves nothing.

## 1. List every value on the screen
Field, source, type, limit in the schema, optional or not. Include the ones people forget: counts in headers, relative dates, badge text, error text, the length of the list itself. No limit found is a finding.

## 2. One worst-case dataset (spread the failures across rows)
| Kind | Values |
|---|---|
| Long name | عبد الرحمن محمد عبد الفتاح أبو العبادلة · مؤسسة الأقصى للتجارة العامة والمقاولات |
| Short name | رؤى · ص · an empty name |
| Similar names | three customers called محمد أحمد |
| Mixed direction | محل Al-Nour 24 · طلب #1045-B · +970 59 123 4567 |
| Marks and forms | مُحَمَّد with full diacritics · إ أ آ ة ى |
| Amounts | 0 · 0.5 · 1,284,750.25 ₪ · -350 (credit) · three currencies in one list |
| Counts (Arabic plural) | 0 · 1 · 2 · 3 · 11 · 100 (زبون، زبونان، 3 زبائن، 11 زبوناً) |
| Dates | today · a year ago · midnight · Hijri if the app shows it |
| Missing | no phone, no note, no photo, broken photo |
| Lists | 0 items · 1 item · 1,000 items · a search with no result |
| State | first run · offline · slow · expired session · permission refused |

## 3. Put it in through the data, not the layout
Use the same door as the demo data: the repository, fixture or preview parameter. Keep it in previews, tests or the #test screen, never in a release. Do not edit the layout to create a break.

## 4. Render and look
Each state at 320, 360 and 412 dp, font 200%, RTL, dark, landscape, with the keyboard open on forms. Take a screenshot or a snapshot test. Say which findings were seen and which were only read from code.

| What you see | Usual cause | Compose | Flutter |
|---|---|---|---|
| Amount or button pushed off the row | the text took all the space | `Modifier.weight(1f)` on the text, none on the amount | `Expanded` or `Flexible` on the text |
| Avatar or icon squeezed | it shares the shrink | `size()` placed before the weighted text | fixed `SizedBox` outside `Expanded` |
| Text cut at 200% font | fixed height | `heightIn(min = )` | `ConstrainedBox(minHeight)` |
| Yellow and black stripes | overflow | not applicable | wrap, flex or scroll |
| Dots, tails or diacritics clipped | tight line height | line height 1.5 or more, no clipping | `height: 1.5` or more |
| Minus, plus or ₪ jumps sides | no isolate | LTR isolate around the number | `Directionality` LTR around the number |
| Digits dance while updating | proportional figures | `fontFeatureSettings = "tnum"` | `FontFeature.tabularFigures()` |
| Wrong plural | one string for all counts | `pluralStringResource` | `Intl.plural` or the project's helper |
| Last item under the bar | missing content padding | `contentPadding` with the insets | `padding` with `MediaQuery` insets |
| Field hidden by the keyboard | no IME inset | `imePadding()` | `resizeToAvoidBottomInset` and scroll |
| 1,000 rows stutter | not lazy, or no keys | `LazyColumn` with `key` | `ListView.builder` with keys |

Per field, decide: wrap names the user needs, cut secondary text at the end with a way to read all of it, never cut amounts, dates or phone numbers.

## 5. Report
Table, worst first: severity (Broken, Ugly, Fragile), field, value, what happens, fix with file and line. Then choices that need Sajed, one line each with a recommendation. Then what held up. Fix clear faults within the Working rules of CLAUDE.md, render again, and keep the dataset as a test.
