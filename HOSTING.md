# Hosting AxiomDSF

Two things have to be settled before any DNS is worth configuring.

---

## 1. `axiom.com` is not available to you

It is a live, registered domain belonging to someone else:

```
axiom.com.  NS  wells.ns.cloudflare.com.
axiom.com.  NS  vera.ns.cloudflare.com.
axiom.com.  A   104.21.50.124 / 172.67.163.45
```

deSEC let you **add** the name because adding a domain only creates a zone in
your account — it does not check ownership. But step 1 of those setup
instructions ("forward this to where you bought the domain") requires changing
the nameservers at the registrar, and only the registrant can do that. Until
that happens the zone you just made is inert: nothing on the internet will ever
ask deSEC about `axiom.com`.

Delete it from deSEC and use one of these instead:

| Option | Cost | Notes |
|---|---|---|
| **`<you>.dedyn.io`** | free | deSEC gives these out; you already have the account. Fastest path, works today. |
| Register a domain you own | ~$10-15/yr | `axiomdsf.dev`, `axiom-dsf.io`, etc. Then delegate it to deSEC as instructed. |

---

## 2. deSEC does not host websites

deSEC is an authoritative **DNS** provider — nameservers and DNSSEC, nothing
else. It answers "what IP is this name", it never serves a file. You still need
somewhere for the site itself to live, and DNS points at that.

---

## 3. What can actually be hosted

### The frontend — yes

The Angular app is a static bundle. Every API call uses a relative path and
`<base href="/">`, so it drops onto any static host unchanged. Without a
backend the landing page, the routed scene, the agents gallery and the sign-in
all work completely; the console renders and reports "backend unreachable",
which is true.

### The backend — no, not publicly

Do not put the Spring service on the open internet. Three reasons, all in the
current config:

- `permission-mode: bypassPermissions` — the service spawns the Claude Code CLI
  as a child process with permission checks off. Anyone who can reach the API
  can make your machine run arbitrary Claude Code against its own filesystem.
- The sign-in added to the landing page is **device-local**. The API itself
  still trusts whatever `X-Axiom-User` header it receives, so the lock on the
  front door is not on the API.
- SQLite in WAL mode with pool size 1 is a single-writer local database.

Run the backend on `localhost` and keep it there. If it ever has to be reachable,
it needs a real identity provider, a token the server validates *before* it
trusts the header, and the agent runner sandboxed away from the host filesystem.

---

## 4. Deploying the frontend

Build once:

```bash
cd frontend/frontend && ./node_modules/.bin/ng build --configuration production
```

Output is `frontend/frontend/dist/axiomdsf-frontend/`. Upload that folder.

**The host must rewrite unknown paths to `index.html`.** Angular owns
`/agents`, `/workspaces/1` and the rest; without the rewrite those 404 on a
hard refresh.

| Host | Free tier | SPA rewrite |
|---|---|---|
| **Cloudflare Pages** | yes | automatic |
| **Netlify** | yes | add `_redirects` with `/*  /index.html  200` |
| **GitHub Pages** | yes | copy `index.html` to `404.html` |

---

## 5. deSEC records, once you have a host

In **Domain Management → your domain → Record Sets**, add:

### Cloudflare Pages / Netlify (host gives you a hostname)

| Type | Subname | Content | TTL |
|---|---|---|---|
| `CNAME` | `www` | `your-project.pages.dev.` | 3600 |
| `ALIAS` | *(empty)* | `your-project.pages.dev.` | 3600 |

Use `ALIAS` at the apex, not `CNAME` — a CNAME at the zone apex is invalid
alongside the SOA and NS records, and deSEC will reject it. deSEC resolves
`ALIAS` server-side, so the apex still works.

### A host that gives you an IP

| Type | Subname | Content | TTL |
|---|---|---|---|
| `A` | *(empty)* | `203.0.113.10` | 3600 |
| `AAAA` | *(empty)* | `2001:db8::10` | 3600 |
| `CNAME` | `www` | `yourdomain.example.` | 3600 |

The `NS` record set already in your zone is correct — leave it alone.

### Then finish the deSEC setup

1. At your **registrar**, set the nameservers to `ns1.desec.io` and `ns2.desec.org`.
2. At your **registrar**, add the DS record deSEC showed you:
   `21302  13  2  b818afae…` — this is what turns DNSSEC on. It goes to the
   registrar, never into the deSEC zone.
3. Propagation is up to ~24h, usually far less. Check with
   [DNSSEC Analyzer](https://dnssec-analyzer.verisignlabs.com/).

> The DS digest and DNSKEY in your screenshots belong to the `axiom.com` zone
> you created. If you delete that zone and add a different domain, deSEC
> generates a **new** key — use the new values, not these.

---

## 6. Verifying

```bash
dig +short NS yourdomain.example
dig +short A  yourdomain.example
dig +short DS yourdomain.example @8.8.8.8
```

The first should show the deSEC nameservers, the second your host, the third
your DS record once the registrar has published it.
