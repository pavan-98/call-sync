# Social share images

Promo images for sharing Call Sync. They use the made-up demo data from `docs/screenshots/`.

| File | Size | Use it for |
| --- | --- | --- |
| `social-preview.png` | 1280×640 | GitHub repository social preview (Settings → General → Social preview) |
| `og.png` | 1200×630 | Link cards: Open Graph, X, LinkedIn, Facebook |
| `square.png` | 1080×1080 | Feed posts: Instagram, WhatsApp, X |
| `story.png` | 1080×1920 | Instagram and WhatsApp status stories |

All four come from one template, `promo.html`. After changing it or the screenshots, render them again:

```sh
node scripts/render-promo.mjs
```

This needs Node.js and [Playwright](https://playwright.dev) with Chromium (`npm i -g playwright && npx playwright install chromium`). The text uses the Inter font if it is installed, otherwise Roboto or the system sans-serif.
