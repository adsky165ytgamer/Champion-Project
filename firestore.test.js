const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "ER3KRr0jsccgNLENrw53RQUoS973";
const BOB_UID = "other_user_999";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("Unauthenticated client cannot read or write user profile or sync metadata", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).set({ deviceName: "Test" })
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("sync").doc("meta").get()
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("sync").doc("meta").set({
      versionTimestamp: 1765000000000,
      sizeBytes: 512,
    })
  );
});

test("Authenticated owner can read and write their own user doc and sync metadata", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const userDoc = aliceDb.collection("users").doc(ALICE_UID);
  const metaDoc = userDoc.collection("sync").doc("meta");

  await assertSucceeds(
    userDoc.set({
      deviceName: "Galaxy M17 5g",
      cloudFlareVerified: true,
      edgeMode: "LOCAL_FALLBACK",
    })
  );
  await assertSucceeds(userDoc.get());

  await assertSucceeds(
    metaDoc.set({
      versionTimestamp: 1765000000000,
      sizeBytes: 512,
      storageMode: "cloud_storage",
    })
  );
  await assertSucceeds(metaDoc.get());
  await assertSucceeds(metaDoc.delete());
});

test("Authenticated user cannot read, write, or delete another user's docs", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("users").doc(ALICE_UID).set({
      deviceName: "Galaxy M17 5g",
    });
    await ctx.firestore().collection("users").doc(ALICE_UID).collection("sync").doc("meta").set({
      versionTimestamp: 1765000000000,
      sizeBytes: 512,
    });
  });

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).set({ deviceName: "Hijack" }));
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("sync").doc("meta").get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("sync").doc("meta").set({
      versionTimestamp: 999,
      sizeBytes: 1,
    })
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("sync").doc("meta").delete()
  );
});
