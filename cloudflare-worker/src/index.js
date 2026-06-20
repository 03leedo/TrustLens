const MAX_IMAGE_BYTES = 8 * 1024 * 1024;
const MAX_RESULTS = 30;

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    if (request.method !== "POST" || url.pathname !== "/exact-matches") {
      return json({error: "POST /exact-matches 요청만 지원합니다."}, 404);
    }

    const missingSecret = ["SERPAPI_KEY", "CLOUDINARY_API_KEY", "CLOUDINARY_API_SECRET"]
        .find((name) => !env[name]?.trim());
    if (missingSecret) {
      return json({error: `Worker Secret 미설정: ${missingSecret}`}, 500);
    }

    const contentType = request.headers.get("content-type")?.split(";")[0] ?? "";
    if (!extensionFor(contentType)) {
      return json({error: "JPEG, PNG, WebP 이미지만 지원합니다."}, 415);
    }
    const contentLength = Number(request.headers.get("content-length") ?? 0);
    if (contentLength > MAX_IMAGE_BYTES) {
      return json({error: "이미지는 8MB 이하여야 합니다."}, 413);
    }

    const image = await request.arrayBuffer();
    if (image.byteLength === 0) return json({error: "이미지가 비어 있습니다."}, 400);
    if (image.byteLength > MAX_IMAGE_BYTES) return json({error: "이미지는 8MB 이하여야 합니다."}, 413);

    let publicId = "";
    let responsePayload;
    let responseStatus = 200;
    let cleanupSucceeded = true;

    try {
      const upload = await uploadToCloudinary(image, contentType, env);
      publicId = upload.public_id;
      const lens = await findExactMatches(upload.secure_url, env.SERPAPI_KEY.trim());
      responsePayload = {
        exact_matches: Array.isArray(lens.exact_matches) ? lens.exact_matches.slice(0, MAX_RESULTS) : [],
      };
    } catch (error) {
      console.error("Exact Matches worker failed", error);
      responseStatus = error.status ?? 500;
      responsePayload = {error: error.message ?? "동일 이미지 검색 중 오류가 발생했습니다."};
    } finally {
      if (publicId) {
        cleanupSucceeded = await destroyCloudinaryImage(publicId, env);
      }
    }

    if (!cleanupSucceeded) {
      return json(
          {error: "임시 이미지 삭제에 실패했습니다.", cleanup_public_id: publicId},
          502,
      );
    }
    return json(responsePayload, responseStatus);
  },
};

async function uploadToCloudinary(image, contentType, env) {
  const timestamp = Math.floor(Date.now() / 1000).toString();
  const signature = await sha1Hex(`timestamp=${timestamp}${env.CLOUDINARY_API_SECRET.trim()}`);
  const form = new FormData();
  form.append("file", new Blob([image], {type: contentType}), `lens.${extensionFor(contentType)}`);
  form.append("api_key", env.CLOUDINARY_API_KEY.trim());
  form.append("timestamp", timestamp);
  form.append("signature", signature);

  const response = await fetch(
      `https://api.cloudinary.com/v1_1/${env.CLOUDINARY_CLOUD_NAME}/image/upload`,
      {method: "POST", body: form},
  );
  const payload = await response.json();
  if (!response.ok || !payload.secure_url || !payload.public_id) {
    throw httpError(
        `Cloudinary 업로드 실패: ${payload.error?.message ?? `HTTP ${response.status}`}`,
        502,
    );
  }
  return payload;
}

async function findExactMatches(imageUrl, apiKey) {
  const endpoint = new URL("https://serpapi.com/search.json");
  endpoint.search = new URLSearchParams({
    engine: "google_lens",
    type: "exact_matches",
    url: imageUrl,
    api_key: apiKey,
  }).toString();
  const response = await fetch(endpoint, {headers: {accept: "application/json"}});
  const payload = await response.json();
  if (
    response.ok &&
    typeof payload.error === "string" &&
    payload.error.includes("hasn't returned any results")
  ) {
    return {exact_matches: []};
  }
  if (!response.ok || payload.error) {
    throw httpError(
        `Google Lens Exact Matches 실패: ${payload.error ?? `HTTP ${response.status}`}`,
        502,
    );
  }
  return payload;
}

async function destroyCloudinaryImage(publicId, env) {
  try {
    const timestamp = Math.floor(Date.now() / 1000).toString();
    const signature = await sha1Hex(
        `public_id=${publicId}&timestamp=${timestamp}${env.CLOUDINARY_API_SECRET.trim()}`,
    );
    const form = new URLSearchParams({
      public_id: publicId,
      timestamp,
      api_key: env.CLOUDINARY_API_KEY.trim(),
      signature,
    });
    const response = await fetch(
        `https://api.cloudinary.com/v1_1/${env.CLOUDINARY_CLOUD_NAME}/image/destroy`,
        {method: "POST", body: form},
    );
    const payload = await response.json();
    if (!response.ok || !["ok", "not found"].includes(payload.result)) {
      console.error("Cloudinary cleanup rejected", payload);
      return false;
    }
    return true;
  } catch (error) {
    console.error("Cloudinary cleanup failed", error);
    return false;
  }
}

async function sha1Hex(value) {
  const bytes = new TextEncoder().encode(value);
  const digest = await crypto.subtle.digest("SHA-1", bytes);
  return [...new Uint8Array(digest)].map((byte) => byte.toString(16).padStart(2, "0")).join("");
}

function extensionFor(contentType) {
  return {
    "image/jpeg": "jpg",
    "image/png": "png",
    "image/webp": "webp",
  }[contentType];
}

function httpError(message, status) {
  const error = new Error(message);
  error.status = status;
  return error;
}

function json(payload, status = 200) {
  return Response.json(payload, {
    status,
    headers: {"cache-control": "no-store"},
  });
}

export {destroyCloudinaryImage, extensionFor, sha1Hex};
