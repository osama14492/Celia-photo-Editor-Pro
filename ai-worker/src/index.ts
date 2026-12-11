export interface Env {
  AI: {
    run(model: string, input: { image: string; preserve_alpha?: boolean }): Promise<unknown>;
  };
  CELIA_AI_LIMITER: {
    limit(options: { key: string }): Promise<{ success: boolean }>;
  };
}

const MAX_IMAGE_BYTES = 12 * 1024 * 1024;
const ALLOWED_TYPES = new Set(["image/jpeg", "image/png", "image/webp"]);

function json(message: string, status: number): Response {
  return new Response(JSON.stringify({ error: message }), {
    status,
    headers: { "content-type": "application/json; charset=utf-8", "cache-control": "no-store" },
  });
}

function toBase64(bytes: Uint8Array): string {
  let binary = "";
  const chunkSize = 0x8000;
  for (let i = 0; i < bytes.length; i += chunkSize) {
    binary += String.fromCharCode(...bytes.subarray(i, i + chunkSize));
  }
  return btoa(binary);
}

export default {
  async fetch(request: Request, env: Env): Promise<Response> {
    const url = new URL(request.url);

    if (request.method === "GET" && url.pathname === "/health") {
      return Response.json({ service: "CELIA AI", status: "ok" }, {
        headers: { "cache-control": "no-store" },
      });
    }

    if (request.method !== "POST" || (url.pathname !== "/" && url.pathname !== "/remove-background")) {
      return json("Not found", 404);
    }

    const clientKey = request.headers.get("CF-Connecting-IP") || "unknown";
    const rate = await env.CELIA_AI_LIMITER.limit({ key: clientKey });
    if (!rate.success) return json("Too many requests. Please try again in a minute.", 429);

    const contentType = request.headers.get("content-type") || "";
    if (!contentType.toLowerCase().startsWith("multipart/form-data")) {
      return json("Send an image using multipart/form-data field 'image'.", 415);
    }

    const declaredLength = Number(request.headers.get("content-length") || "0");
    if (declaredLength > MAX_IMAGE_BYTES + 64 * 1024) {
      return json("Image is too large. Maximum size is 12 MB.", 413);
    }

    let form: FormData;
    try {
      form = await request.formData();
    } catch {
      return json("Invalid multipart image upload.", 400);
    }

    const image = form.get("image");
    if (!(image instanceof File)) return json("Image field is required.", 400);
    if (!ALLOWED_TYPES.has(image.type)) return json("Use a JPG, PNG, or WEBP image.", 415);
    if (image.size < 1 || image.size > MAX_IMAGE_BYTES) {
      return json("Image is empty or exceeds the 12 MB limit.", 413);
    }

    try {
      const encoded = toBase64(new Uint8Array(await image.arrayBuffer()));
      const result = await env.AI.run("bria/rmbg-3.0", {
        image: encoded,
        preserve_alpha: true,
      }) as { image?: string; result?: { image?: string } };

      const outputUrl = result?.image || result?.result?.image;
      if (!outputUrl || typeof outputUrl !== "string") {
        return json("AI provider returned no processed image.", 502);
      }

      const parsed = new URL(outputUrl);
      if (parsed.protocol !== "https:") return json("Invalid AI result URL.", 502);

      const output = await fetch(parsed.toString(), { redirect: "follow" });
      if (!output.ok) return json("Could not retrieve the processed image.", 502);

      const outputType = (output.headers.get("content-type") || "").split(";")[0].toLowerCase();
      if (outputType !== "image/png" && outputType !== "image/jpeg" && outputType !== "image/webp") {
        return json("AI provider returned an unsupported image format.", 502);
      }

      const bytes = await output.arrayBuffer();
      if (bytes.byteLength < 1 || bytes.byteLength > 25 * 1024 * 1024) {
        return json("Processed image size is invalid.", 502);
      }

      return new Response(bytes, {
        status: 200,
        headers: {
          "content-type": outputType,
          "content-length": String(bytes.byteLength),
          "cache-control": "no-store, private",
          "x-content-type-options": "nosniff",
        },
      });
    } catch (error) {
      const detail = error instanceof Error ? error.message : String(error);
      console.error("CELIA_AI_PROCESSING_ERROR", detail);
      return json("CELIA AI processing failed: " + detail.slice(0, 300), 502);
    }
  },
};
