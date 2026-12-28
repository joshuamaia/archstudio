# Costs

ArchStudio has no price list and does not convert currencies. The person types the prices of their provider or their own servers. Amounts use decimal arithmetic and are rounded, half to even, only when shown.

For each component:

```
compute    = price per hour × hours per month × instances      (730 hours when not informed)
storage    = GB × price per GB and month
transfer   = GB × price per GB
messages   = millions of messages × price per million
total      = compute + storage + transfer + messages + managed service + fixed + variable
```

Prices in an estimate override the ones in the diagram and do not change it.

- **Per year** is 12 times the current month.
- **Projection** applies the monthly growth only to storage, transfer, messages and variable cost. Compute, managed services and fixed costs stay the same until somebody changes the design.
- **Scale 1.5×, 2×, 3×, 5×** multiplies only compute.
- **Without prices** counts the components with no cost, so that a low total is not mistaken for a cheap design.

Taxes, discounts, commitments and free tiers are not calculated. Two saved estimates can be compared only when they use the same currency.
