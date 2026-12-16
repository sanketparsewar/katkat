"use strict";

const test = require("node:test");
const assert = require("node:assert/strict");
const limit = require("./limit");

function counters() {
  const rows = new Map();
  const db = {
    collection: () => ({ doc: id => id }),
    async runTransaction(callback) {
      const pending = new Map();
      await callback({
        getAll: async (...ids) => ids.map(id => ({ data: () => rows.get(id) })),
        set: (id, doc) => pending.set(id, doc)
      });
      pending.forEach((doc, id) => rows.set(id, doc));
    }
  };
  return {
    rows,
    run: (action, number, ip = "local", challenge = "fake") =>
      limit(db, "test-only", ip, action, number, challenge),
    age(ms) { for (const doc of rows.values()) doc.times = doc.times.map(t => t - ms); }
  };
}

test("phone cooldown, hourly limit and expiry work across IPs", async () => {
  const { run, age, rows } = counters();
  await run("send", "number");
  await assert.rejects(run("send", "number", "other"), { code: "resource-exhausted" });
  for (let i = 0; i < 3; i++) {
    age(61000);
    await run("send", "number");
  }
  age(61000);
  await assert.rejects(run("send", "number"), { code: "resource-exhausted" });
  age(3600001);
  await run("send", "number");
  for (const id of rows.keys()) assert.match(id, /^[a-f0-9]{64}$/);
  assert.doesNotMatch(JSON.stringify([...rows]), /number|local/);
});
test("limit verification attempts per challenge and keep sends independent", async () => {
  const { run, age } = counters();
  for (let i = 0; i < 5; i++) {
    await run("check", "number");
    age(1100);
  }
  await assert.rejects(run("check", "number"), { code: "resource-exhausted" });
  await run("send", "number");
});
test("cap sends for an IP and across the entire service", async () => {
  const { run } = counters();
  for (let i = 0; i < 100; i++) {
    if (i === 20) await assert.rejects(run("send", "another", "0"), { code: "resource-exhausted" });
    await run("send", String(i), String(Math.floor(i / 20)));
  }
  await assert.rejects(run("send", "another", "fresh"), { code: "resource-exhausted" });
});
