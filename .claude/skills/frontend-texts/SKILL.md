---
name: frontend-texts
description: Rules for every text in the Drinkly apps (Android Compose, iOS SwiftUI, web view) - short headlines that speak for themselves, no subtitles, descriptions or helper texts, and no unnecessary code comments. Use this whenever you add or change a screen, card, dialog, sheet, button, label, empty state, error message or any other visible text in frontend/, and when writing comments in frontend code.
---

# Texts in the apps

Drinkly's screens stay calm and quick to read: a short headline says what something is, and the content
does the rest. Every extra line of explanation is something people have to read past each time. If
something seems to need an explanation, the headline or the control is usually not clear yet, so fix that
instead of adding text.

## Headlines

- **Short:** one to three words where possible. "Bottle", "Daily goal", "Reminders", "Bottles nearby".
- **They speak for themselves:** the headline alone says what the section, card or dialog is about.
  Name the thing, not the action you hope people take: "Daily goal", not "Set your daily hydration goal".
- Sentence case like the existing ones ("Recent drinks", "Active hours"), no period at the end, no emojis.
  A confirmation dialog's title may be a question ("Delete your account?").

## No subtitles, descriptions or helper texts

Don't add:
- a subtitle or description line under a headline
- explanations of what a section or setting does ("Only shown in this app…", "Here you can…")
- hints above or below inputs, placeholder sentences, or tips
- text that repeats what the headline, an icon or the control already shows

What's still fine, because people need it:
- labels of buttons, fields and toggles ("Connect", "Save", "Email")
- values and states ("Paired · 80 %", "Out of range", "1.2 L of 2 L")
- error messages, short and in plain words ("Can't reach the server")
- a question in a confirmation dialog that can't be undone ("Delete account?")
- accessibility labels (`contentDescription`, `accessibilityLabel`): they're not visible but screen
  readers need them, so keep them complete

## Examples

| Instead of | Write |
|---|---|
| "Bottles nearby" + "Several bottles are in range. Tap yours." | "Bottles nearby" (tapping a bottle is obvious) |
| Dialog "Rename bottle" + "Only shown in this app. Leave it empty to use …" | "Rename bottle", with the bottle's own name as the field's placeholder |
| "Your daily hydration goal" + "We recommend 35 ml per kg" | "Daily goal", with the suggested value as a button or preselected |
| Empty state: "You haven't logged any drinks yet. Tap + to add your first drink!" | "No drinks yet" |

## Both apps

Every text exists in the Android and the iOS app and reads the same in both. When you change a text in
one app, change it in the other.

## Code comments

Write a comment only when the code can't say it itself: why something is done in a non-obvious way, a
platform quirk, a workaround. Don't add comments that restate the code, label sections that are obvious,
describe what you changed ("new:", "fixed"), or keep code commented out. Match how sparsely the
surrounding file is commented.

## Existing texts

Apply this to everything you add or change. Don't rewrite texts on other screens without being asked,
but mention ones that break these rules so the team can decide.
