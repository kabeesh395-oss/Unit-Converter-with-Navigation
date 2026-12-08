const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_123";
const BOB_UID = "bob_uid_456";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validConversionPayload(userId, overrides = {}) {
  const now = new Date(Date.now() - 2000);
  return {
    userId,
    category: "LENGTH",
    inputValue: 5.0,
    fromUnit: "km",
    toUnit: "m",
    resultValue: 5000.0,
    starred: false,
    clientUpdatedAtMs: Date.now() - 2000,
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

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

test("Unauthenticated user: cannot read, list, create, update, or delete conversions", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const ref = unauthDb.collection("users").doc(ALICE_UID).collection("conversions");

  await assertFails(ref.get());
  await assertFails(ref.doc("rec-1").get());
  await assertFails(ref.doc("rec-1").set(validConversionPayload(ALICE_UID)));
  await assertFails(ref.doc("rec-1").delete());
});

test("Authenticated owner: valid Kotlin create, partial update, list, get, and delete succeed", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const colRef = aliceDb.collection("users").doc(ALICE_UID).collection("conversions");

  // Empty subcollection list query succeeds
  await assertSucceeds(colRef.get());

  // Create without optional note (Kotlin omits null/blank note)
  await assertSucceeds(colRef.doc("rec-1").set(validConversionPayload(ALICE_UID)));

  // Create with optional note
  await assertSucceeds(
    colRef.doc("rec-2").set(
      validConversionPayload(ALICE_UID, {
        category: "TEMPERATURE",
        inputValue: 100.0,
        fromUnit: "C",
        toUnit: "F",
        resultValue: 212.0,
        starred: true,
        note: "Boiling point of water",
      })
    )
  );

  // Get and list own records
  await assertSucceeds(colRef.doc("rec-1").get());
  await assertSucceeds(colRef.get());

  // Partial update: toggle starred & edit note (immutable fields preserved)
  await assertSucceeds(
    colRef.doc("rec-1").update({
      starred: true,
      note: "Morning 5K run",
      clientUpdatedAtMs: Date.now() - 500,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Delete own record
  await assertSucceeds(colRef.doc("rec-1").delete());
});

test("Authenticated user: cannot access or mutate another user's conversions", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx
      .firestore()
      .collection("users")
      .doc(BOB_UID)
      .collection("conversions")
      .doc("bob-rec-1")
      .set(validConversionPayload(BOB_UID));
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobCol = aliceDb.collection("users").doc(BOB_UID).collection("conversions");

  await assertFails(bobCol.get());
  await assertFails(bobCol.doc("bob-rec-1").get());
  await assertFails(bobCol.doc("bob-rec-2").set(validConversionPayload(ALICE_UID)));
  await assertFails(bobCol.doc("bob-rec-2").set(validConversionPayload(BOB_UID)));
  await assertFails(
    bobCol.doc("bob-rec-1").update({
      starred: true,
      clientUpdatedAtMs: Date.now(),
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(bobCol.doc("bob-rec-1").delete());
});

test("Schema hardening: rejects ghost fields, id field, invalid category, oversized note, future timestamps, and immutable mutations", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const colRef = aliceDb.collection("users").doc(ALICE_UID).collection("conversions");

  // Reject @DocumentId 'id' in payload
  await assertFails(
    colRef.doc("rec-id-field").set(
      validConversionPayload(ALICE_UID, { id: "rec-id-field" })
    )
  );

  // Reject shadow/ghost field
  await assertFails(
    colRef.doc("rec-ghost").set(
      validConversionPayload(ALICE_UID, { isAdmin: true })
    )
  );

  // Reject spoofed userId
  await assertFails(
    colRef.doc("rec-spoof").set(validConversionPayload(BOB_UID))
  );

  // Reject invalid category enum
  await assertFails(
    colRef.doc("rec-cat").set(
      validConversionPayload(ALICE_UID, { category: "VOLUME" })
    )
  );

  // Reject oversized note (> 120 chars)
  await assertFails(
    colRef.doc("rec-note").set(
      validConversionPayload(ALICE_UID, { note: "a".repeat(121) })
    )
  );

  // Reject tampered future timestamp
  await assertFails(
    colRef.doc("rec-future").set(
      validConversionPayload(ALICE_UID, {
        createdAt: new Date(Date.now() + 60000),
      })
    )
  );

  // Setup valid doc for update hardening tests
  await assertSucceeds(colRef.doc("rec-valid").set(validConversionPayload(ALICE_UID)));

  // Reject mutating immutable createdAt
  await assertFails(
    colRef.doc("rec-valid").update({
      createdAt: new Date(Date.now() - 100),
      updatedAt: new Date(Date.now() - 100),
    })
  );

  // Reject mutating immutable inputValue/resultValue
  await assertFails(
    colRef.doc("rec-valid").update({
      inputValue: 999.0,
      updatedAt: new Date(Date.now() - 100),
    })
  );

  // Reject value poisoning on starred (wrong type)
  await assertFails(
    colRef.doc("rec-valid").update({
      starred: "yes",
      updatedAt: new Date(Date.now() - 100),
    })
  );
});
