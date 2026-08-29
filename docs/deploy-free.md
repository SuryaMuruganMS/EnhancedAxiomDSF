# Deploying AxiomDSF for free (frontend + backend, fully working)

One Docker image **is** the product: the Spring Boot jar with the Angular SPA
baked into its `static/` folder, plus Node and the Claude Code CLI that the
agent runner spawns per stage. `docker compose up` brings that up behind a
Caddy front door doing TLS and HTTP Basic Auth.

Files: [`Dockerfile`](../Dockerfile), [`deploy/`](../deploy).

---

## What is free, and what is not

| Piece | Cost |
| --- | --- |
| The VM (Oracle Cloud **Always Free**) | Free forever. Card required for identity; never charged on Always Free shapes. |
| Docker, Caddy, Let's Encrypt cert | Free. |
| **The AI itself** | **Not free.** Every agent calls Claude through your `ANTHROPIC_API_KEY`. A full 10‑agent run is roughly a few **cents** on `claude-haiku-4-5`, roughly **$1–5** on `claude-sonnet-5` depending on requirement size. |

Set a hard monthly cap in the Anthropic console (**Settings → Limits**) before
you run anything. There is no free way around token cost — the agents literally
call Claude.

> Alternative: `claude login` on the VM to use a Claude Pro/Max subscription
> instead of an API key. Cheaper if you already pay for one, but it puts your
> personal login on an internet‑facing box and unattended 10‑agent runs will
> hit subscription rate limits. An API key with a spend cap is the cleaner
> choice.

---

## Part A — a free VM (Oracle Cloud Always Free)

1. Sign up at **cloud.oracle.com → Start for free**.
2. Console → **Compute → Instances → Create instance**:
   - Image: **Canonical Ubuntu 22.04**
   - Shape: **Ampere (Arm) `VM.Standard.A1.Flex`**, set to **2 OCPU / 12 GB RAM**
     (comfortably inside Always Free)
   - Paste your SSH public key → **Create**
3. Open the instance's VCN → default **security list → Add Ingress Rules**:
   - Source `0.0.0.0/0`, TCP, dest port **80**
   - Source `0.0.0.0/0`, TCP, dest port **443**
   - Leave 22 alone. **Do not open 8080.**
4. Note the instance's **Public IPv4 address**.

Runner‑ups if Oracle won't work for you: GCP `e2-micro` Always Free (1 GB RAM —
too small in practice), AWS/Azure free tiers (12 months only, then billed).
Oracle is the only always‑free box with enough RAM for this.

---

## Part B — prepare the VM

```bash
ssh ubuntu@<public-ip>

sudo apt-get update
sudo apt-get install -y docker.io docker-compose-plugin git
sudo usermod -aG docker $USER && newgrp docker

# Oracle's Ubuntu image also blocks ports in iptables — open 80/443:
sudo iptables -I INPUT 6 -m state --state NEW -p tcp --dport 80  -j ACCEPT
sudo iptables -I INPUT 6 -m state --state NEW -p tcp --dport 443 -j ACCEPT
sudo netfilter-persistent save
```

---

## Part C — deploy

```bash
git clone https://github.com/SuryaMuruganMS/AxiomDSF_aug26.git axiomdsf
cd axiomdsf/deploy
cp .env.example .env

# hash for the Basic Auth gate
docker run --rm caddy:2 caddy hash-password -p 'pick-a-strong-password'

nano .env
```

Fill in `.env`:

- `ANTHROPIC_API_KEY` — from console.anthropic.com
- `BASIC_AUTH_HASH` — the hash printed above
- `SITE_ADDRESS` — **zero‑DNS option:** public IP with dashes for dots, then
  `.sslip.io`. `203.0.113.10` → `203-0-113-10.sslip.io`. sslip.io resolves it
  automatically and Caddy fetches a real Let's Encrypt cert for it.

```bash
docker compose up -d --build      # first build ~5–10 min (Maven + Angular + npm)
docker compose logs -f app        # wait for "Started AxiomDsfApplication"
```

Open `https://<SITE_ADDRESS>/` → Basic Auth prompt → the app.

### Optional: a real name via deSEC

If you have `you.dedyn.io`: deSEC → Domain Management → your domain →
**Record Sets** → add `A`, empty subname, `<public-ip>`, TTL 3600. Then set
`SITE_ADDRESS=you.dedyn.io` and `docker compose up -d` again.

---

## Running the pipeline

Landing page → **Create account** → **Console → Spaces → New space** →
**New run** → paste a requirement (use [`sample-requirement.md`](sample-requirement.md))
→ approve/rework each of the ten stages. Output files land in the `axiom-data`
volume under `workspaces/workspace-<id>_<name>/`.

---

## Operating it

| Task | Command |
| --- | --- |
| Logs | `docker compose logs -f app` |
| Update to latest | `git pull && docker compose up -d --build` |
| Back up all state | `docker run --rm -v axiomdsf_axiom-data:/d -v $PWD:/b alpine tar czf /b/axiom-backup.tgz -C /d .` |
| Stop (data persists) | `docker compose down` |
| Cheaper runs | `AGENT_EXECUTION_MODEL=claude-haiku-4-5-20251001` in `.env` |

---

## Security — read this

The Caddy Basic Auth gate is the **only** thing between the open internet and a
service that runs Claude Code with `bypassPermissions` under your API key, and
that trusts any `X-Axiom-User` header. Keep the password strong. Keep 8080
closed. If this is only ever for you, don't expose 80/443 at all — use
Tailscale:

```bash
curl -fsSL https://tailscale.com/install.sh | sh && sudo tailscale up
```

Then delete the `ports:` block from `caddy` in `docker-compose.yml`, leave
80/443 closed, and reach the app at `http://<tailscale-ip>:8080` from your own
devices only. Free for personal use, nothing exposed publicly.

---

## Fallback: frontend public, backend on your laptop

If you only want a public URL for the marketing pages and will run the backend
locally when *you* want to drive agents:

```bash
cd frontend/frontend && ./node_modules/.bin/ng build --configuration production
```

Drag `dist/axiomdsf-frontend/` onto **Cloudflare Pages** (free, SPA rewrite
automatic) or **Netlify** (add `_redirects` = `/*  /index.html  200`).

Console / Workspaces / Runs will show **"backend unreachable"** for visitors —
their `localhost` isn't your machine. Only the landing page, agents gallery and
sign‑in work for the public. This is a demo of the surface, not the tool.
