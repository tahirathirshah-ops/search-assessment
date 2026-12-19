const catalogDb = db.getSiblingDB("catalog");
const products = catalogDb.getCollection("products");

function normalizeName(name) {
  return name.trim().toLowerCase();
}

const fixtures = [
  { _id: "FIX-001", name: "Alpha Drill", category: "TOOLS", priceCents: 10000, active: true },
  { _id: "FIX-002", name: "Alpha Drill", category: "TOOLS", priceCents: 12000, active: true },
  { _id: "FIX-003", name: "Alpha Driver", category: "TOOLS", priceCents: 15000, active: true },
  { _id: "FIX-004", name: "Alpha Hidden", category: "TOOLS", priceCents: 9900, active: false },
  { _id: "FIX-005", name: "A+B Adapter", category: "ELECTRONICS", priceCents: 2500, active: true },
  { _id: "FIX-006", name: "AB Adapter", category: "ELECTRONICS", priceCents: 2900, active: true },
  { _id: "FIX-007", name: "Alpha Notebook", category: "OFFICE", priceCents: 1200, active: true },
].map((doc) => ({ ...doc, nameKey: normalizeName(doc.name) }));

const categories = ["TOOLS", "OFFICE", "ELECTRONICS"];
const totalGenerated = 50000;
const batchSize = 5000;

products.drop();

products.insertMany(fixtures);

let batch = [];
for (let i = 1; i <= totalGenerated; i++) {
  const padded = String(i).padStart(5, "0");
  const name = `Item ${padded}`;
  batch.push({
    _id: `ITEM-${padded}`,
    name,
    nameKey: normalizeName(name),
    category: categories[(i - 1) % categories.length],
    priceCents: 500 + ((i * 37) % 25000),
    active: i % 20 !== 0,
  });

  if (batch.length === batchSize) {
    products.insertMany(batch);
    batch = [];
  }
}
if (batch.length > 0) {
  products.insertMany(batch);
}

products.createIndex({ active: 1, nameKey: 1, _id: 1 }, { name: "idx_active_nameKey_id" });
products.createIndex(
  { active: 1, category: 1, nameKey: 1, _id: 1 },
  { name: "idx_active_category_nameKey_id" }
);

print(`Seeded catalog.products: total=${products.countDocuments()}, active=${products.countDocuments({ active: true })}`);
print(`Indexes: ${products.getIndexes().map((idx) => idx.name).join(", ")}`);
