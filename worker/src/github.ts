import { z } from "zod";

export interface Env {
  GITHUB_API: string;
  GITHUB_REPO: string;
  GITHUB_TOKEN?: string;
  ANTHROPIC_API: string;
  ANTHROPIC_API_KEY?: string;
}

const Body = z.object({
  asset: z.string().min(1).max(200),
  verdict: z.enum(["Greenlit", "Changes requested", "Rejected"]),
  title: z.string().min(1).max(256),
  body: z.string().min(1).max(60000),
  // Labels are derived here from the verdict; client labels are ignored (no free-text labels with our token).
  labels: z.array(z.string()).max(10).optional(),
});

const json = (data: unknown, status: number): Response =>
  new Response(JSON.stringify(data), {
    status,
    headers: { "content-type": "application/json" },
  });

export async function handleGithubIssue(req: Request, env: Env): Promise<Response> {
  let raw: unknown;
  try {
    raw = await req.json();
  } catch {
    return json({ error: "invalid JSON", issues: [] }, 400);
  }
  const parsed = Body.safeParse(raw);
  if (!parsed.success) {
    return json({ error: "invalid body", issues: parsed.error.issues }, 400);
  }
  if (!env.GITHUB_TOKEN) return json({ error: "no token" }, 500);

  const { title, body, verdict } = parsed.data;
  const labels = ["review", verdict === "Greenlit" ? "greenlit" : "needs-work"];
  let up: Response;
  try {
    up = await fetch(`${env.GITHUB_API}/repos/${env.GITHUB_REPO}/issues`, {
      method: "POST",
      headers: {
        Authorization: `Bearer ${env.GITHUB_TOKEN}`,
        Accept: "application/vnd.github+json",
        "User-Agent": "greenlight-worker",
        "X-GitHub-Api-Version": "2022-11-28",
        "Content-Type": "application/json",
      },
      body: JSON.stringify({ title, body, labels }),
    });
  } catch {
    return json({ error: "upstream unreachable", status: 0 }, 502);
  }
  if (!up.ok) return json({ error: "upstream error", status: up.status }, 502);
  const d = (await up.json()) as { number: number; html_url: string; url: string };
  return json({ number: d.number, html_url: d.html_url, url: d.url }, 201);
}
