// Renders the iOS app icon from the Android launcher icon's vector layers, so both stores of the drawing stay one.
// Usage: PLAYWRIGHT=/path/to/node_modules/playwright node ios/tools/make-icon.mjs
import { readFileSync } from 'node:fs';
import { createRequire } from 'node:module';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const { chromium } = createRequire(import.meta.url)(process.env.PLAYWRIGHT || 'playwright');
const here = dirname(fileURLToPath(import.meta.url));
const drawables = join(here, '../../app/src/main/res/drawable');
const layers = ['ic_launcher_background.xml', 'ic_launcher_foreground.xml'].map(f => readFileSync(join(drawables, f), 'utf8'));

/** Runs in the page: Android vector drawables to SVG markup. Covers paths, groups and gradient fills. */
function convert(files) {
  let gradients = 0;
  const get = (node, name) => node.getAttribute(`android:${name}`);
  // #AARRGGBB to #RRGGBBAA
  const color = c => (c?.length === 9 ? `#${c.slice(3)}${c.slice(1, 3)}` : c);
  const gradient = (node, id) => {
    const items = [...node.children].map(i => [get(i, 'offset'), get(i, 'color')]);
    const stops = items.length ? items : [[0, get(node, 'startColor')], [0.5, get(node, 'centerColor')], [1, get(node, 'endColor')]];
    const body = stops.filter(([, c]) => c).map(([at, c]) => `<stop offset="${at}" stop-color="${color(c)}"/>`).join('');
    return get(node, 'type') === 'radial'
      ? `<radialGradient id="${id}" gradientUnits="userSpaceOnUse" cx="${get(node, 'centerX')}" cy="${get(node, 'centerY')}" r="${get(node, 'gradientRadius')}">${body}</radialGradient>`
      : `<linearGradient id="${id}" gradientUnits="userSpaceOnUse" x1="${get(node, 'startX')}" y1="${get(node, 'startY')}" x2="${get(node, 'endX')}" y2="${get(node, 'endY')}">${body}</linearGradient>`;
  };
  const draw = node => {
    if (node.tagName === 'group') {
      return `<g transform="translate(${get(node, 'translateX') ?? 0} ${get(node, 'translateY') ?? 0}) scale(${get(node, 'scaleX') ?? 1} ${get(node, 'scaleY') ?? 1})">${[...node.children].map(draw).join('')}</g>`;
    }
    const shade = node.querySelector('gradient');
    const id = `g${gradients++}`;
    return (shade ? gradient(shade, id) : '')
      + `<path d="${get(node, 'pathData')}" fill="${shade ? `url(#${id})` : color(get(node, 'fillColor')) ?? 'none'}"`
      + ` fill-rule="${get(node, 'fillType') === 'evenOdd' ? 'evenodd' : 'nonzero'}" stroke="${color(get(node, 'strokeColor')) ?? 'none'}"`
      + ` stroke-width="${get(node, 'strokeWidth') ?? 0}" stroke-linecap="${get(node, 'strokeLineCap') ?? 'butt'}" stroke-linejoin="${get(node, 'strokeLineJoin') ?? 'miter'}"/>`;
  };
  document.querySelector('svg').innerHTML = files
    .flatMap(f => [...new DOMParser().parseFromString(f, 'text/xml').documentElement.children]).map(draw).join('');
}

// The middle 72 of the 108 grid is what an adaptive icon shows. iOS rounds the corners itself.
const browser = await chromium.launch();
const page = await browser.newPage({ viewport: { width: 1024, height: 1024 } });
await page.setContent('<style>body{margin:0}svg{display:block}</style><svg xmlns="http://www.w3.org/2000/svg" width="1024" height="1024" viewBox="18 18 72 72"></svg>');
await page.evaluate(convert, layers);
await page.screenshot({ path: join(here, '../App/Resources/Assets.xcassets/AppIcon.appiconset/AppIcon.png') });
await browser.close();
