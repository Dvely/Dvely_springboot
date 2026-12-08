---
name: qeploy-web-quality
description: Quality floor for any web page or app you create or change in a Qeploy preview — copy that wraps cleanly (Korean included), repeated cards whose buttons and prices line up, layouts that hold from 360px to 1440px, controls that actually work, and a final self-check. Use it whenever you write or edit HTML, CSS, or UI components.
---

# Web quality floor

The person sees your result at once in a live preview, often laid side by side with the version before your change. Small layout faults are what they notice first: one card taller than its neighbours, a single syllable alone on a line, a bar that covers content. Build so that none of these happen, then check before you finish.

## Copy that wraps cleanly

- Set `lang` on `<html>` to the page's language (`ko` for Korean).
- Korean and other CJK copy: give body text `word-break: keep-all; overflow-wrap: anywhere;` so lines break between words, not inside them.
- Headings get `text-wrap: balance`. Paragraphs and card descriptions get `text-wrap: pretty`, so no line ends with one orphaned word or syllable (a lone "맛" on its own line is exactly the fault to avoid).
- Keep sibling copy (card descriptions, plan features) close in length. If one runs much longer than the rest, rewrite it shorter instead of letting it change the card's shape.

## Repeated items line up

- Lay out cards, products and plans with CSS grid, for example `grid-template-columns: repeat(auto-fit, minmax(240px, 1fr))`, and let the cards stretch to equal height.
- Make each card a flex column and push its action row (price, button) to the bottom with `margin-top: auto`. Buttons and prices in one row must sit on the same line even when the descriptions above them wrap differently.
- Give images and icons a fixed box (`aspect-ratio`, or width and height) so the text under them starts at the same height in every card.
- Hover and focus effects may change `transform`, `box-shadow` or colour only, never margin, padding or size, so nothing around them moves.

## Holds at every width

- Works from 360px to 1440px wide with no horizontal scroll: `min-width: 0` on flex and grid children that hold text, `max-width: 100%` on media, and rows that wrap rather than squeeze.
- A fixed header, footer or bottom bar reserves its own height (padding on `body` or `main`) so it never covers content, and its contents stay on one line (truncate long text with an ellipsis rather than wrapping).
- Body text is at least 16px, line length stays under about 75 characters, and type uses relative units.

## Controls that work

- Every visible button does something real: update a count, a total, a state. No dead buttons. Use `<button>` for actions and `<a>` for navigation.
- Keep state in one place and render from it. Format money and numbers with `Intl.NumberFormat` (for example `ko-KR`, giving 4,500원).
- Visible `:focus-visible` styles, touch targets at least 44px tall, text contrast at least 4.5:1, and `prefers-reduced-motion` respected.

## Before you finish

1. Re-read every file you changed from top to bottom once, the way the person will see the page.
2. If you wrote JavaScript in its own file, run `node --check <file>` on it. Keep inline scripts small.
3. Walk this checklist against the actual markup and CSS, fix whatever fails, and only then write your closing note.
