const catalogDb = db.getSiblingDB("catalog");
const products = catalogDb.getCollection("products");

function collectStages(node, stages = []) {
  if (!node || typeof node !== "object") {
    return stages;
  }
  if (node.stage) {
    stages.push(node.stage);
  }
  if (node.inputStage) {
    collectStages(node.inputStage, stages);
  }
  if (Array.isArray(node.inputStages)) {
    for (const child of node.inputStages) {
      collectStages(child, stages);
    }
  }
  if (node.outerStage) {
    collectStages(node.outerStage, stages);
  }
  if (node.innerStage) {
    collectStages(node.innerStage, stages);
  }
  return stages;
}

function findIndexName(node) {
  if (!node || typeof node !== "object") {
    return null;
  }
  if (node.indexName) {
    return node.indexName;
  }
  return findIndexName(node.inputStage) || null;
}

function printSummary(label, explainResult) {
  const winningPlan = explainResult.queryPlanner?.winningPlan;
  const stats = explainResult.executionStats ?? {};
  const stages = collectStages(winningPlan);
  const indexName = findIndexName(winningPlan) ?? "none";
  const hasInMemorySort = stages.includes("SORT");

  print(`=== ${label} ===`);
  print(`winningStage:      ${stages.join(" -> ")}`);
  print(`indexName:         ${indexName}`);
  print(`totalKeysExamined: ${stats.totalKeysExamined}`);
  print(`totalDocsExamined: ${stats.totalDocsExamined}`);
  print(`nReturned:         ${stats.nReturned}`);
  print(`executionTimeMs:   ${stats.executionTimeMillis}`);
  print(`hasInMemorySort:   ${hasInMemorySort}`);
  print("");
}

function printAggregateSummary(label, explainResult) {
  const firstStage = explainResult.stages?.[0];
  if (firstStage?.$cursor) {
    const cursor = firstStage.$cursor;
    const winningPlan = cursor.queryPlanner?.winningPlan;
    const stats = cursor.executionStats ?? {};
    const stages = collectStages(winningPlan);
    const trailingStages = explainResult.stages
      .slice(1)
      .map((stage) => Object.keys(stage)[0])
      .join(" -> ");
    const indexName = findIndexName(winningPlan) ?? "none";
    const hasInMemorySort = stages.includes("SORT");

    print(`=== ${label} ===`);
    print(`winningStage:      ${stages.join(" -> ")}${trailingStages ? " -> " + trailingStages : ""}`);
    print(`indexName:         ${indexName}`);
    print(`totalKeysExamined: ${stats.totalKeysExamined}`);
    print(`totalDocsExamined: ${stats.totalDocsExamined}`);
    print(`nReturned:         ${stats.nReturned}`);
    print(`executionTimeMs:   ${stats.executionTimeMillis}`);
    print(`hasInMemorySort:   ${hasInMemorySort}`);
    print("");
    return;
  }

  printSummary(label, explainResult);
}

print(`Collection catalog.products count=${products.countDocuments()}, active=${products.countDocuments({ active: true })}`);
print(`Indexes: ${products.getIndexes().map((idx) => idx.name).join(", ")}`);
print("");

// 1. Broad prefix: q=item, page=0, size=20
printSummary(
  "find: broad prefix (q=item, page=0, size=20)",
  products
    .find({ active: true, nameKey: { $gte: "item", $lt: "iten" } })
    .sort({ nameKey: 1, _id: 1 })
    .skip(0)
    .limit(20)
    .explain("executionStats")
);

// 2. Prefix + category: q=item, category=TOOLS, page=0, size=20
printSummary(
  "find: prefix + category (q=item, category=TOOLS, page=0, size=20)",
  products
    .find({ active: true, category: "TOOLS", nameKey: { $gte: "item", $lt: "iten" } })
    .sort({ nameKey: 1, _id: 1 })
    .skip(0)
    .limit(20)
    .explain("executionStats")
);

// 3. Deep page: active=true, skip(100000).limit(100) (matches page=1000, size=100)
printSummary(
  "find: deep page (active=true, skip=100000, limit=100)",
  products
    .find({ active: true })
    .sort({ nameKey: 1, _id: 1 })
    .skip(100000)
    .limit(100)
    .explain("executionStats")
);

// 4. Exact count: q=item (legacy count command form)
printSummary(
  "count: broad prefix (q=item)",
  catalogDb.runCommand({
    explain: {
      count: "products",
      query: { active: true, nameKey: { $gte: "item", $lt: "iten" } },
    },
    verbosity: "executionStats",
  })
);

// 5. Exact count: q=item (driver countDocuments aggregate form)
printAggregateSummary(
  "aggregate countDocuments: broad prefix (q=item)",
  products.explain("executionStats").aggregate([
    { $match: { active: true, nameKey: { $gte: "item", $lt: "iten" } } },
    { $group: { _id: 1, n: { $sum: 1 } } },
  ])
);

// 6. Exact count: q=item, category=TOOLS (driver countDocuments aggregate form)
printAggregateSummary(
  "aggregate countDocuments: prefix + category (q=item, category=TOOLS)",
  products.explain("executionStats").aggregate([
    { $match: { active: true, category: "TOOLS", nameKey: { $gte: "item", $lt: "iten" } } },
    { $group: { _id: 1, n: { $sum: 1 } } },
  ])
);

// 7. COLLSCAN contrast: broad prefix forced to natural order
printSummary(
  "find: broad prefix with hint({$natural: 1}) [COLLSCAN contrast]",
  products
    .find({ active: true, nameKey: { $gte: "item", $lt: "iten" } })
    .sort({ nameKey: 1, _id: 1 })
    .skip(0)
    .limit(20)
    .hint({ $natural: 1 })
    .explain("executionStats")
);
