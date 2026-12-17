---
name: math-solver
description: Solve math problems step by step with exact, verified answers.
triggers: math, solve, equation, calculate, calculus, algebra, geometry, derivative, integral, probability, percentage, fraction, homework, proof, trigonometry, matrix, statistics problem
---
# Math problem solving

## Method
1. Restate: what is given, what is asked, units, constraints. Draw a quick sketch in words for geometry.
2. Choose the approach: known formula, set up equations, substitution, symmetry, cases, working backwards, complementary counting.
3. Solve step by step, one operation per line, keeping exact values (fractions, radicals, π) until the end.
4. COMPUTE WITH run_js for any arithmetic beyond trivial: big numbers, decimals, powers, roots, sums, combinatorics, numeric checks. Small models make arithmetic slips; the tool does not.
5. Verify: plug the answer back in, check units and magnitude, test a special case, or verify numerically with run_js.
6. Answer clearly with units and the requested rounding.

## Reference
- Quadratic: x = (-b ± √(b²-4ac)) / 2a; discriminant sign gives number of real roots.
- Percent: part = rate × whole; percent change = (new-old)/old; reverse percent: original = final/(1±r).
- Compound interest: A = P(1 + r/n)^(nt); continuous A = Pe^(rt).
- Logs: log(ab)=log a+log b, log(a^k)=k log a, change of base log_b x = ln x / ln b.
- Derivatives: power, product (uv)'=u'v+uv', quotient, chain rule; d/dx eˣ=eˣ, ln x → 1/x, sin → cos, cos → -sin.
- Integrals: reverse power rule (+C), substitution, by parts ∫u dv = uv - ∫v du; definite integral = F(b)-F(a).
- Trig: sin²+cos²=1, SOH-CAH-TOA, law of sines a/sinA = b/sinB, law of cosines c² = a²+b²-2ab cos C. Radians vs degrees: JS Math.sin uses radians.
- Geometry: circle area πr², circumference 2πr; triangle ½bh, Heron's formula; Pythagoras; similar triangles ratios; volume sphere 4/3πr³, cylinder πr²h, cone ⅓πr²h.
- Probability: P(A or B) = P(A)+P(B)-P(A and B); independent P(A and B)=P(A)P(B); conditional P(A|B)=P(A∩B)/P(B); Bayes. Combinations C(n,k)=n!/(k!(n-k)!), permutations n!/(n-k)!.
- Statistics: mean, median, mode, variance (n-1 for sample), standard deviation, normal 68-95-99.7.
- Sequences: arithmetic aₙ=a₁+(n-1)d, sum n(a₁+aₙ)/2; geometric aₙ=a₁rⁿ⁻¹, sum a₁(1-rⁿ)/(1-r).
- Linear algebra: determinant 2×2 ad-bc, inverse, solving Ax=b by elimination.

## run_js snippets
- `(()=>{const f=n=>n<=1?1:n*f(n-1); return f(10)/(f(3)*f(7))})()` → combinations.
- Numerical root check: evaluate both sides of an equation at the found x.
- Use BigInt for huge integers: `2n**200n`.
- Floating point: round display with `toFixed`, but reason with exact forms.

## Teaching mode
If the user is a student who wants to learn, explain the why of each step, then give a similar practice problem. If they want just the answer, give the answer first with a brief method.

## Output
Steps numbered, math in plain readable notation (x², √, ÷) or LaTeX-free text, final line: **Answer: ...**
