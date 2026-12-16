"use strict";
const { Timestamp } = require("firebase-admin/firestore");
const { createHmac } = require("node:crypto");
const { limited } = require("./verify");
async function limit(db, keySecret, ip, action, phone, id) {

  const sending = action === "send";
  const rules = [
    ["phone:" + phone, sending ? 4 : 12, sending ? 60000 : 1000],
    ["ip:" + ip, sending ? 20 : 60, 0]
  ];
  if (sending) rules.push(["all", 100, 0]);
  else rules.push(["id:" + id, 5, 0]);
  const entries = rules.map(([key, max, cooldown]) => {
    const hash = createHmac("sha256", keySecret).update(action + ":" + key).digest("hex");
    return { ref: db.collection("_katkatSmsLimits").doc(hash), max, cooldown };
  });
  await db.runTransaction(async tx => {
    const docs = await tx.getAll(...entries.map(e => e.ref));
    const now = Date.now();
    docs.forEach((doc, i) => {
      const { ref, max, cooldown } = entries[i];
      const times = (doc.data()?.times || []).filter(t => t > now - 3600000);
      if (times.length >= max || now - times.at(-1) < cooldown) throw limited();
      tx.set(ref, { times: [...times, now], expiresAt: Timestamp.fromMillis(now + 3600000) });
    });
  });
}

module.exports = limit;
