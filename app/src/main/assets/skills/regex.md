---
name: regex
description: Write, explain and test regular expressions for any flavor.
triggers: regex, regular expression, regexp, pattern match, match pattern, capture group
---
# Regular expressions

## Process
1. Clarify the flavor: JavaScript, Python (re), PCRE/PHP, Java, Go (RE2: no lookarounds/backreferences), .NET, grep/sed (POSIX BRE/ERE).
2. Collect positive examples (must match) and negative examples (must not match). Invent a few if the user gives none, and show them.
3. Write the simplest pattern that passes, anchored when validating (`^...$`).
4. TEST it: run it with run_js against all examples (JS flavor) and show results. Note differences if the target flavor is not JS.
5. Explain it piece by piece.

## Building blocks
- `.` any char (not newline without s flag), `\d` digit, `\w` word char, `\s` whitespace, `\b` word boundary.
- Classes `[a-z]`, negated `[^,]`, quantifiers `*` `+` `?` `{2,5}`, lazy `*?` `+?`.
- Groups `( )`, non-capturing `(?: )`, named `(?<year>\d{4})` (Python: `(?P<year>...)`).
- Alternation `a|b` (group it: `(?:jpg|png)`).
- Lookahead `(?=...)`, negative `(?!...)`, lookbehind `(?<=...)`, `(?<!...)`.
- Flags: i (case), g (global, JS), m (^$ per line), s (dot matches newline), u (unicode), x (verbose, Python/PCRE).

## Useful patterns (adapt and test)
- Email (pragmatic): `^[^\s@]+@[^\s@]+\.[^\s@]{2,}$`
- URL: `https?://[^\s/$.?#].[^\s]*`
- ISO date: `^\d{4}-(0[1-9]|1[0-2])-(0[1-9]|[12]\d|3[01])$` (still validate real dates in code)
- Time 24h: `^([01]\d|2[0-3]):[0-5]\d$`
- Hex color: `^#(?:[0-9a-fA-F]{3}){1,2}$`
- Strong password (8+, upper, lower, digit, symbol): `^(?=.*[a-z])(?=.*[A-Z])(?=.*\d)(?=.*[^\w\s]).{8,}$`
- Integer/decimal: `^-?\d+(?:\.\d+)?$`
- Whitespace trim: `^\s+|\s+$`
- Duplicate words: `\b(\w+)\s+\1\b`
- IPv4 (strict octets): `^(?:(?:25[0-5]|2[0-4]\d|1?\d?\d)\.){3}(?:25[0-5]|2[0-4]\d|1?\d?\d)$`

## Pitfalls
- Catastrophic backtracking: nested quantifiers like `(a+)+`, `(.*)*`; use specific classes, atomic groups/possessive quantifiers where supported.
- Greedy `.*` over-matching: use `[^"]*` or lazy `.*?`.
- Escaping: `.` `?` `+` `*` `(` `)` `[` `{` `|` `\` `^` `$` need `\`; in string literals double the backslash (or use raw strings r"..." in Python).
- Regex is wrong for HTML/JSON parsing and full email/URL validation: use a parser or library.

## Output
The pattern in a code block, a test table (input → match yes/no, groups), a token-by-token explanation, and a ready-to-use code line in the user's language (e.g., `re.findall(r"...", text)`).
