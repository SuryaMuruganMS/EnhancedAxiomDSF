# Deploy the whole app at axiomdsf.com

## The two hard facts

**1. Free and `.com` cannot both be true.** A `.com` is ~$10/year at every
registrar — there is no legitimate free one. `axiomdsf.com` is currently
unregistered, so it's available. That ~$10/year is the *only* cost in this whole
plan; everything else is free.

**2. The backend cannot go on a normal free host.** It launches the Claude Code
CLI as a child process, which needs the `claude` binary installed *and logged
in*. Free container hosts (Render, Railway, Vercel, Cloud Run) won't give you
that, and each agent run also spends your Claude quota. The app was built to run
on your machine.

## So: run it on your machine, tunnel it to the domain

Your backend already serves the built frontend at `http://localhost:8080` — SPA
and API on the **same origin**, so there is no CORS problem. Expose that one
port with **Cloudflare Tunnel** (free) and `https://axiomdsf.com` forwards
straight to it. The entire app works — Console, Workspaces, Runs, agents, all of
it.

```
  browser ──https──> axiomdsf.com (Cloudflare edge)
                          │  Cloudflare Access: only emails you approve get past here
                          ▼
                   Cloudflare Tunnel  ──> your PC : localhost:8080  ──> Spring + SPA + Claude CLI
```

**Trade-offs, stated plainly:**

- Your PC must be **on and awake** for the site to be up. When it sleeps, the
  site is down.
- The API has no real auth and runs agents with `permission-mode:
  bypassPermissions`. Anyone who can reach it can make your machine run Claude
  Code against its own disk. **You must gate the tunnel** with Cloudflare Access
  (free, up to 50 users) so only email addresses you list can even load the
  page. Step 4 does this — don't skip it.
- Every agent run a visitor triggers spends *your* Claude subscription.

If you outgrow this (always-on, untrusted public), the answer is a small VPS
(~$5/mo) with the CLI logged in there and the security work done first — see the
end of `HOSTING.md`. Not free, not today.

---

## The plan

| Step | What | Cost |
|---|---|---|
| 1 | Register `axiomdsf.com` and put it on Cloudflare | ~$10/yr |
| 2 | Install `cloudflared`, create a named tunnel | free |
| 3 | Route `axiomdsf.com` → `localhost:8080`, run the tunnel | free |
| 4 | Put Cloudflare Access (login gate) in front | free |
| 5 | Build the frontend into the backend, run the backend | free |

---

## Step 1 — get the domain onto Cloudflare

1. **Create a free Cloudflare account:** <https://dash.cloudflare.com/sign-up>.
   Verify the email.

2. **Register the domain.** In the dashboard sidebar → **Domain Registration** →
   **Register Domains** → search `axiomdsf`.
   - If it shows `axiomdsf.com` as available (~$10.44), add to cart, pay with a
     card. Cloudflare sells at cost — no renewal markup, WHOIS privacy included.
     When it finishes, the domain is already on Cloudflare. **Done.**
   - If Cloudflare registration isn't offered in your country, register
     `axiomdsf.com` at **Porkbun** (<https://porkbun.com>, ~$9–11) instead, then:
     - Back in Cloudflare: **Add a site** → `axiomdsf.com` → pick the **Free**
       plan.
     - Cloudflare shows you two nameservers like `xxx.ns.cloudflare.com`.
     - In Porkbun → your domain → **Authoritative Nameservers** → replace both
       with the Cloudflare pair → save.

3. **Wait for "Active".** Cloudflare emails you when the domain's status flips to
   **Active** in the dashboard (minutes to a few hours). Once it says Active,
   Step 1 is complete — tell me and I'll give you Step 2.

> Don't add any DNS records yet. The tunnel creates its own in Step 3.
