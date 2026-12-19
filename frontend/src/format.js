const usdFormatter = new Intl.NumberFormat("en-US", {
  style: "currency",
  currency: "USD",
});

export function formatPriceCents(priceCents) {
  return usdFormatter.format(priceCents / 100);
}
