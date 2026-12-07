# greenlight-worker

Cloudflare Worker that files a GitHub issue for a Greenlight verdict. The Android app POSTs
`{asset, verdict, title, body, labels?}` to `/v1/github/issues`; the Worker validates it (zod),
adds the secret `GITHUB_TOKEN` and creates the issue in `GITHUB_REPO`. Also `GET /health`.

## Run locally with the fake GitHub API (no network, no real token)
    npm install
    python3 -I ../tools/fake-github/server.py 8789 /tmp/fake-github-issues.json &
    cp .dev.vars.example .dev.vars      # fake token + GITHUB_API=http://127.0.0.1:8789
    npx wrangler dev --port 8788 --local
    curl -X POST localhost:8788/v1/github/issues -H 'content-type: application/json' \
      -d '{"asset":"a","verdict":"Greenlit","title":"t","body":"b"}'
Alternative to `.dev.vars`: `wrangler dev --var GITHUB_API:http://127.0.0.1:8789`.
Typecheck: `npx tsc --noEmit`.

## Deploy
NOT done. No `wrangler login`, no deploy, no real token has been used.

## Before any deploy (not done)
The route has no caller auth yet. Before a real deploy add a shared secret header checked in constant time, a per-client rate limit, and use a fine-grained token limited to issues:write on the one repo.
