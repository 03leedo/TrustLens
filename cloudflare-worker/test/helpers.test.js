import assert from "node:assert/strict";
import test from "node:test";
import {extensionFor, sha1Hex} from "../src/index.js";

test("accepts supported image content types", () => {
  assert.equal(extensionFor("image/jpeg"), "jpg");
  assert.equal(extensionFor("image/png"), "png");
  assert.equal(extensionFor("image/webp"), "webp");
  assert.equal(extensionFor("image/gif"), undefined);
});

test("creates a stable SHA-1 signature", async () => {
  assert.equal(
      await sha1Hex("timestamp=123secret"),
      "e2c57d943270b436ba686ed58218eed245ec23a1",
  );
});
