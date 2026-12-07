import { handleGithubIssue, type Env } from "./github";

export default {
  async fetch(req: Request, env: Env): Promise<Response> {
    const { pathname } = new URL(req.url);
    if (req.method === "POST" && pathname === "/v1/github/issues") return handleGithubIssue(req, env);
    if (req.method === "GET" && pathname === "/health") return new Response("ok", { status: 200 });
    return new Response("not found", { status: 404 });
  },
};
