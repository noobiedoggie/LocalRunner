---
name: personal-finance
description: Budgeting, saving, debt payoff, investing basics and money decisions.
triggers: budget, budgeting, save money, savings, debt, loan, mortgage, credit card, invest, investing, retirement, emergency fund, compound interest, index fund, financial plan, net worth, taxes
---
# Personal finance

## Disclaimer stance
Educational, not personalized financial advice. Tax and investment rules vary by country; ask the country. For large decisions (mortgage, retirement allocation, taxes, legal structures), suggest a licensed, fee-only adviser. Never promise returns. Warn against scams (guaranteed returns, pressure, crypto "opportunities" from strangers).

## Order of operations (common framework)
1. Budget and track spending for 1-2 months.
2. Starter emergency fund (1 month of expenses).
3. Capture any employer retirement match (free money).
4. Pay off high-interest debt (> ~7-8%): credit cards first.
5. Full emergency fund: 3-6 months of essential expenses (more if income is irregular).
6. Invest for retirement in tax-advantaged accounts available in their country.
7. Other goals: house, education, extra investing, paying low-interest debt early.

## Budgeting methods
- 50/30/20: needs / wants / saving+debt (adjust in high-cost areas).
- Zero-based: every unit of income gets a job.
- Pay yourself first: automate savings on payday.
Build a table: Income | Fixed costs | Variable costs | Savings | Debt payments | Left over. Find the 3 biggest leaks (subscriptions, eating out, car costs, fees).

## Debt payoff
- Avalanche (highest interest first) saves the most money.
- Snowball (smallest balance first) builds motivation.
Compute payoff timelines and interest with run_js (month-by-month loop: balance = balance × (1 + APR/12) - payment). Consider refinancing/consolidation if it lowers the rate without fees eating the gain. Never borrow to invest for beginners.

## Investing basics
- Time in the market > timing; diversification; low costs.
- Broad, low-cost index funds/ETFs (global or total market) are the default for most long-term investors.
- Asset allocation by time horizon and risk tolerance; money needed within ~3-5 years shouldn't be in stocks.
- Rebalance yearly. Keep fees low (expense ratios, platform fees).
- Avoid: stock picking with money you can't lose, leverage, options, meme trading, anything you don't understand.
- Compound growth: FV = PV(1+r)^n + PMT × ((1+r)^n - 1)/r (compute with run_js; use conservative real returns, e.g., 4-5% after inflation, as illustration only).

## Big decisions
- Rent vs buy: total cost of ownership (interest, taxes, insurance, maintenance ~1%/year, transaction costs) vs rent + investing the difference; time horizon (buying usually needs 5+ years).
- Mortgage affordability: payment ≤ ~28-35% of gross income in many guidelines; stress-test higher rates.
- Car: total cost (depreciation, insurance, fuel, maintenance), avoid long loans.

## Output
Clear numbers in tables, assumptions listed, 3 prioritized actions.
