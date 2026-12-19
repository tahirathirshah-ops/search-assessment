import { useEffect, useRef, useState } from "react";
import { searchProducts } from "./api.js";
import { formatPriceCents } from "./format.js";

const PAGE_SIZE = 20;
const MAX_PAGE = 1000;
const DEBOUNCE_MS = 300;
const MAX_QUERY_LENGTH = 80;
const CATEGORIES = ["TOOLS", "OFFICE", "ELECTRONICS"];

export default function App() {
  const [queryInput, setQueryInput] = useState("");
  const [search, setSearch] = useState({ q: "", category: "", page: 0 });
  const [result, setResult] = useState(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");

  const requestIdRef = useRef(0);

  // Update debounced q and reset page to 0 in a single state update so typing
  // on a later page never fires an extra request for the old query on page 0.
  useEffect(() => {
    if (queryInput === search.q) {
      return undefined;
    }

    const timer = setTimeout(() => {
      setSearch((prev) => (prev.q === queryInput ? prev : { ...prev, q: queryInput, page: 0 }));
    }, DEBOUNCE_MS);

    return () => clearTimeout(timer);
  }, [queryInput, search.q]);

  useEffect(() => {
    const requestId = ++requestIdRef.current;
    const controller = new AbortController();

    setLoading(true);
    setError("");

    searchProducts({
      q: search.q,
      category: search.category,
      page: search.page,
      size: PAGE_SIZE,
      signal: controller.signal,
    })
      .then((data) => {
        if (requestId !== requestIdRef.current) {
          return;
        }
        setResult(data);
      })
      .catch((err) => {
        if (err.name === "AbortError" || requestId !== requestIdRef.current) {
          return;
        }
        setError(err.message);
        setResult(null);
      })
      .finally(() => {
        if (requestId !== requestIdRef.current) {
          return;
        }
        setLoading(false);
      });

    return () => controller.abort();
  }, [search.q, search.category, search.page]);

  function handleCategoryChange(event) {
    setSearch({ q: queryInput, category: event.target.value, page: 0 });
  }

  function handlePrevious() {
    setSearch((prev) => ({ ...prev, page: Math.max(0, prev.page - 1) }));
  }

  function handleNext() {
    if (!result || result.totalPages === 0) {
      return;
    }
    setSearch((prev) => ({
      ...prev,
      page: Math.min(MAX_PAGE, result.totalPages - 1, prev.page + 1),
    }));
  }

  const total = result?.total ?? 0;
  const totalPages = result?.totalPages ?? 0;
  const items = result?.items ?? [];
  const currentPageLabel = totalPages === 0 ? 0 : search.page + 1;
  const isFirstPage = search.page <= 0;
  const isLastPage = !result || totalPages === 0 || search.page + 1 >= totalPages || search.page >= MAX_PAGE;

  let statusMessage = "";
  if (loading) {
    statusMessage = "Loading products...";
  } else if (error) {
    statusMessage = "Search failed.";
  } else if (result) {
    statusMessage = `${total.toLocaleString("en-US")} ${total === 1 ? "product" : "products"} found`;
  }

  return (
    <main className="container py-4">
      <header className="mb-4">
        <h1 className="h3 mb-1">SearchHub Catalog</h1>
        <p className="text-body-secondary mb-0">
          Search active products by name prefix and category.
        </p>
      </header>

      <section aria-label="Search filters" className="row g-3 mb-3">
        <div className="col-12 col-md-8">
          <label htmlFor="search-q" className="form-label">
            Product name prefix
          </label>
          <input
            id="search-q"
            type="search"
            className="form-control"
            placeholder="e.g. Alpha Drill"
            maxLength={MAX_QUERY_LENGTH}
            value={queryInput}
            onChange={(event) => setQueryInput(event.target.value)}
            autoComplete="off"
          />
        </div>
        <div className="col-12 col-md-4">
          <label htmlFor="search-category" className="form-label">
            Category
          </label>
          <select
            id="search-category"
            className="form-select"
            value={search.category}
            onChange={handleCategoryChange}
          >
            <option value="">All</option>
            {CATEGORIES.map((category) => (
              <option key={category} value={category}>
                {category}
              </option>
            ))}
          </select>
        </div>
      </section>

      <div className="d-flex justify-content-between align-items-center mb-2">
        <p className="mb-0 text-body-secondary" aria-live="polite">
          {statusMessage}
        </p>
        {loading && (
          <div className="spinner-border spinner-border-sm text-primary" aria-hidden="true" />
        )}
      </div>

      {error && (
        <div className="alert alert-danger" role="alert">
          {error}
        </div>
      )}

      {!loading && !error && result && items.length === 0 && (
        <div className="alert alert-secondary" role="status">
          No products found
        </div>
      )}

      {!error && items.length > 0 && (
        <div className="table-responsive">
          <table className="table table-striped table-hover align-middle">
            <thead>
              <tr>
                <th scope="col">ID</th>
                <th scope="col">Name</th>
                <th scope="col">Category</th>
                <th scope="col" className="text-end">
                  Price
                </th>
              </tr>
            </thead>
            <tbody>
              {items.map((item) => (
                <tr key={item.id}>
                  <td className="font-monospace">{item.id}</td>
                  <td>{item.name}</td>
                  <td>{item.category}</td>
                  <td className="text-end">{formatPriceCents(item.priceCents)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}

      <nav aria-label="Search results pagination" className="d-flex justify-content-between align-items-center mt-3">
        <button
          type="button"
          className="btn btn-outline-primary"
          disabled={loading || isFirstPage}
          onClick={handlePrevious}
        >
          Previous
        </button>
        <span className="text-body-secondary">
          Page {currentPageLabel} of {totalPages}
        </span>
        <button
          type="button"
          className="btn btn-outline-primary"
          disabled={loading || isLastPage}
          onClick={handleNext}
        >
          Next
        </button>
      </nav>

      {totalPages > MAX_PAGE + 1 && (
        <p className="text-body-secondary small text-center mt-2 mb-0">
          Only the first 1,001 pages can be browsed. Refine your search to see more.
        </p>
      )}
    </main>
  );
}
