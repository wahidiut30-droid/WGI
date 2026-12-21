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

test("Unauthenticated users cannot read or write tasks, expenses, or budgets", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  const now = new Date(Date.now() - 1000);
  await assertFails(unauth.collection(`users/${ALICE_UID}/tasks`).get());
  await assertFails(unauth.collection(`users/${ALICE_UID}/expenses`).get());
  await assertFails(unauth.collection(`users/${ALICE_UID}/budgets`).get());
  await assertFails(
    unauth.collection(`users/${ALICE_UID}/tasks`).doc("t1").set({
      userId: ALICE_UID,
      title: "Hack",
      priority: "URGENT",
      status: "OPEN",
      dueAtMillis: 0,
      reminderMinutesBefore: 30,
      reminderEnabled: true,
      category: "Work",
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("Owner can CRUD tasks with Kotlin-aligned payloads; cross-user and invalid writes fail", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 5000);
  const updated = new Date(Date.now() - 1000);

  await assertSucceeds(
    alice.collection(`users/${ALICE_UID}/tasks`).doc("task_1").set({
      userId: ALICE_UID,
      title: "Submit quarterly tax report",
      notes: "Double check invoices",
      priority: "URGENT",
      status: "OPEN",
      dueAtMillis: Date.now() + 3600000,
      reminderMinutesBefore: 30,
      reminderEnabled: true,
      category: "Finance",
      createdAt: created,
      updatedAt: created,
    })
  );

  // List empty or populated subcollection succeeds for owner
  await assertSucceeds(alice.collection(`users/${ALICE_UID}/tasks`).get());

  // Partial update preserving createdAt
  await assertSucceeds(
    alice.collection(`users/${ALICE_UID}/tasks`).doc("task_1").update({
      status: "DONE",
      updatedAt: updated,
    })
  );

  // Reject mutating createdAt
  await assertFails(
    alice.collection(`users/${ALICE_UID}/tasks`).doc("task_1").update({
      createdAt: updated,
      updatedAt: updated,
    })
  );

  // Reject ghost field & extra @DocumentId 'id' key
  await assertFails(
    alice.collection(`users/${ALICE_UID}/tasks`).doc("task_2").set({
      id: "task_2",
      userId: ALICE_UID,
      title: "Bad id field",
      priority: "LOW",
      status: "OPEN",
      dueAtMillis: 0,
      reminderMinutesBefore: 15,
      reminderEnabled: false,
      category: "Personal",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Reject future timestamp
  await assertFails(
    alice.collection(`users/${ALICE_UID}/tasks`).doc("task_3").set({
      userId: ALICE_UID,
      title: "Future clock",
      priority: "LOW",
      status: "OPEN",
      dueAtMillis: 0,
      reminderMinutesBefore: 15,
      reminderEnabled: false,
      category: "Personal",
      createdAt: new Date(Date.now() + 60000),
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  // Bob cannot read, list, update, or delete Alice's tasks
  await assertFails(bob.collection(`users/${ALICE_UID}/tasks`).get());
  await assertFails(bob.collection(`users/${ALICE_UID}/tasks`).doc("task_1").get());
  await assertFails(bob.collection(`users/${ALICE_UID}/tasks`).doc("task_1").update({ status: "OPEN", updatedAt: updated }));
  await assertFails(bob.collection(`users/${ALICE_UID}/tasks`).doc("task_1").delete());

  await assertSucceeds(alice.collection(`users/${ALICE_UID}/tasks`).doc("task_1").delete());
});

test("Owner can CRUD expenses with optional location and receipt summary; invalid payloads fail", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 5000);
  const updated = new Date(Date.now() - 1000);

  await assertSucceeds(
    alice.collection(`users/${ALICE_UID}/expenses`).doc("exp_1").set({
      userId: ALICE_UID,
      merchant: "Blue Bottle Coffee",
      amount: 14.75,
      currency: "USD",
      category: "Food",
      paymentMethod: "CARD",
      source: "RECEIPT_SCAN",
      notes: "Morning coffee meeting",
      spentAtMillis: Date.now() - 60000,
      latitude: 37.7765,
      longitude: -122.4233,
      locationName: "Hayes Valley, San Francisco",
      receiptSummary: "Latte $6.50, Croissant $5.25, Tip $3.00",
      cardLast4: "4821",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Without optional fields
  await assertSucceeds(
    alice.collection(`users/${ALICE_UID}/expenses`).doc("exp_2").set({
      userId: ALICE_UID,
      merchant: "Netflix",
      amount: 15.99,
      currency: "USD",
      category: "Entertainment",
      paymentMethod: "ONLINE",
      source: "AUTO_NOTIFICATION",
      spentAtMillis: Date.now() - 120000,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    alice.collection(`users/${ALICE_UID}/expenses`).doc("exp_1").update({
      category: "Groceries",
      amount: 16.0,
      updatedAt: updated,
    })
  );

  // Reject negative amount
  await assertFails(
    alice.collection(`users/${ALICE_UID}/expenses`).doc("exp_bad").set({
      userId: ALICE_UID,
      merchant: "Bad",
      amount: -5.0,
      currency: "USD",
      category: "Food",
      paymentMethod: "CARD",
      source: "MANUAL",
      spentAtMillis: Date.now() - 1000,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Reject out-of-range latitude
  await assertFails(
    alice.collection(`users/${ALICE_UID}/expenses`).doc("exp_bad_lat").set({
      userId: ALICE_UID,
      merchant: "Space Cafe",
      amount: 9.0,
      currency: "USD",
      category: "Food",
      paymentMethod: "CARD",
      source: "MANUAL",
      spentAtMillis: Date.now() - 1000,
      latitude: 120.0,
      longitude: 10.0,
      createdAt: created,
      updatedAt: created,
    })
  );
});

test("Owner can CRUD monthly budget limits", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 5000);
  const updated = new Date(Date.now() - 1000);

  await assertSucceeds(
    alice.collection(`users/${ALICE_UID}/budgets`).doc("Food").set({
      userId: ALICE_UID,
      category: "Food",
      monthlyLimit: 600.0,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    alice.collection(`users/${ALICE_UID}/budgets`).doc("Food").update({
      monthlyLimit: 750.0,
      updatedAt: updated,
    })
  );

  await assertFails(
    alice.collection(`users/${ALICE_UID}/budgets`).doc("Invalid").set({
      userId: ALICE_UID,
      category: "NotACategory",
      monthlyLimit: 200.0,
      createdAt: created,
      updatedAt: created,
    })
  );
});
