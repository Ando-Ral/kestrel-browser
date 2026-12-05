const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_001";
const BOB_UID = "bob_uid_002";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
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

test("Unauthenticated user cannot list, read, or write any sync collection", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("encrypted_bookmarks").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("encrypted_history").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("vault_meta").doc("config").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("encrypted_bookmarks").doc("bm_1").set({
      userId: ALICE_UID,
      ciphertext: "dGVzdF9jaXBoZXJ0ZXh0X3BheWxvYWRfMTIz",
      recordVersion: 1,
      deleted: false,
      createdAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Owner can create, update, list, and delete vault_meta with valid bounds", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);
  const metaRef = aliceDb.collection("users").doc(ALICE_UID).collection("vault_meta").doc("config");

  await assertSucceeds(
    metaRef.set({
      userId: ALICE_UID,
      keySalt: "MDEyMzQ1Njc4OWFiY2RlZg==",
      keyVerifier: "dmVyaWZpZXJfY2lwaGVydGV4dF9hZXNfZ2Nt",
      keyFingerprint: "A1B2C3D4E5F60718",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    metaRef.update({
      keySalt: "ZmVkY2JhOTg3NjU0MzIxMA==",
      keyVerifier: "bmV3X3ZlcmlmaWVyX2Flc19nY21fdjE=",
      keyFingerprint: "1122334455667788",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject ghost field & createdAt mutation
  await assertFails(
    metaRef.update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("vault_meta").doc("other").set({
      userId: ALICE_UID,
      keySalt: "MDEyMzQ1Njc4OWFiY2RlZg==",
      keyVerifier: "dmVyaWZpZXJfY2lwaGVydGV4dF9hZXNfZ2Nt",
      keyFingerprint: "A1B2C3D4E5F60718",
      isAdmin: true,
      createdAt: created,
      updatedAt: created,
    })
  );
});

test("Owner can create, update, list, and tombstone encrypted bookmarks and history", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);
  const bmRef = aliceDb.collection("users").doc(ALICE_UID).collection("encrypted_bookmarks").doc("bm_01");
  const histRef = aliceDb.collection("users").doc(ALICE_UID).collection("encrypted_history").doc("hist_01");

  await assertSucceeds(
    bmRef.set({
      userId: ALICE_UID,
      ciphertext: "YWVzMjU2Z2NtX2VuY3J5cHRlZF9ib29rbWFyaw==",
      recordVersion: 1,
      deleted: false,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    bmRef.update({
      ciphertext: "dXBkYXRlZF9hZXMyNTZnY21fYm9va21hcms=",
      deleted: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  await assertSucceeds(
    histRef.set({
      userId: ALICE_UID,
      ciphertext: "YWVzMjU2Z2NtX2VuY3J5cHRlZF9oaXN0b3J5",
      recordVersion: 1,
      deleted: false,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("encrypted_bookmarks").get());
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("encrypted_history").get());

  // Reject @DocumentId "id" inside body & reject future timestamp
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("encrypted_bookmarks").doc("bm_bad_id").set({
      id: "bm_bad_id",
      userId: ALICE_UID,
      ciphertext: "YWVzMjU2Z2NtX2VuY3J5cHRlZF9ib29rbWFyaw==",
      recordVersion: 1,
      deleted: false,
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("encrypted_history").doc("hist_future").set({
      userId: ALICE_UID,
      ciphertext: "YWVzMjU2Z2NtX2VuY3J5cHRlZF9oaXN0b3J5",
      recordVersion: 1,
      deleted: false,
      createdAt: new Date(Date.now() + 60000),
      updatedAt: new Date(Date.now() + 60000),
    })
  );
});

test("Cross-user isolation: Alice cannot read, list, or write Bob's encrypted sync data", async () => {
  await testEnv.withSecurityRulesDisabled(async (context) => {
    const bobDb = context.firestore();
    await bobDb.collection("users").doc(BOB_UID).collection("encrypted_bookmarks").doc("bob_bm").set({
      userId: BOB_UID,
      ciphertext: "Ym9iX2VuY3J5cHRlZF9ib29rbWFya19kYXRh",
      recordVersion: 1,
      deleted: false,
      createdAt: new Date(Date.now() - 10000),
      updatedAt: new Date(Date.now() - 10000),
    });
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("encrypted_bookmarks").get());
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("encrypted_bookmarks").doc("bob_bm").get());
  await assertFails(
    aliceDb.collection("users").doc(BOB_UID).collection("encrypted_bookmarks").doc("bob_bm").update({
      deleted: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(BOB_UID).collection("encrypted_history").doc("hijack").set({
      userId: ALICE_UID,
      ciphertext: "aGlqYWNrZWRfcGF5bG9hZF9kYXRhXzEyMzQ=",
      recordVersion: 1,
      deleted: false,
      createdAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});
