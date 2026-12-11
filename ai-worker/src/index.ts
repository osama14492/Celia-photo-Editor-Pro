export interface Env {
  AI: {
    run(model: string, input: Record<string, unknown>): Promise<unknown>;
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

async function imageResponse(result: unknown): Promise<Response> {
  const data = (result && typeof result === "object" ? result : {}) as {
    image?: unknown;
    result?: { image?: unknown; error?: unknown };
    state?: unknown;
    error?: unknown;
  };
  const state = typeof data.state === "string" ? data.state : "";
  const providerError = typeof data.error === "string" ? data.error :
    (typeof data.result?.error === "string" ? data.result.error : "");
  if (state && state.toLowerCase() !== "completed") {
    console.error("CELIA_AI_PROVIDER_STATE", state, providerError.slice(0, 300));
    return json("AI provider state: " + state + (providerError ? " — " + providerError.slice(0, 240) : ""), 502);
  }

  const output = data.image ?? data.result?.image;
  if (typeof output !== "string" || !output) {
    const keys = Object.keys(data).join(",");
    console.error("CELIA_AI_EMPTY_RESULT", keys, state, providerError.slice(0, 300));
    return json("AI provider returned no image. State: " + (state || "unknown") +
      (providerError ? ". " + providerError.slice(0, 220) : ". Result fields: " + (keys || "none")), 502);
  }

  if (output.startsWith("data:image/")) {
    const match = output.match(/^data:(image\\/(?:png|jpeg|webp));base64,([A-Za-z0-9+/=]+)$/);
    if (!match) return json("AI provider returned an invalid image data URI.", 502);
    const bytes = Uint8Array.from(atob(match[2]), c => c.charCodeAt(0));
    if (bytes.byteLength < 1 || bytes.byteLength > 25 * 1024 * 1024) return json("Processed image size is invalid.", 502);
    return new Response(bytes, { status: 200, headers: {
      "content-type": match[1], "cache-control": "no-store, private", "x-content-type-options": "nosniff",
    }});
  }

  let parsed: URL;
  try { parsed = new URL(output); } catch { return json("AI provider returned an invalid image URL.", 502); }
  if (parsed.protocol !== "https:") return json("Invalid AI result URL.", 502);
  let response: Response;
  try { response = await fetch(parsed.toString(), { redirect: "follow" }); }
  catch (error) {
    const detail = error instanceof Error ? error.message : String(error);
    console.error("CELIA_AI_RESULT_DOWNLOAD_ERROR", detail);
    return json("Could not connect to the generated image host: " + detail.slice(0, 180), 502);
  }
  if (!response.ok) return json("Generated image host returned HTTP " + response.status + ".", 502);
  const outputType = (response.headers.get("content-type") || "").split(";")[0].toLowerCase();
  if (!["image/png", "image/jpeg", "image/webp"].includes(outputType)) {
    return json("AI provider returned an unsupported image format: " + (outputType || "unknown"), 502);
  }
  const bytes = await response.arrayBuffer();
  if (bytes.byteLength < 1 || bytes.byteLength > 25 * 1024 * 1024) return json("Processed image size is invalid.", 502);
  return new Response(bytes, {
    status: 200,
    headers: {
      "content-type": outputType,
      "content-length": String(bytes.byteLength),
      "cache-control": "no-store, private",
      "x-content-type-options": "nosniff",
    },
  });
}

export default {
  async fetch(request: Request, env: Env): Promise<Response> {
    const url = new URL(request.url);

    if (request.method === "GET" && url.pathname === "/health") {
      return Response.json({ service: "CELIA AI", status: "ok", features: ["masked-image-editing"] }, {
        headers: { "cache-control": "no-store" },
      });
    }

    const isEdit = url.pathname === "/edit-image";
    const isRemoveBackground = url.pathname === "/" || url.pathname === "/remove-background";
    if (request.method !== "POST" || (!isEdit && !isRemoveBackground)) {
      return json("Not found", 404);
    }

    const clientKey = request.headers.get("CF-Connecting-IP") || "unknown";
    const rate = await env.CELIA_AI_LIMITER.limit({ key: clientKey });
    if (!rate.success) return json("Too many requests. Please try again in a minute.", 429);

    const contentType = request.headers.get("content-type") || "";
    if (!contentType.toLowerCase().startsWith("multipart/form-data")) {
      return json("Send image data using multipart/form-data.", 415);
    }

    const declaredLength = Number(request.headers.get("content-length") || "0");
    if (declaredLength > MAX_IMAGE_BYTES * 2 + 128 * 1024) {
      return json("Image or selection mask is too large. Maximum upload is 12 MB per file.", 413);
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
      const imageBytes = new Uint8Array(await image.arrayBuffer());
      const imageData = `data:${image.type};base64,${toBase64(imageBytes)}`;

      if (isEdit) {
        const mask = form.get("mask");
        const prompt = form.get("prompt");
        if (!(mask instanceof File)) return json("Selection mask is required.", 400);
        if (mask.type !== "image/png" || mask.size < 1 || mask.size > MAX_IMAGE_BYTES) {
          return json("Selection mask must be a valid PNG under 12 MB.", 415);
        }
        if (typeof prompt !== "string" || !prompt.trim()) return json("Describe what should replace the selected area.", 400);
        if (prompt.length > 1200) return json("Edit description is too long.", 413);

        const maskData = `data:image/png;base64,${toBase64(new Uint8Array(await mask.arrayBuffer()))}`;
        const result = await env.AI.run("black-forest-labs/flux-fill-pro", {
          prompt: prompt.trim(),
          image: imageData,
          mask: maskData,
          steps: 30,
          output_format: "png",
        });
        return await imageResponse(result);
      }

      const result = await env.AI.run("bria/rmbg-3.0", {
        image: toBase64(imageBytes),
        preserve_alpha: true,
      });
      return await imageResponse(result);
    } catch (error) {
      const detail = error instanceof Error ? error.message : String(error);
      console.error("CELIA_AI_PROCESSING_ERROR", detail);
      return json("CELIA AI processing failed: " + detail.slice(0, 300), 502);
    }
  },
};
