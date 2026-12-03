// Renders the social share images in docs/promo/ from docs/promo/promo.html.
// Needs Playwright with Chromium:  node scripts/render-promo.mjs
import { createRequire } from "node:module";
import { fileURLToPath, pathToFileURL } from "node:url";
import path from "node:path";

// require() also finds a globally installed Playwright (NODE_PATH); import does not.
const { chromium } = createRequire(import.meta.url)("playwright");

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "..");
const promo = path.join(root, "docs", "promo");
const template = pathToFileURL(path.join(promo, "promo.html")).href;

const images = [
  ["social-preview", 1280, 640],  // GitHub repository social preview
  ["og", 1200, 630],              // Open Graph / X / LinkedIn / Facebook link card
  ["square", 1080, 1080],         // Instagram, WhatsApp, feed posts
  ["story", 1080, 1920],          // Instagram / WhatsApp status stories
];

const browser = await chromium.launch();
for (const [name, width, height] of images) {
  const page = await browser.newPage({ viewport: { width, height }, deviceScaleFactor: 1 });
  await page.goto(`${template}?size=${name}`);
  await page.evaluate(() => Promise.all([document.fonts.ready,
    ...[...document.images].map((i) => i.decode())]));
  const out = path.join(promo, `${name}.png`);
  await page.screenshot({ path: out });
  console.log(`${path.relative(root, out)}  ${width}x${height}`);
  await page.close();
}
await browser.close();
