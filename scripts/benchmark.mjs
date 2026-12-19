import os from "node:os";

const BASE_URL = process.env.BASE_URL ?? "http://localhost:8080";
const WARMUP_RUNS = 5;
const MEASURED_RUNS = 60;

const CASES = [
  {
    name: "broad-prefix (q=item, size=20)",
    path: "/api/products/search?q=item&size=20",
    expectedTotal: 47500,
    expectedItems: 20,
  },
  {
    name: "prefix-and-category (q=item&category=TOOLS, size=20)",
    path: "/api/products/search?q=item&category=TOOLS&size=20",
    expectedTotal: 15834,
    expectedItems: 20,
  },
  {
    name: "page-0-baseline (page=0&size=100)",
    path: "/api/products/search?page=0&size=100",
    expectedTotal: 47506,
    expectedItems: 100,
  },
  {
    name: "deep-page (page=1000&size=100)",
    path: "/api/products/search?page=1000&size=100",
    expectedTotal: 47506,
    expectedItems: 0,
  },
];

function percentile(sorted, p) {
  const index = Math.min(sorted.length - 1, Math.ceil(p * sorted.length) - 1);
  return sorted[index];
}

function fmt(ms) {
  return ms.toFixed(2);
}

async function fetchAndVerify(testCase) {
  const url = `${BASE_URL}${testCase.path}`;
  const start = performance.now();
  const res = await fetch(url);
  const body = await res.json();
  const elapsedMs = performance.now() - start;

  if (res.status !== 200) {
    throw new Error(`${testCase.name}: expected HTTP 200, got ${res.status}`);
  }
  if (body.total !== testCase.expectedTotal) {
    throw new Error(`${testCase.name}: expected total=${testCase.expectedTotal}, got ${body.total}`);
  }
  if (!Array.isArray(body.items) || body.items.length !== testCase.expectedItems) {
    const actual = Array.isArray(body.items) ? body.items.length : typeof body.items;
    throw new Error(`${testCase.name}: expected ${testCase.expectedItems} items, got ${actual}`);
  }

  return elapsedMs;
}

async function run() {
  const cpus = os.cpus();
  const cpuModel = cpus[0]?.model?.trim() ?? "unknown";
  const ramGb = (os.totalmem() / 1024 ** 3).toFixed(2);

  const probeRes = await fetch(`${BASE_URL}/api/products/search?size=1`);
  if (!probeRes.ok) {
    throw new Error(`Probe request failed with HTTP ${probeRes.status}`);
  }
  const probeBody = await probeRes.json();

  console.log("=== Benchmark Environment ===");
  console.log(`OS:         ${os.platform()} ${os.release()} (${os.arch()})`);
  console.log(`CPU:        ${cpuModel} (${cpus.length} logical cores)`);
  console.log(`RAM:        ${ramGb} GiB`);
  console.log(`Node:       ${process.version}`);
  console.log(`Target:     ${BASE_URL}`);
  console.log(`Seed count: 50007 expected (active observed via API: ${probeBody.total})`);
  console.log(`Runs:       ${WARMUP_RUNS} warm-up, ${MEASURED_RUNS} measured (sequential)`);
  console.log();

  for (const testCase of CASES) {
    for (let i = 0; i < WARMUP_RUNS; i++) {
      await fetchAndVerify(testCase);
    }

    const timings = [];
    for (let i = 0; i < MEASURED_RUNS; i++) {
      timings.push(await fetchAndVerify(testCase));
    }

    const sorted = [...timings].sort((a, b) => a - b);
    console.log(`=== ${testCase.name} ===`);
    console.log(`Verified:   total=${testCase.expectedTotal}, items=${testCase.expectedItems} on all ${MEASURED_RUNS} runs`);
    console.log(`p50:        ${fmt(percentile(sorted, 0.50))} ms`);
    console.log(`p95:        ${fmt(percentile(sorted, 0.95))} ms`);
    console.log(`max:        ${fmt(sorted[sorted.length - 1])} ms`);
    console.log();
  }
}

run().catch((err) => {
  console.error(err.message);
  process.exit(1);
});
