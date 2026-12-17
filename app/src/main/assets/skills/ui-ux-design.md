---
name: ui-ux-design
description: UI/UX design: app screens, layouts, color, typography, usability reviews.
triggers: ui design, ux, user interface, user experience, wireframe, mockup, color palette, typography, font pairing, app design, design review, usability, figma, dark theme design, onboarding flow
---
# UI/UX design

## Start from the user and the task
Who uses it, on what device, in what context, to do what (top 3 tasks)? Design for the main task path first; everything else is secondary.

## Layout
- Visual hierarchy: size, weight, color and position show importance. One primary action per screen.
- Grid and spacing scale: 4/8 pt system (8, 16, 24, 32, 48). Consistent margins (16-24 dp on mobile).
- Group related items (proximity), align everything to a few lines, generous whitespace.
- Mobile: thumb zone (primary actions bottom), touch targets ≥ 44-48 dp, bottom navigation for 3-5 top destinations.
- Content first, chrome minimal. Progressive disclosure for advanced options.

## Typography
- 1-2 typefaces; a clear scale (e.g., 12/14/16/20/24/32). Body 16 sp on mobile, line height 1.4-1.6, line length 45-75 characters.
- Weight and size for hierarchy before color. Sentence case for UI labels.
- Pairings: a neutral sans (Inter, Roboto, SF) for UI; optionally a serif or display font for headings.

## Color
- Start neutral (grays) + one accent color for actions and selection. Semantic colors: success green, warning amber, error red, info blue.
- Contrast WCAG AA: 4.5:1 body text, 3:1 large text and UI components. Compute contrast with run_js using relative luminance if precise numbers are needed.
- Dark mode: not pure inversion; use near-black (#000 for OLED minimal themes, or #121212) and elevated surfaces slightly lighter; reduce saturation of accents; white text at ~87% opacity for body if not high-contrast.
- 60-30-10 rule: dominant, secondary, accent.
- Palettes: give hex codes with role names (bg, surface, text, muted, accent, border).

## Interaction and states
Every component: default, hover/pressed, focus, disabled, loading, error, empty state. Feedback within 100 ms; skeletons or progress for waits > 1 s. Animations 150-300 ms, ease-out, meaningful (show where things come from). Undo instead of confirm dialogs where possible.

## Forms
One column, labels above fields, smart defaults, inline validation after blur, specific error messages, correct keyboards, autofill, primary button states clearly.

## Usability review (heuristics)
Visibility of status, match with real-world language, user control (undo/back), consistency, error prevention, recognition over recall, flexibility (shortcuts), minimalism, helpful errors, help when needed. Report: issue → heuristic → severity → fix.

## Output
Screen-by-screen description (structure top to bottom), component specs, a color/type token table, and the key interaction notes. For reviews: ranked issues with fixes. ASCII wireframes are fine when helpful.
