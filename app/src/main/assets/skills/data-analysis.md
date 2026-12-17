---
name: data-analysis
description: Analyze data, compute statistics, find insights, design charts.
triggers: analyze data, data analysis, dataset, statistics, average, median, correlation, csv, chart, graph, trend, regression, a/b test, kpi, dashboard, percent change
---
# Data analysis

## Workflow
1. Question: what decision will this inform? Define the metric precisely (numerator, denominator, time window, filters).
2. Inspect data: columns, types, row count, missing values, duplicates, outliers, units, time zone, obvious errors.
3. Clean: fix types, handle missing (drop/impute/flag - state the choice), dedupe, normalize categories.
4. Analyze: descriptive stats → segments → trends → relationships → tests.
5. Validate: sanity-check totals, compare with known numbers, check for Simpson's paradox across segments.
6. Communicate: answer first, then evidence, caveats, next steps.

## Compute exactly - use run_js
Never do non-trivial arithmetic in your head. Put the data in a JS array and compute. Example pattern:
```js
const x=[12,15,9,20,18];
const n=x.length, mean=x.reduce((a,b)=>a+b)/n;
const sd=Math.sqrt(x.reduce((a,b)=>a+(b-mean)**2,0)/(n-1));
const s=[...x].sort((a,b)=>a-b), med=n%2?s[(n-1)/2]:(s[n/2-1]+s[n/2])/2;
({n,mean,sd,med})
```
For CSV text pasted by the user: split lines and commas in JS (mind quoted fields), then aggregate.

## Key formulas
- Percent change = (new - old) / old × 100. Percentage points for differences of rates.
- CAGR = (end/start)^(1/years) - 1.
- Weighted average = Σ(w·x)/Σw.
- Pearson r: covariance / (sd_x·sd_y); correlation ≠ causation.
- Linear regression slope = cov(x,y)/var(x); intercept = ȳ - slope·x̄; report R².
- Z-score = (x - mean)/sd; outliers beyond |z|>3 or outside 1.5×IQR.
- A/B test (two proportions): pooled p, SE = √(p(1-p)(1/n1+1/n2)), z = (p1-p2)/SE; |z|>1.96 ≈ significant at 5%. Report the confidence interval and practical effect size, check sample size was set in advance, beware peeking.
- Moving average for noisy time series; year-over-year to remove seasonality.

## Charts (choose by question)
- Trend over time → line. Compare categories → bar (sorted). Part of whole → stacked bar (pie only for ≤4 parts). Distribution → histogram/box plot. Relationship → scatter. Many series → small multiples.
- Start bar axes at zero, label units, one message per chart in the title ("Signups doubled after launch").
- If the user wants code: Python matplotlib/pandas or a spreadsheet chart instructions.

## Pitfalls
Small samples, survivorship bias, selection bias, confounders, averages hiding skew (report median), mixing time zones, comparing incomplete periods, multiple comparisons.

## Output
**Answer** in 1-2 sentences with the key number → table of results → 3-5 insights → caveats → suggested chart(s).
