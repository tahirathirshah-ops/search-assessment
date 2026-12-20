const GENERIC_ERROR = "Unable to load products. Please try again.";

export async function searchProducts({ q, category, page, size, signal }) {
  const params = new URLSearchParams();
  if (q && q.trim().length > 0) {
    params.set("q", q);
  }
  if (category) {
    params.set("category", category);
  }
  params.set("page", String(page));
  params.set("size", String(size));

  let response;
  try {
    response = await fetch(`/api/products/search?${params.toString()}`, { signal });
  } catch (err) {
    if (err.name === "AbortError") {
      throw err;
    }
    throw new Error(GENERIC_ERROR);
  }

  if (response.status === 400) {
    let message = "Invalid search parameters.";
    try {
      const body = await response.json();
      if (body && typeof body.error === "string" && body.error.trim().length > 0) {
        message = body.error;
      }
    } catch {
      // Keep fallback message when error body is not valid JSON.
    }
    throw new Error(message);
  }

  if (!response.ok) {
    throw new Error(GENERIC_ERROR);
  }

  try {
    return await response.json();
  } catch {
    throw new Error(GENERIC_ERROR);
  }
}
