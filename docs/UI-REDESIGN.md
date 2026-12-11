# PharmaChain UI redesign (December 2026)

Same logo (indigo shield tile + "PharmaChain / Compliance") and the same indigo-on-midnight
palette; new typography, glass surfaces, floating medicine shapes and a 3D hero.

## What changed

| Area | Change |
|---|---|
| Fonts | Sora (headings), Manrope (body), JetBrains Mono (batch codes, serials, temperatures). Inter removed. |
| Theme tokens | `src/index.css`: darker midnight surfaces (`#060a14`, `#0a0f22`), stronger glass (20 px blur, top highlight), `--font-display`, `--font-mono`. |
| Motion utilities | `.glass`, `.float-1/2/3`, `.marquee`, `.reveal`, `.scroll-drift`, `.scroll-draw`, `.scroll-pop`, `.scroll-progress`, `.bg-lab-grid`. Scroll-driven ones only run where `animation-timeline` is supported (Chrome/Edge); everything is switched off for `prefers-reduced-motion`. |
| Logo | `src/components/brand/Logo.tsx`, used on the landing page, sign-in, sidebar, mobile header and tracking page. New `public/favicon.svg` (the shield). |
| Landing page (new, `/`) | `src/pages/Landing.tsx`: hero with a three.js scene, product ticker from the seed data, five-checkpoint timeline, blister-pack serialisation section, cold-chain graph, numbers strip, call to action. |
| 3D scene | `src/components/landing/PillScene.tsx` (react-three-fiber + drei, already project dependencies): two-tone capsule, amber capsule and three tablets with clear-coat materials; they float, turn, lean towards the mouse and turn further on scroll. Lighting is generated locally (Lightformers) so no HDR file is downloaded. Lazy-loaded in its own chunk. |
| Sign in | `AuthLayout.tsx` + `Login.tsx`: brand panel with glass card and floating capsule, form on the right, clickable demo usernames, link to the public check. Login logic unchanged. |
| App shell | `MainLayout.tsx`: shared Logo (links to `/`), glass sidebar, accessible mobile menu button. |
| Public tracking (`/tracking`) | `PublicTracking.tsx`: glass search bar, result card per backend status (Authentic, Recalled, Failed QC, Expired, Not released, Invalid). API call unchanged. |
| Routing | `/` is now the public landing page; `/dashboard` redirects to `/dashboard/inventory`; unknown paths go to `/`. |
| Build | `vite.config.ts`: `chunkSizeWarningLimit: 1000` because the lazy 3D chunk is ~940 kB. |

## Checks run

- `npm ci`, `npm run lint` (0 problems), `npx tsc --noEmit` (0 errors), `npm run build` (0 warnings).
- Landing, sign-in and tracking pages rendered in headless Chrome and inspected.
