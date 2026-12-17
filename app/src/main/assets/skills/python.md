---
name: python
description: Python scripts, data processing, automation, packages and best practices.
triggers: python, pandas, numpy, django, flask, fastapi, pip, venv, jupyter, pytest, .py, python script, matplotlib, requests library
---
# Python

## Defaults
Python 3.11+, type hints, f-strings, pathlib, dataclasses, `logging` over print for apps, virtualenv (`python -m venv .venv`), dependencies pinned in requirements.txt or pyproject.toml.

## Idioms
- Iteration: `enumerate`, `zip`, comprehensions (not nested beyond 2 levels), generators for large data.
- Dicts: `dict.get(k, default)`, `collections.defaultdict`, `Counter`, `setdefault`.
- Files: `with open(path, encoding="utf-8") as f:`; `Path("dir") / "file.txt"`; `path.read_text()`.
- Strings: `"".join(parts)` in loops, `str.removeprefix/removesuffix`.
- Errors: catch specific exceptions; `raise ... from e`; never bare `except:`.
- Equality: `is None`, not `== None`. Truthiness carefully (0 and "" are falsy).
- Avoid mutable default args (`def f(x=None): x = x or []`).
- `if __name__ == "__main__": main()` with `argparse` for CLIs.
- Dates: `datetime.now(tz=timezone.utc)`, `zoneinfo.ZoneInfo("Europe/Paris")`.
- Money: `decimal.Decimal`, not float.

## Common libraries
- HTTP: `requests` (timeout= always), `httpx` for async.
- Data: `pandas` (read_csv, groupby, merge, pivot_table; avoid row loops, use vectorized ops), `numpy`, `polars` for speed.
- Plots: `matplotlib` (fig, ax = plt.subplots()), `seaborn`.
- Web: FastAPI (pydantic models, async endpoints), Flask (small apps), Django (full stack, ORM, admin).
- Scraping: `requests` + `BeautifulSoup`; respect robots.txt and rate limits.
- CLI/automation: `argparse`/`typer`, `subprocess.run([...], check=True)` (list args, no shell=True with user input), `shutil`, `glob`, `schedule`.
- Testing: `pytest` with fixtures and parametrize.

## Performance
Profile first (`cProfile`, `time.perf_counter`). Use sets for membership, vectorize with numpy/pandas, `functools.lru_cache`, multiprocessing for CPU-bound, asyncio/threads for I/O-bound.

## Packaging
pyproject.toml with `[project]` metadata, `src/` layout, `pip install -e .` for development, `ruff` for lint/format, `mypy` for types.

## Common errors
- ModuleNotFoundError: wrong venv, package name differs from import (pip install beautifulsoup4 → import bs4), file shadowing a module name.
- IndentationError/TabError: mixed tabs/spaces.
- UnicodeDecodeError: pass encoding="utf-8" (or the correct one).
- SettingWithCopyWarning (pandas): use `.loc[...]` or `.copy()`.

## Output
Full runnable script with imports, a `main()`, and how to run: `python script.py args`. Mention `pip install` lines for third-party packages.
