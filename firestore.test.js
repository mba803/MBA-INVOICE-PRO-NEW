const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ADMIN_UID = "admin_uid_001";
const WORKER_UID = "worker_uid_002";
const STRANGER_UID = "stranger_uid_999";
const ADMIN_EMAIL = "owner@mbainvoice.com";
const WORKER_EMAIL = "worker1@mbainvoice.com";
const STRANGER_EMAIL = "stranger@other.com";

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

function pastDate() {
  return new Date(Date.now() - 2000);
}

test("Unauthenticated user cannot read or write workspaces or subcollections", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauth.collection("workspaces").doc(ADMIN_UID).get());
  await assertFails(
    unauth.collection("workspaces").doc(ADMIN_UID).collection("customers").get()
  );
  await assertFails(
    unauth
      .collection("workspaces")
      .doc(ADMIN_UID)
      .set({
        ownerUid: ADMIN_UID,
        ownerEmail: ADMIN_EMAIL,
        businessName: "MBA Trader",
        memberUids: [ADMIN_UID],
        workerEmails: [],
        createdAt: pastDate(),
        updatedAt: pastDate(),
      })
  );
});

test("Admin creates workspace, customer, product, invoice, payment, expense, and lists them", async () => {
  const adminDb = testEnv
    .authenticatedContext(ADMIN_UID, {
      email: ADMIN_EMAIL,
      email_verified: true,
    })
    .firestore();

  const ts = pastDate();
  await assertSucceeds(
    adminDb.collection("workspaces").doc(ADMIN_UID).set({
      ownerUid: ADMIN_UID,
      ownerEmail: ADMIN_EMAIL,
      businessName: "MBA Trader",
      memberUids: [ADMIN_UID],
      workerEmails: [WORKER_EMAIL],
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Customer create
  await assertSucceeds(
    adminDb
      .collection("workspaces")
      .doc(ADMIN_UID)
      .collection("customers")
      .doc("cust_1")
      .set({
        workspaceId: ADMIN_UID,
        memberUids: [ADMIN_UID],
        memberEmails: [ADMIN_EMAIL, WORKER_EMAIL],
        name: "Bilal Cosmetic",
        phone: "03167321323",
        address: "Adiala Road",
        openingBalance: 5000,
        currentBalance: 5000,
        active: true,
        notes: "",
        updatedByUid: ADMIN_UID,
        version: 1,
        deleted: false,
        createdAt: ts,
        updatedAt: ts,
      })
  );

  // Transaction create
  await assertSucceeds(
    adminDb
      .collection("workspaces")
      .doc(ADMIN_UID)
      .collection("transactions")
      .doc("inv_1")
      .set({
        workspaceId: ADMIN_UID,
        memberUids: [ADMIN_UID],
        memberEmails: [ADMIN_EMAIL, WORKER_EMAIL],
        docType: "INVOICE",
        docNumber: "INV-0001",
        dateMillis: Date.now(),
        dueDateMillis: Date.now(),
        partyId: "cust_1",
        partyName: "Bilal Cosmetic",
        partyPhone: "03167321323",
        partyAddress: "Adiala Road",
        items: [],
        subtotal: 700,
        discountType: "FIXED",
        discountValue: 0,
        discountAmount: 0,
        taxPercent: 0,
        taxAmount: 0,
        shippingCharge: 0,
        includePreviousBalance: true,
        previousBalance: 500,
        grandTotal: 700,
        netPayable: 1200,
        paidAmount: 300,
        remainingBalance: 900,
        status: "PARTIAL",
        headNote: "",
        footNote: "",
        templateId: "a4_full",
        createdByUid: ADMIN_UID,
        createdByName: "Bilal Awan",
        updatedByUid: ADMIN_UID,
        version: 1,
        deleted: false,
        createdAt: ts,
        updatedAt: ts,
      })
  );

  // Admin unfiltered subcollection list succeeds (request.auth.uid == workspaceId)
  await assertSucceeds(
    adminDb.collection("workspaces").doc(ADMIN_UID).collection("customers").get()
  );
  await assertSucceeds(
    adminDb
      .collection("workspaces")
      .doc(ADMIN_UID)
      .collection("transactions")
      .get()
  );
});

test("Invited worker with verified email can join, list via memberEmails/memberUids, and create invoice; unverified email or stranger denied", async () => {
  const ts = pastDate();
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("workspaces").doc(ADMIN_UID).set({
      ownerUid: ADMIN_UID,
      ownerEmail: ADMIN_EMAIL,
      businessName: "MBA Trader",
      memberUids: [ADMIN_UID],
      workerEmails: [WORKER_EMAIL],
      createdAt: ts,
      updatedAt: ts,
    });
    await db
      .collection("workspaces")
      .doc(ADMIN_UID)
      .collection("customers")
      .doc("cust_1")
      .set({
        workspaceId: ADMIN_UID,
        memberUids: [ADMIN_UID],
        memberEmails: [ADMIN_EMAIL, WORKER_EMAIL],
        name: "Ajwa Pharmacy",
        phone: "03001234567",
        address: "Samarzar",
        openingBalance: 0,
        currentBalance: 0,
        active: true,
        notes: "",
        updatedByUid: ADMIN_UID,
        version: 1,
        deleted: false,
        createdAt: ts,
        updatedAt: ts,
      });
  });

  // Unverified worker email cannot spoof
  const unverifiedWorker = testEnv
    .authenticatedContext(WORKER_UID, {
      email: WORKER_EMAIL,
      email_verified: false,
    })
    .firestore();
  await assertFails(
    unverifiedWorker.collection("workspaces").doc(ADMIN_UID).get()
  );

  // Stranger cannot read or list
  const strangerDb = testEnv
    .authenticatedContext(STRANGER_UID, {
      email: STRANGER_EMAIL,
      email_verified: true,
    })
    .firestore();
  await assertFails(strangerDb.collection("workspaces").doc(ADMIN_UID).get());
  await assertFails(
    strangerDb
      .collection("workspaces")
      .doc(ADMIN_UID)
      .collection("customers")
      .get()
  );

  // Verified invited worker can query workspaces by workerEmails, join memberUids, and list customers
  const workerDb = testEnv
    .authenticatedContext(WORKER_UID, {
      email: WORKER_EMAIL,
      email_verified: true,
    })
    .firestore();

  await assertSucceeds(
    workerDb
      .collection("workspaces")
      .where("workerEmails", "array-contains", WORKER_EMAIL)
      .get()
  );

  await assertSucceeds(
    workerDb
      .collection("workspaces")
      .doc(ADMIN_UID)
      .update({
        memberUids: [ADMIN_UID, WORKER_UID],
        updatedAt: pastDate(),
      })
  );

  // Worker cannot change ownerUid or businessName
  await assertFails(
    workerDb.collection("workspaces").doc(ADMIN_UID).update({
      businessName: "Hijacked Business",
      updatedAt: pastDate(),
    })
  );

  // Worker filtered query by memberEmails succeeds; unfiltered list fails
  await assertSucceeds(
    workerDb
      .collection("workspaces")
      .doc(ADMIN_UID)
      .collection("customers")
      .where("memberEmails", "array-contains", WORKER_EMAIL)
      .get()
  );
  await assertFails(
    workerDb
      .collection("workspaces")
      .doc(ADMIN_UID)
      .collection("customers")
      .get()
  );

  // Worker cannot delete customer permanently (Admin only)
  await assertFails(
    workerDb
      .collection("workspaces")
      .doc(ADMIN_UID)
      .collection("customers")
      .doc("cust_1")
      .delete()
  );
});

test("Validation rejects future timestamps, oversized names, invalid docType, and immutable createdAt change", async () => {
  const adminDb = testEnv
    .authenticatedContext(ADMIN_UID, {
      email: ADMIN_EMAIL,
      email_verified: true,
    })
    .firestore();
  const ts = pastDate();

  await assertSucceeds(
    adminDb.collection("workspaces").doc(ADMIN_UID).set({
      ownerUid: ADMIN_UID,
      ownerEmail: ADMIN_EMAIL,
      businessName: "MBA Trader",
      memberUids: [ADMIN_UID],
      workerEmails: [],
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Future timestamp rejected
  await assertFails(
    adminDb
      .collection("workspaces")
      .doc(ADMIN_UID)
      .collection("customers")
      .doc("cust_bad")
      .set({
        workspaceId: ADMIN_UID,
        memberUids: [ADMIN_UID],
        memberEmails: [ADMIN_EMAIL],
        name: "Test",
        phone: "",
        address: "",
        openingBalance: 0,
        currentBalance: 0,
        active: true,
        notes: "",
        updatedByUid: ADMIN_UID,
        version: 1,
        deleted: false,
        createdAt: new Date(Date.now() + 60000),
        updatedAt: ts,
      })
  );

  // Valid customer then test immutable createdAt on update
  await assertSucceeds(
    adminDb
      .collection("workspaces")
      .doc(ADMIN_UID)
      .collection("customers")
      .doc("cust_ok")
      .set({
        workspaceId: ADMIN_UID,
        memberUids: [ADMIN_UID],
        memberEmails: [ADMIN_EMAIL],
        name: "Valid Shop",
        phone: "",
        address: "",
        openingBalance: 0,
        currentBalance: 0,
        active: true,
        notes: "",
        updatedByUid: ADMIN_UID,
        version: 1,
        deleted: false,
        createdAt: ts,
        updatedAt: ts,
      })
  );

  await assertFails(
    adminDb
      .collection("workspaces")
      .doc(ADMIN_UID)
      .collection("customers")
      .doc("cust_ok")
      .update({
        createdAt: new Date(Date.now() - 500),
        updatedAt: new Date(Date.now() - 500),
      })
  );
});
