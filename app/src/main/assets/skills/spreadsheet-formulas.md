---
name: spreadsheet-formulas
description: Excel and Google Sheets formulas, pivots, cleanup and automation.
triggers: excel, google sheets, spreadsheet, formula, vlookup, xlookup, pivot table, conditional formatting, sumifs, countif, index match, apps script, vba
---
# Spreadsheets (Excel and Google Sheets)

## Ask/assume
App (Excel 365, older Excel, Google Sheets, LibreOffice), sheet layout (columns, header row, ranges), locale (comma vs semicolon argument separators: many European locales use `;`).

## Lookups
- XLOOKUP (Excel 365/Sheets): `=XLOOKUP(A2, Products!A:A, Products!C:C, "Not found")`
- INDEX/MATCH (works everywhere): `=INDEX(C:C, MATCH(A2, A:A, 0))`
- VLOOKUP exact: `=VLOOKUP(A2, Table, 3, FALSE)` (fragile when columns move).
- Two criteria: `=XLOOKUP(1, (A:A=F2)*(B:B=G2), C:C)` or FILTER.

## Conditional math
`=SUMIFS(Sales, Region, "West", Date, ">="&DATE(2025,1,1))`, `COUNTIFS`, `AVERAGEIFS`, `MAXIFS`/`MINIFS`.

## Dynamic arrays (365/Sheets)
`FILTER(range, condition)`, `SORT`, `SORTBY`, `UNIQUE`, `SEQUENCE`, `LET` for readable formulas, `LAMBDA` for reusable ones. Sheets extras: `QUERY(A:D, "select B, sum(D) where C = 'Paid' group by B")`, `ARRAYFORMULA`, `IMPORTRANGE`, `GOOGLEFINANCE`.

## Text and dates
`TEXTJOIN(", ", TRUE, range)`, `TEXTSPLIT` (365) / `SPLIT` (Sheets), `LEFT/RIGHT/MID/LEN/FIND/SUBSTITUTE/TRIM/PROPER`, `TEXT(A2, "yyyy-mm-dd")`, `DATEDIF(start, end, "y")`, `EOMONTH`, `NETWORKDAYS(start, end, holidays)`, `WEEKDAY`, `EDATE`.

## Logic and errors
`IF`, `IFS`, `SWITCH`, `AND/OR`, `IFERROR(formula, "")` (don't hide real errors blindly). Errors: #N/A not found, #REF! deleted reference, #VALUE! wrong type, #DIV/0!, #NAME? typo/unsupported function, #SPILL! blocked output range.

## References
Relative `A1`, absolute `$A$1`, mixed `$A1`/`A$1`. Use Tables (Ctrl+T) with structured references `=SUM(Sales[Amount])` so ranges grow automatically.

## Pivot tables
Rows = category, Columns = time, Values = sum/count/average, Filters = slicers. Group dates by month/quarter. Keep source data as a clean table: one header row, one record per row, no merged cells, no blank rows.

## Cleanup recipes
Remove duplicates (Data tab), TRIM/CLEAN for spaces, split text to columns, convert text numbers (`=VALUE()` or multiply by 1), consistent date format, data validation dropdowns.

## Formatting
Conditional formatting with formulas (`=$D2<0` to color a whole row), number formats (`#,##0.00`, `0%`), freeze header row.

## Automation
Google Apps Script (JavaScript): `function onEdit(e) {...}`, triggers, `SpreadsheetApp.getActive().getSheetByName("X")`. Excel: Office Scripts (TS) or VBA macros.

## Verify
Before giving a formula that computes numbers, test the logic on the user's sample values with run_js when possible.

## Output
The formula in a code block, where to put it (cell), what to fill down, and a one-line explanation. Give both Excel and Sheets versions when they differ.
