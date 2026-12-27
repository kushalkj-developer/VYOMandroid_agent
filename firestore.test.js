const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_zio_uid";
const BOB_UID = "bob_zio_uid";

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

test("Unauthenticated user: denied across all user-scoped collections", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  const past = new Date(Date.now() - 2000);

  await assertFails(unauth.collection("users").doc(ALICE_UID).collection("memories").get());
  await assertFails(unauth.collection("users").doc(ALICE_UID).collection("tasks").get());
  await assertFails(unauth.collection("users").doc(ALICE_UID).collection("shopping").get());
  await assertFails(unauth.collection("users").doc(ALICE_UID).collection("episodic").get());
  await assertFails(unauth.collection("users").doc(ALICE_UID).collection("macros").get());
  await assertFails(unauth.collection("users").doc(ALICE_UID).collection("console_branches").get());
  await assertFails(
    unauth.collection("users").doc(ALICE_UID).collection("profile").doc("settings").set({
      userId: ALICE_UID,
      userName: "Kushal",
      userCity: "Bengaluru",
      assistantTone: "CONCISE",
      wakePhrase: "Hey ZIO",
      createdAt: past,
      updatedAt: past,
    })
  );
});

test("Profile settings: owner create/update with optional synced fields succeeds; ghost key & API key injection fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 10000);
  const settingsRef = aliceDb.collection("users").doc(ALICE_UID).collection("profile").doc("settings");

  await assertSucceeds(
    settingsRef.set({
      userId: ALICE_UID,
      userName: "Kushal",
      userCity: "Bengaluru",
      assistantTone: "TECHNICAL",
      wakePhrase: "Hey ZIO",
      voiceStyle: "AOEDE_BREEZY",
      speechRate: 1.05,
      orbTheme: "AMBER_MK2",
      apiEngineMode: "AUTO_PREFER_KEY",
      relationships: { sister: "Priya" },
      customWordFixes: { geo: "ZIO" },
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    settingsRef.update({
      voiceStyle: "US_CRISP",
      busyModeEnabled: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject storing API key inside profile doc
  await assertFails(
    settingsRef.update({
      geminiApiKey: "AIzaSyForbidden1234567890",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject immutable createdAt mutation
  await assertFails(
    settingsRef.update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject cross-user access
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("profile").doc("settings").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("profile").doc("settings").delete());
});

test("Tasks, shopping, memories, and routines CRUD mirror Kotlin repositories", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const past = new Date(Date.now() - 5000);

  // Task
  const taskRef = aliceDb.collection("users").doc(ALICE_UID).collection("tasks").doc("task_1");
  await assertSucceeds(
    taskRef.set({
      userId: ALICE_UID,
      title: "Ship Z.I.O build",
      completed: false,
      createdAt: past,
      updatedAt: past,
    })
  );
  await assertSucceeds(taskRef.update({ completed: true, updatedAt: new Date(Date.now() - 1000) }));
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("tasks").get());

  // Shopping
  const shopRef = aliceDb.collection("users").doc(ALICE_UID).collection("shopping").doc("item_1");
  await assertSucceeds(
    shopRef.set({
      userId: ALICE_UID,
      title: "Coffee beans",
      createdAt: past,
      updatedAt: past,
    })
  );
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("shopping").doc("item_1").delete());

  // Memory (rejects redundant id key)
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("memories").doc("mem_bad").set({
      id: "mem_bad",
      userId: ALICE_UID,
      content: "Bad payload",
      createdAt: past,
      updatedAt: past,
    })
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("memories").doc("mem_1").set({
      userId: ALICE_UID,
      content: "Prefers dark amber theme",
      createdAt: past,
      updatedAt: past,
    })
  );

  // Routine
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("routines").doc("routine_1").set({
      userId: ALICE_UID,
      title: "Bedtime",
      triggerPhrase: "bedtime",
      actions: ["MUTE_MEDIA", "TORCH_OFF"],
      enabled: true,
      createdAt: past,
      updatedAt: past,
    })
  );
});

test("Episodic memories, custom macros, and console branches/entries enforce bounds and isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const past = new Date(Date.now() - 5000);

  // Episodic
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("episodic").doc("ep_1").set({
      userId: ALICE_UID,
      fact: "Lives in Bengaluru",
      category: "FACT",
      keywords: ["bengaluru", "city"],
      importance: 2,
      createdAt: past,
      updatedAt: past,
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("episodic").doc("ep_bad").set({
      userId: ALICE_UID,
      fact: "Invalid category",
      category: "UNKNOWN",
      keywords: [],
      importance: 1,
      createdAt: past,
      updatedAt: past,
    })
  );

  // Macro
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("macros").doc("macro_1").set({
      userId: ALICE_UID,
      title: "Spotify Mix",
      triggerPhrase: "play mix {query}",
      targetAppName: "Spotify",
      steps: [{ type: "TAP_NODE", target: "search", value: "", stageLabel: "SEARCHING" }],
      enabled: true,
      createdAt: past,
      updatedAt: past,
    })
  );
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("macros").get());

  // Console branch + entry
  const branchRef = aliceDb.collection("users").doc(ALICE_UID).collection("console_branches").doc("branch_1");
  await assertSucceeds(
    branchRef.set({
      userId: ALICE_UID,
      title: "Morning Session",
      liveSession: false,
      createdAt: past,
      updatedAt: past,
    })
  );
  await assertSucceeds(
    branchRef.collection("entries").doc("entry_1").set({
      userId: ALICE_UID,
      kind: "VOICE_INPUT",
      text: "What is the weather?",
      routeLabel: "FAST",
      modelName: "gemini-3.5-flash-lite",
      sourcesCount: 0,
      createdAt: past,
    })
  );
  await assertSucceeds(branchRef.collection("entries").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("console_branches").doc("branch_1").collection("entries").get());
});

test("Developer role allowlist: owner-only get, no listing, no unauthenticated read, and zero client writes", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("developers").doc(ALICE_UID).set({
      role: "developer",
      enabled: true,
    });
  });

  const unauth = testEnv.unauthenticatedContext().firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  // Owner can read own developer role doc
  await assertSucceeds(aliceDb.collection("developers").doc(ALICE_UID).get());

  // Cross-user and unauthenticated reads blocked
  await assertFails(bobDb.collection("developers").doc(ALICE_UID).get());
  await assertFails(unauth.collection("developers").doc(ALICE_UID).get());

  // Collection listing blocked even for authenticated users
  await assertFails(aliceDb.collection("developers").get());

  // All client writes blocked (cannot self-promote)
  await assertFails(
    bobDb.collection("developers").doc(BOB_UID).set({ role: "developer", enabled: true })
  );
  await assertFails(
    aliceDb.collection("developers").doc(ALICE_UID).update({ enabled: false })
  );
  await assertFails(
    aliceDb.collection("developers").doc(ALICE_UID).delete()
  );
});

