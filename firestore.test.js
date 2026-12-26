const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_123";
const BOB_UID = "bob_456";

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

function pastDate(offsetMs = 5000) {
  return new Date(Date.now() - offsetMs);
}

test("Unauthenticated user: denied all reads and writes", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      email: "alice@example.com",
      createdAt: pastDate(),
      updatedAt: pastDate(),
    })
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("conversations")
      .get()
  );
});

test("UserProfile: owner create, partial update, get, delete succeed; list and shadow fields fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = pastDate(10000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice Perera",
      email: "alice@example.com",
      photoUrl: "https://example.com/photo.png",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).get());

  // Listing users must be rejected
  await assertFails(aliceDb.collection("users").get());

  // Partial update of mutable fields preserves createdAt/userId
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      displayName: "Alice P.",
      updatedAt: pastDate(1000),
    })
  );

  // Reject mutating immutable createdAt
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      createdAt: pastDate(500),
      updatedAt: pastDate(500),
    })
  );

  // Reject shadow @DocumentId field on create
  const otherDb = testEnv.authenticatedContext("charlie_789").firestore();
  await assertFails(
    otherDb.collection("users").doc("charlie_789").set({
      id: "charlie_789",
      userId: "charlie_789",
      displayName: "Charlie",
      email: "charlie@example.com",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Reject future timestamp
  await assertFails(
    otherDb.collection("users").doc("charlie_789").set({
      userId: "charlie_789",
      displayName: "Charlie",
      email: "charlie@example.com",
      createdAt: new Date(Date.now() + 60000),
      updatedAt: pastDate(),
    })
  );

  // Reject non-https photoUrl
  await assertFails(
    otherDb.collection("users").doc("charlie_789").set({
      userId: "charlie_789",
      displayName: "Charlie",
      email: "charlie@example.com",
      photoUrl: "http://insecure.example.com/p.png",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).delete());
});

test("Cross-user isolation: Bob cannot read, update, list, or delete Alice's data", async () => {
  const created = pastDate(10000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const adminDb = ctx.firestore();
    await adminDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      email: "alice@example.com",
      createdAt: created,
      updatedAt: created,
    });
    await adminDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("conversations")
      .doc("conv_1")
      .set({
        userId: ALICE_UID,
        title: "Private chat",
        preview: "Hello",
        pinned: false,
        messageCount: 1,
        createdAt: created,
        updatedAt: created,
      });
    await adminDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("conversations")
      .doc("conv_1")
      .collection("messages")
      .doc("msg_1")
      .set({
        userId: ALICE_UID,
        role: "user",
        text: "Secret message",
        createdAt: created,
      });
  });

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({ displayName: "Hacked" })
  );
  await assertFails(bobDb.collection("users").doc(ALICE_UID).delete());
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("conversations")
      .get()
  );
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("conversations")
      .doc("conv_1")
      .get()
  );
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("conversations")
      .doc("conv_1")
      .collection("messages")
      .get()
  );
});

test("CloudConversation & CloudMessage: valid owner flows succeed; invalid payloads fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = pastDate(10000);
  const convRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("conversations")
    .doc("conv_42");

  // Empty list succeeds (no resource.data reference in allow list)
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("conversations")
      .orderBy("updatedAt", "desc")
      .get()
  );

  await assertSucceeds(
    convRef.set({
      userId: ALICE_UID,
      title: "Sinhala Translation",
      preview: "Translate this sentence...",
      pinned: false,
      messageCount: 1,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Partial update matching CloudSyncRepository
  await assertSucceeds(
    convRef.update({
      preview: "Sure! Here is the Sinhala translation.",
      pinned: true,
      messageCount: 2,
      updatedAt: pastDate(500),
    })
  );

  // Reject unexpected extra field
  await assertFails(
    convRef.update({
      extraField: "bad",
      updatedAt: pastDate(200),
    })
  );

  // Valid message create
  const msgRef = convRef.collection("messages").doc("msg_100");
  await assertSucceeds(
    msgRef.set({
      userId: ALICE_UID,
      role: "user",
      text: "Hello PR Smartbot AI",
      createdAt: created,
    })
  );

  // List messages succeeds
  await assertSucceeds(
    convRef.collection("messages").orderBy("createdAt", "asc").get()
  );

  // Reject message update (messages are immutable)
  await assertFails(msgRef.update({ text: "Tampered" }));

  // Reject invalid role enum
  await assertFails(
    convRef.collection("messages").doc("msg_bad").set({
      userId: ALICE_UID,
      role: "system",
      text: "Spoofed role",
      createdAt: created,
    })
  );

  // Reject oversized text (> 20000 chars)
  await assertFails(
    convRef.collection("messages").doc("msg_big").set({
      userId: ALICE_UID,
      role: "assistant",
      text: "a".repeat(20001),
      createdAt: created,
    })
  );

  // Reject invalid doc ID characters
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("conversations")
      .doc("bad id!")
      .set({
        userId: ALICE_UID,
        title: "Bad ID",
        preview: "",
        pinned: false,
        messageCount: 0,
        createdAt: created,
        updatedAt: created,
      })
  );

  await assertSucceeds(msgRef.delete());
  await assertSucceeds(convRef.delete());
});
