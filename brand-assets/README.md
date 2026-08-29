# AXIOM Visual Kit

Brand imagery and motion for AxiomDSF. Everything is built on the **AXIOM Console**
design system in [`frontend/frontend/src/styles.css`](../frontend/frontend/src/styles.css):
one plasma light — violet `#8B5CF6` → cyan `#22D3EE` — over true black-blue `#06070B`.

Open **[`axiom-visual-kit.html`](axiom-visual-kit.html)** for the visual handoff page
(live motion previews + every still + embed snippets + prompt pack).

---

## Contents

```
brand-assets/
├── axiom-visual-kit.html         # handoff / showcase page (self-contained)
├── images/
│   ├── axiom-hero-4k.png             5440×3072  master — hero key visual
│   ├── axiom-hero-{2560,1600,1024}.{webp,jpg}
│   ├── axiom-texture-og-2k.png       2720×1536  master — ambient texture
│   ├── axiom-texture-{2560,1600}.{webp,jpg}
│   ├── axiom-pipeline-band-2k.png    3136×1344  master — decorative band (see note)
│   ├── axiom-pipeline-band-{2560,1600}.{webp,jpg}
│   ├── axiom-og-1200x630.{webp,jpg}  social / OpenGraph card
│   └── axiom-square-1080.{webp,jpg}  avatar / app tile / post
└── motion/
    ├── axiom-hero-field.html         animated hero background (canvas, no deps)
    └── axiom-pipeline.svg            animated 10-agent pipeline (self-contained SVG)
```

## Stills — what each is for

| Asset | Use |
|---|---|
| **axiom-hero** | Full-bleed hero, page background, OG fallback. Calm sky area at the top holds a headline. |
| **axiom-texture** | Section backgrounds, card fills, callout/quote bands. Wide dark calm in the centre for text. |
| **axiom-pipeline-band** | Thin footer/section divider or a blurred backdrop **only**. The model returned 9 nodes and skewed magenta — when the ten stages must read literally, use `motion/axiom-pipeline.svg` instead. |
| **axiom-og-1200x630** | `og:image` / `twitter:image`. |
| **axiom-square-1080** | Avatar, app tile, social post, favicon source. |

PNG masters are lossless originals. Ship the `.webp` (with `.jpg` fallback) on the site.

## Motion

Both pieces are hand-coded to the design tokens — nothing to host, no dependencies,
they scale crisply and respect `prefers-reduced-motion`.

- **`motion/axiom-pipeline.svg`** — REQ → HLS → HLD → US → TR → LLD → TDD → CODE → SCA → SEC.
  Nodes ignite in sequence on a 10 s loop; the plasma trace flows continuously.
  Embed with `<img src="/assets/axiom-pipeline.svg" width="1600" height="420" alt="AxiomDSF pipeline">`
  or paste inline to theme it with page CSS.
- **`motion/axiom-hero-field.html`** — three drifting plasma blooms + a data conduit
  streaming the agent flow left→right. Copy the `.ax-hero` block and the `<script>` into
  your hero; put content in `.ax-hero__content`.

### Already wired into the Angular app

The web-optimized derivatives are live in `frontend/frontend/src/assets/brand/`:

| Where | Asset |
|---|---|
| Front door hero (`pages/enter.ts`) | `axiom-hero-*.webp` behind a `.plate`, with scroll parallax |
| Agents gallery hero (`pages/agents.ts`) | same hero, plus `axiom-texture-1600.webp` on the mode panel |
| Front door close panel | `axiom-texture-1600.webp` |
| Empty workspace state (`pages/spaces.ts`) | `axiom-texture-1600.webp` |
| Pipeline section (`pages/enter.ts`) | `axiom-pipeline.svg`, animated |
| Social card + touch icon (`index.html`) | `axiom-og-1200x630.jpg`, `axiom-square-1080.webp` |

The hero `<picture>` and the `<link rel=preload>` in `index.html` share one srcset and
`sizes="100vw"` — keep them identical or the browser fetches a second copy it never uses.

`motion/axiom-hero-field.html` is the standalone canvas version, kept as a reference for
non-Angular use; the app instead runs the CSS `ax-field` in `core/ui.ts`.

## Regenerating / extending

`axiom-visual-kit.html` § 04 carries the three prompts that produced the stills (Kling 3 Omni,
text2image, via the OpenArt connector) and a four-shot **image→video** list (V1–V4) ready to run
once a funded video connector is available.

### Connector status at generation time (2026-08-28)

| Connector | State |
|---|---|
| OpenArt | Free plan, 40 credits — spent in full on the 3 stills. Video (≥50 cr) was out of reach. |
| Kling | Free membership, 0 credits. |
| PicX | Not connected — the `pxsk_…` key must be set as the `Authorization: Bearer` credential in the connector's own config; it cannot be supplied through chat. |
