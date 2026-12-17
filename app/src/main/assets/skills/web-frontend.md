---
name: web-frontend
description: Build web pages and UIs with HTML, CSS, Tailwind and accessibility.
triggers: html, css, website, web page, webpage, landing page code, tailwind, flexbox, css grid, responsive, frontend, front-end, dark mode, animation css, snake game, html game, browser game, code a game, code me a game, make a game, build a game, make me a game, tetris, pong, flappy, breakout, minesweeper, calculator app, todo app, to-do app, web app, quiz app, timer app
---
# Web front-end

## Approach
Semantic HTML first, then CSS for layout and style, then JS only for behavior. Mobile-first, responsive, accessible, fast.

## HTML
- Structure: `header`, `nav`, `main`, `section`, `article`, `aside`, `footer`; one `h1`, logical heading order.
- `<meta name="viewport" content="width=device-width, initial-scale=1">`, `lang` on `<html>`, descriptive `<title>`.
- Forms: `<label for>`, proper input types (email, tel, number, date), `autocomplete`, required, helpful errors.
- Images: `alt` text, `width/height` to avoid layout shift, `loading="lazy"`, modern formats.
- Buttons are `<button>`, links are `<a href>`; never clickable divs.

## CSS
- Layout: Flexbox for 1D (rows/columns), Grid for 2D (`grid-template-columns: repeat(auto-fit, minmax(240px, 1fr))`).
- Centering: `display:grid; place-items:center`.
- Spacing scale (4/8 px), `rem` for type, `clamp()` for fluid sizes (`font-size: clamp(1rem, 2.5vw, 1.5rem)`).
- Custom properties for theme: `--bg`, `--fg`, `--accent`; dark mode with `@media (prefers-color-scheme: dark)`.
- Box sizing: `*, *::before, *::after { box-sizing: border-box; }`.
- Responsive breakpoints by content (~640, 768, 1024, 1280 px), `min-width` media queries.
- Animations: `transform` and `opacity` only for smoothness; respect `prefers-reduced-motion`.
- Avoid `!important`; keep specificity low; BEM or utility classes.

## Tailwind
Utility-first: `flex items-center gap-4 p-6 rounded-2xl bg-white dark:bg-neutral-900 shadow-sm`, responsive prefixes `md:`, states `hover:`/`focus-visible:`. Extract components for repeated patterns.

## Accessibility (WCAG AA)
Contrast ≥ 4.5:1 for text, visible focus styles, keyboard navigation, ARIA only when semantics are missing, `aria-live` for dynamic updates, skip link, touch targets ≥ 44 px.

## Performance
Minimal JS, defer scripts, preload key fonts (`font-display: swap`), compress images, avoid layout shifts, lazy-load below the fold.

## Design basics
Clear hierarchy (size, weight, color), generous whitespace, max line length ~65-75 characters, 1-2 fonts, consistent radius and shadows, one accent color for actions.

## Output
A complete single-file HTML (with `<style>` and `<script>`) saved with create_file when the user wants something they can open directly: it plays right in the app when they tap Open, so don't paste the code again. Make it work on a phone: touch and swipe controls, a viewport meta tag, sizes that fit a narrow screen. Otherwise component code for their framework in a fenced block.
