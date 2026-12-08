import { z } from "zod";
import type { Env } from "./github";

// What the headset sends: GLB metadata, the part (node) names, measurements and an optional render.
const Body = z.object({
  asset: z.string().min(1).max(200),
  sha256: z.string().regex(/^[0-9a-f]{64}$/),
  metadata: z.object({
    generator: z.string().nullable().optional(),
    copyright: z.string().nullable().optional(),
    licence: z.string().nullable().optional(),
    triangleCount: z.number().int().nonnegative(),
    meshCount: z.number().int().nonnegative(),
    nodeCount: z.number().int().nonnegative(),
  }),
  parts: z.array(z.string().min(1).max(200)).min(1).max(500),
  measurements: z.array(z.object({ label: z.string().max(200), metres: z.number() })).max(50).default([]),
  // World-space axis-aligned box per part, metres.
  bounds: z
    .array(z.object({ part: z.string().min(1).max(200), min: z.array(z.number()).length(3), max: z.array(z.number()).length(3) }))
    .max(500)
    .default([]),
  // Optional PNG render, base64, no data: prefix.
  render: z.string().max(4_000_000).optional(),
});

// What Claude must return (also sent as the json_schema output format).
const Reply = z.object({
  defects: z
    .array(
      z.object({
        part: z.string().min(1).max(200),
        issue: z.string().min(1).max(500),
        severity: z.enum(["low", "medium", "high"]),
      }),
    )
    .max(20),
  scale: z.string().min(1).max(300),
  licence: z.string().min(1).max(300),
});

const REPLY_SCHEMA = {
  type: "object",
  additionalProperties: false,
  required: ["defects", "scale", "licence"],
  properties: {
    defects: {
      type: "array",
      items: {
        type: "object",
        additionalProperties: false,
        required: ["part", "issue", "severity"],
        properties: {
          part: { type: "string" },
          issue: { type: "string" },
          severity: { type: "string", enum: ["low", "medium", "high"] },
        },
      },
    },
    scale: { type: "string", description: "One line: is the real-world scale plausible, with the numbers used." },
    licence: { type: "string", description: "One line: the licence found in the asset metadata, or 'none found'." },
  },
} as const;

const SYSTEM =
  "You review 3D assets (glTF) for a VR design review. Report only defects you can tie to a named part " +
  "from the given part list, using the measurements, part bounds and metadata given. Never invent parts. " +
  "Bounds are world-space axis-aligned boxes in metres (y up). Separate solid parts whose boxes overlap may clash; " +
  "a part fully inside a hollow outer shell is normal. " +
  "If nothing is wrong, return an empty defects list. Keep each issue to one sentence.";

const json = (data: unknown, status: number): Response =>
  new Response(JSON.stringify(data), { status, headers: { "content-type": "application/json" } });

export async function handleReview(req: Request, env: Env): Promise<Response> {
  let raw: unknown;
  try {
    raw = await req.json();
  } catch {
    return json({ error: "invalid JSON", issues: [] }, 400);
  }
  const parsed = Body.safeParse(raw);
  if (!parsed.success) return json({ error: "invalid body", issues: parsed.error.issues }, 400);
  if (!env.ANTHROPIC_API_KEY) return json({ error: "no key" }, 500);

  const b = parsed.data;
  const facts = JSON.stringify({
    asset: b.asset,
    metadata: b.metadata,
    parts: b.parts,
    measurements: b.measurements,
    bounds: b.bounds,
  });
  const content: unknown[] = [];
  if (b.render) content.push({ type: "image", source: { type: "base64", media_type: "image/png", data: b.render } });
  content.push({ type: "text", text: `Asset facts (JSON):\n${facts}\n\nReview this asset.` });

  let up: Response;
  try {
    up = await fetch(`${env.ANTHROPIC_API}/v1/messages`, {
      method: "POST",
      headers: {
        "x-api-key": env.ANTHROPIC_API_KEY,
        "anthropic-version": "2023-06-01",
        "content-type": "application/json",
      },
      body: JSON.stringify({
        model: "claude-opus-5-5",
        max_tokens: 2048,
        system: SYSTEM,
        output_config: { effort: "low", format: { type: "json_schema", schema: REPLY_SCHEMA } },
        messages: [{ role: "user", content }],
      }),
    });
  } catch {
    return json({ error: "upstream unreachable" }, 502);
  }
  if (!up.ok) return json({ error: "upstream", status: up.status }, 502);

  const msg = (await up.json()) as {
    model?: string;
    stop_reason?: string;
    usage?: { input_tokens?: number; output_tokens?: number };
    content?: { type: string; text?: string }[];
  };
  if (msg.stop_reason === "refusal") return json({ error: "refused" }, 502);
  const text = msg.content?.find((c) => c.type === "text")?.text;
  let out: unknown;
  try {
    out = JSON.parse(text ?? "");
  } catch {
    return json({ error: "model reply not JSON" }, 502);
  }
  // One log line per review (model id, tokens, reply; no headers) so live runs leave evidence.
  console.log("REVIEW_REPLY " + JSON.stringify({ asset: b.asset, model: msg.model, usage: msg.usage, reply: out }));
  const reply = Reply.safeParse(out);
  if (!reply.success) return json({ error: "model reply invalid", issues: reply.error.issues }, 502);

  // Findings pass through even when the part is unknown; the app shows them as proposed and only kept ones export.
  const known = new Set(b.parts);
  return json(
    {
      model: msg.model ?? "claude-opus-5-5",
      aiGenerated: true,
      defects: reply.data.defects.map((d) => ({ ...d, partKnown: known.has(d.part) })),
      scale: reply.data.scale,
      licence: reply.data.licence,
    },
    200,
  );
}
