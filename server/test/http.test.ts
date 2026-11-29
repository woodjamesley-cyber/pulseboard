import { test } from "node:test";
import assert from "node:assert/strict";
import { addDays, csvCell, daysBetween, parseRange, toCsv } from "../src/http.ts";

test("parseRange defaults to the last 30 days", () => {
  const range = parseRange(undefined, "2026-03-31");
  assert.equal(range.to, "2026-03-31");
  assert.equal(range.from, "2026-03-02");
  assert.equal(range.days, 30);
});

test("parseRange computes the previous window of equal length", () => {
  const range = parseRange("2026-03-01", "2026-03-10");
  assert.equal(range.days, 10);
  assert.equal(range.previousFrom, "2026-02-19");
  assert.equal(range.previousTo, "2026-02-28");
});

test("parseRange caps the window at two years and tolerates swapped bounds", () => {
  const capped = parseRange("2000-01-01", "2026-01-01");
  assert.equal(capped.from, addDays("2026-01-01", -729));
  const swapped = parseRange("2026-05-10", "2026-05-01");
  assert.equal(swapped.from, "2026-05-01");
  assert.equal(swapped.to, "2026-05-01");
});

test("date helpers are UTC-stable across month boundaries", () => {
  assert.equal(addDays("2026-02-27", 2), "2026-03-01");
  assert.equal(daysBetween("2026-02-01", "2026-03-01"), 29);
});

test("CSV cells are escaped per RFC 4180", () => {
  assert.equal(csvCell("plain"), "plain");
  assert.equal(csvCell('has "quotes"'), '"has ""quotes"""');
  assert.equal(csvCell("line\nbreak"), '"line\nbreak"');
  assert.equal(csvCell(null), "");
  assert.equal(toCsv(["a", "b"], [[1, "x,y"]]), 'a,b\r\n1,"x,y"');
});
