# Hosting the frontend on a deSEC (dedyn.io) domain

## Short answer to "will it fully work?"

**No — not for anyone but you, and only after config changes.**

The site has two halves:

| Part | Works when frontend is public + backend is local? |
|---|---|
| Landing page, scroll scene, agents gallery, sign-in / sign-up | **Yes, for everyone.** These are static or run entirely in the browser. |
| Console, Workspaces, Runs, DevOps (anything with live data) | **No.** These call the backend. |

Why the data pages break:

1. **Relative API paths.** Every service calls `/api/health`, `/workflow`,
   `/workspace`. Served from `https://you.dedyn.io`, `/api/health` resolves to
   `https://you.dedyn.io/api/health` — which hits the *static host*, not your
   machine. Result: 404, and the console shows "backend unreachable" for every
   visitor including you.

2. **If you hard-code the API base to `http://localhost:8080`:**
   - Mixed content is *not* a problem — browsers exempt `localhost` from
     HTTP-on-HTTPS blocking.
   - **CORS blocks it.** `WebConfig` only allows origins `http://localhost:4200`
     and `http://localhost:8080`. A request from `https://you.dedyn.io` is
     refused before it reaches a controller.
   - Even after you add that origin: **`localhost` is the visitor's own
     computer.** It only works for you, on the machine running the backend.
     Every other visitor's `localhost:8080` has nothing on it.

So: publish the frontend and you get a **public demo of the marketing surface**
plus a console that only functions for you, locally, and is dead for everyone
else.

### What actually gives you the whole app working

The backend already serves the frontend bundle from
`resource/src/main/resources/static/` (it was deployed there). Run the backend
and open **`http://localhost:8080`** — full app, no CORS, no hosting, nothing to
configure. That is the real "everything works" path.

Public hosting is only worth doing if you want a shareable URL for the landing
pages. The rest of this doc is that path.

---

## Step 1 — build the bundle

```bash
cd frontend/frontend
./node_modules/.bin/ng build --configuration production
```

Output: `frontend/frontend/dist/axiomdsf-frontend/`. That folder is what you
upload.

Add one file so deep links don't 404 on refresh — create
`frontend/frontend/dist/axiomdsf-frontend/_redirects` containing exactly:

```
/*    /index.html    200
```

(Netlify and Cloudflare Pages both read this. It tells the host "serve
index.html for any path that isn't a real file" — Angular's router takes it
from there.)

---

## Step 2 — put it on a static host

Pick one. All free, no credit card, no Git required.

### Option A — Cloudflare Pages (recommended)

1. Sign in at <https://dash.cloudflare.com> → **Workers & Pages** → **Create** →
   **Pages** → **Upload assets**.
2. Name the project (e.g. `axiomdsf`), drag the **`dist/axiomdsf-frontend`**
   folder in, **Deploy**.
3. You now have `https://axiomdsf.pages.dev`. Check it loads.

### Option B — Netlify

1. Go to <https://app.netlify.com/drop>.
2. Drag the **`dist/axiomdsf-frontend`** folder onto the page.
3. You get `https://random-name.netlify.app`. Rename it under
   **Site configuration → Change site name** if you want.

Either host serves HTTPS with a valid certificate automatically.

---

## Step 3 — create the deSEC domain

From the screen you're on:

1. Enter your email, choose **"Register a new domain under dedyn.io (dynDNS)"**.
2. Tick **"I am OK with these limitations."** — they don't affect you:
   - *"Cannot change NS records / external delegation not supported"* — you're
     not delegating anywhere. You'll use deSEC's own DNS to add records pointing
     at Cloudflare/Netlify.
   - *"Update your IP regularly"* — only applies if you point `A` records at a
     home IP. You'll use `CNAME` to a hostname instead, so this never applies.
   - *"Certain IPs blocked in A/AAAA"* — irrelevant for the same reason.
3. Pick a name — you'll get `yourname.dedyn.io`. **Create Account**, confirm via
   the email link, set a password, log in.

---

## Step 4 — point the domain at the host

You'll use a **subdomain** (`app.yourname.dedyn.io`) because `yourname.dedyn.io`
itself is a zone apex and can't hold a plain `CNAME`.

In deSEC → **Domain Management** → `yourname.dedyn.io` → **Record Sets** → the
**`+`** button:

| Type | Subname | Record content | TTL |
|---|---|---|---|
| `CNAME` | `app` | `axiomdsf.pages.dev.` *(or your `*.netlify.app`, with the trailing dot)* | `3600` |

Optional — make the bare `yourname.dedyn.io` work too. deSEC supports `ALIAS`
(a CNAME-like record that's legal at the apex because deSEC resolves it
server-side):

| Type | Subname | Record content | TTL |
|---|---|---|---|
| `ALIAS` | *(leave empty)* | `axiomdsf.pages.dev.` | `3600` |

Save. Do **not** touch the existing `NS` / `SOA` sets.

---

## Step 5 — attach the domain at the host

**Cloudflare Pages:** project → **Custom domains** → **Set up a custom domain**
→ enter `app.yourname.dedyn.io` → **Continue** → **Activate domain**. It reads
the `CNAME` you just made and issues a certificate (a few minutes).

**Netlify:** site → **Domain management** → **Add a domain** →
`app.yourname.dedyn.io` → **Verify** → **Add domain**. Netlify provisions a
Let's Encrypt cert automatically once DNS resolves.

---

## Step 6 — check

```bash
dig +short CNAME app.yourname.dedyn.io      # -> axiomdsf.pages.dev.
curl -sI https://app.yourname.dedyn.io | head -1   # -> HTTP/2 200
```

Then open `https://app.yourname.dedyn.io`:

- Landing, scroll scene, `/agents`, sign-up/sign-in — all work.
- `/console` renders and says "no backend" — expected. It's live only on your
  machine at `http://localhost:8080`.

---

## Step 7 (optional) — DNSSEC

deSEC signs the zone itself for `dedyn.io` domains — the DS record is already
lodged with the `.io` registry. Nothing to do. The "Enable DNSSEC" step in the
setup instructions only applies to domains you delegate from an outside
registrar, which a `dedyn.io` domain is not.

---

## If you later want the console working for other people

That means exposing the backend, which is currently unsafe to do (it runs the
Claude Code CLI with `permission-mode: bypassPermissions` and trusts the
`X-Axiom-User` header without checking it). Before it can face the internet it
needs, at minimum:

- an identity provider and a server that validates a real token *before* it
  honours the user header,
- the agent runner sandboxed off the host filesystem,
- CORS opened to the public frontend origin and `allowCredentials` reviewed,
- a database that isn't single-writer local SQLite.

That's a project, not a settings change. Until then: backend stays on
`localhost`, and the public URL is the marketing surface only.
