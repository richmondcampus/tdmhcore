# Pre-compiling the queuing page

`q.html` carries its JSX raw and loads `@babel/standalone` to compile it in the
browser every time the page opens. Fine on a PC, costly on a kiosk or a TV.

    cd tools
    npm install
    node precompile.js ../q.html ../qk.html

## What it changes

| | q.html | qk.html |
|---|---|---|
| Babel downloaded | 2.8 MB, every load | none |
| JSX compiled | in the browser, every load | once, here |
| First render (desktop, warm cache) | ~930 ms | ~240 ms |
| `?.` and `??` left in the page | 113 | 0 |

That last row matters more than the speed. Those two pieces of syntax need
Chrome 80 or newer, and `@babel/standalone` with the `react` preset does not
remove them — it only handles JSX. Compiling down to Chrome 61 means an older
WebView can run the page at all, instead of showing a blank screen.

Verified against every mode — login, `?kiosk=1`, `?tv=lab`, `?tv=lab&theme=dark`,
`?tv=main`: identical rendered DOM, no console errors.

## If you adopt it everywhere

Rename `q.html` to `q.src.html`, edit that from then on, and generate `q.html`
from it:

    node precompile.js ../q.src.html ../q.html

Then every page keeps its address and everyone gets the faster build. The catch
is that **the generated file is what ships** — re-run the command after every
edit, or the change will not show up.
