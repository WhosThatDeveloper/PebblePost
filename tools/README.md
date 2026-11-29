# tools

The logo and the README banner are drawn as HTML and SVG, so they can be edited as text. They are original art.

| File | Makes |
|---|---|
| `logo.html` | The logo: a perforated postage stamp with a pebble-shaped envelope and a wax seal. Used for `docs/images/logo.png` (512 px) and the mod icon `common/src/main/resources/pebblepost_logo.png` (128 px). |
| `hero.html` | The README banner, `docs/images/hero.png` (1280 × 420). It uses `docs/images/logo.png`, so render the logo first. |

To render them, take a screenshot of the element in any Chromium-based browser, or use Playwright:

```js
// render.mjs: node render.mjs <html file> <out.png> <selector> <width> <height> <scale>
import { chromium } from 'playwright';
import { pathToFileURL } from 'node:url';
const [file, out, selector, w, h, scale] = process.argv.slice(2);
const browser = await chromium.launch();
const page = await browser.newPage({ viewport: { width: +w, height: +h }, deviceScaleFactor: +scale });
await page.goto(pathToFileURL(file).href);
await page.waitForTimeout(400);
await page.locator(selector).screenshot({ path: out, omitBackground: true });
await browser.close();
```

```sh
node render.mjs tools/logo.html docs/images/logo.png '#logo' 512 512 1
node render.mjs tools/logo.html common/src/main/resources/pebblepost_logo.png '#logo' 512 512 0.25
node render.mjs tools/hero.html docs/images/hero.png '#hero' 1280 420 1
```

The screenshots in `docs/images/` are from the game, cropped.
