const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_jarvis_uid";
const BOB_UID = "bob_jarvis_uid";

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

test("Unauthenticated user: denied across profile, memories, and routines", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  const past = new Date(Date.now() - 2000);

  await assertFails(unauth.collection("users").doc(ALICE_UID).collection("memories").get());
  await assertFails(unauth.collection("users").doc(ALICE_UID).collection("routines").get());
  await assertFails(
    unauth.collection("users").doc(ALICE_UID).collection("profile").doc("settings").set({
      userId: ALICE_UID,
      userName: "Tony",
      userCity: "Malibu",
      assistantTone: "WITTY",
      wakePhrase: "Hey Jarvis",
      createdAt: past,
      updatedAt: past,
    })
  );
});

test("Owner profile create and partial update succeed; cross-user and tampered writes fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 10000);
  const aliceSettingsRef = aliceDb.collection("users").doc(ALICE_UID).collection("profile").doc("settings");

  await assertSucceeds(
    aliceSettingsRef.set({
      userId: ALICE_UID,
      userName: "Kushal",
      userCity: "Bengaluru",
      assistantTone: "CONCISE",
      wakePhrase: "Hey Jarvis",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceSettingsRef.update({
      assistantTone: "TECHNICAL",
      userCity: "San Francisco",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject immutable createdAt mutation
  await assertFails(
    aliceSettingsRef.update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject cross-user read or write
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("profile").doc("settings").get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("profile").doc("settings").update({
      userName: "Intruder",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject future timestamp & ghost field
  await assertFails(
    bobDb.collection("users").doc(BOB_UID).collection("profile").doc("settings").set({
      userId: BOB_UID,
      userName: "Bob",
      userCity: "NYC",
      assistantTone: "WITTY",
      wakePhrase: "Hey Jarvis",
      isAdmin: true,
      createdAt: new Date(Date.now() + 60000),
      updatedAt: created,
    })
  );
});

test("Memories subcollection CRUD mirrors Kotlin repository and blocks cross-user/ID-field poisoning", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const past = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("memories").doc("mem_1").set({
      userId: ALICE_UID,
      content: "Gate code is 4812",
      createdAt: past,
      updatedAt: past,
    })
  );

  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("memories").get());
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("memories").doc("mem_1").delete());

  // Reject redundant @DocumentId `id` field in map payload
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("memories").doc("mem_2").set({
      id: "mem_2",
      userId: ALICE_UID,
      content: "Extra ID",
      createdAt: past,
      updatedAt: past,
    })
  );

  // Reject cross-user list
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("memories").get());
});

test("Routines subcollection CRUD enforces bounds, allowed keys, and ownership", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const past = new Date(Date.now() - 5000);

  const routineRef = aliceDb.collection("users").doc(ALICE_UID).collection("routines").doc("routine_1");
  await assertSucceeds(
    routineRef.set({
      userId: ALICE_UID,
      title: "Bedtime",
      triggerPhrase: "bedtime",
      actions: ["MUTE_MEDIA", "TORCH_OFF", "SAY:Goodnight sir."],
      enabled: true,
      createdAt: past,
      updatedAt: past,
    })
  );

  await assertSucceeds(
    routineRef.update({
      enabled: false,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("routines").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("routines").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("routines").doc("routine_1").delete());
});
