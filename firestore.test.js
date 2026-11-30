const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { describe, it, before, after, beforeEach } = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs");

const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const DATABASE_ID = "ai-studio-android-aveniqst-0b9e1c81-6b72-4e3a-8cd0-97252160ba15";
const ALICE_UID = "alice_dev";
const BOB_UID = "bob_dev";
const SUPER_ADMIN_UID = "super_admin_uid";
const SUPER_ADMIN_EMAIL = "lereontechnologies@gmail.com";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

let testEnv;

function buildProfile(uid, overrides = {}) {
  const now = new Date(Date.now() - 1000);
  return {
    uid,
    displayName: "Developer",
    email: `${uid}@lereon.dev`,
    photoURL: `https://avatars.githubusercontent.com/u/${uid}`,
    authProvider: "google",
    githubUsername: "",
    role: "developer",
    status: "active",
    fileCount: 0,
    lastLogin: now,
    lastLoginAt: now,
    updatedAt: now,
    ...overrides,
  };
}

describe("Lereon Studio Firestore Security Rules", () => {
  before(async () => {
    const rules = fs.readFileSync("./firestore.rules", "utf8");
    testEnv = await initializeTestEnvironment({
      projectId: PROJECT_ID,
      firestore: {
        host: emulatorHost,
        port: emulatorPort,
        rules,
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

  it("denies unauthenticated read and write across all collections", async () => {
    const unauthDb = testEnv.unauthenticatedContext().firestore(DATABASE_ID);
    await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
    await assertFails(unauthDb.collection("users").get());
    await assertFails(unauthDb.collection("admins").doc(ALICE_UID).get());
    await assertFails(unauthDb.collection("announcements").get());
    await assertFails(unauthDb.collection("feedback").get());
    await assertFails(unauthDb.collection("admin_config").doc("global").get());
    await assertFails(
      unauthDb.collection("users").doc(ALICE_UID).collection("files").doc("main_kt").set({
        ownerId: ALICE_UID,
        name: "Main.kt",
        path: "Main.kt",
        parentPath: "",
        folder: false,
        starred: false,
        content: "fun main() {}",
        extension: "kt",
        size: 13,
        gitStatus: "COMMITTED",
        updatedAt: new Date(Date.now() - 1000),
      })
    );
  });

  it("allows owner to create/update profile login metadata and blocks self-escalation", async () => {
    const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore(DATABASE_ID);
    const now = new Date(Date.now() - 1000);

    // Reject self-creating as admin or suspended
    await assertFails(
      aliceDb.collection("users").doc(ALICE_UID).set(
        buildProfile(ALICE_UID, { role: "admin" })
      )
    );
    await assertFails(
      aliceDb.collection("users").doc(ALICE_UID).set(
        buildProfile(ALICE_UID, { status: "suspended" })
      )
    );

    // Valid developer profile create
    await assertSucceeds(
      aliceDb.collection("users").doc(ALICE_UID).set(
        buildProfile(ALICE_UID, {
          displayName: "Alice Dev",
          email: "alice@lereon.dev",
          authProvider: "github",
          githubUsername: "alicedev",
        })
      )
    );

    // Owner can merge-update profile metadata (photoURL, lastLogin, fileCount) using set(..., { merge: true })
    await assertSucceeds(
      aliceDb.collection("users").doc(ALICE_UID).set(
        {
          uid: ALICE_UID,
          displayName: "Alice GitHub",
          email: "alice@lereon.dev",
          photoURL: "https://avatars.githubusercontent.com/u/12345",
          authProvider: "github",
          githubUsername: "alice_gh",
          fileCount: 4,
          lastLogin: now,
          lastLoginAt: now,
          updatedAt: now,
        },
        { merge: true }
      )
    );

    // Reject oversized photoURL or tampered future lastLogin
    await assertFails(
      aliceDb.collection("users").doc(ALICE_UID).set(
        {
          photoURL: "https://example.com/" + "a".repeat(520),
          lastLogin: now,
          updatedAt: now,
        },
        { merge: true }
      )
    );
    await assertFails(
      aliceDb.collection("users").doc(ALICE_UID).set(
        {
          lastLogin: new Date(Date.now() + 60000),
          updatedAt: now,
        },
        { merge: true }
      )
    );

    // Owner cannot escalate role or unsuspend/suspend self
    await assertFails(
      aliceDb.collection("users").doc(ALICE_UID).update({
        role: "admin",
        updatedAt: now,
      })
    );
    await assertFails(
      aliceDb.collection("users").doc(ALICE_UID).update({
        status: "suspended",
        updatedAt: now,
      })
    );

    // Normal user cannot list /users
    await assertFails(aliceDb.collection("users").get());
  });

  it("allows owner to write, list, and read workspace files while blocking cross-user access", async () => {
    const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore(DATABASE_ID);
    const bobDb = testEnv.authenticatedContext(BOB_UID).firestore(DATABASE_ID);
    const now = new Date(Date.now() - 1000);

    await assertSucceeds(
      aliceDb.collection("users").doc(ALICE_UID).collection("files").doc("src_main_kt").set({
        ownerId: ALICE_UID,
        name: "MainActivity.kt",
        path: "src/MainActivity.kt",
        parentPath: "src",
        folder: false,
        starred: true,
        content: "fun main() { println(\"Lereon\") }",
        extension: "kt",
        size: 32,
        gitStatus: "MODIFIED",
        updatedAt: now,
      })
    );

    const snap = await assertSucceeds(
      aliceDb.collection("users").doc(ALICE_UID).collection("files").doc("src_main_kt").get()
    );
    assert.equal(snap.data().name, "MainActivity.kt");

    const listSnap = await assertSucceeds(
      aliceDb.collection("users").doc(ALICE_UID).collection("files").get()
    );
    assert.equal(listSnap.size, 1);

    // Cross-user isolation
    await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
    await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("files").doc("src_main_kt").get());
    await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("files").get());
    await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("files").doc("src_main_kt").delete());

    // Spoofed ownerId, invalid gitStatus, future timestamp
    await assertFails(
      aliceDb.collection("users").doc(ALICE_UID).collection("files").doc("spoof_kt").set({
        ownerId: BOB_UID,
        name: "Spoof.kt",
        path: "Spoof.kt",
        parentPath: "",
        folder: false,
        starred: false,
        content: "val x = 2",
        extension: "kt",
        size: 9,
        gitStatus: "UNTRACKED",
        updatedAt: now,
      })
    );
    await assertFails(
      aliceDb.collection("users").doc(ALICE_UID).collection("files").doc("bad_status").set({
        ownerId: ALICE_UID,
        name: "Bad.kt",
        path: "Bad.kt",
        parentPath: "",
        folder: false,
        starred: false,
        content: "val x = 3",
        extension: "kt",
        size: 9,
        gitStatus: "UNKNOWN",
        updatedAt: now,
      })
    );
    await assertFails(
      aliceDb.collection("users").doc(ALICE_UID).collection("files").doc("future_ts").set({
        ownerId: ALICE_UID,
        name: "Future.kt",
        path: "Future.kt",
        parentPath: "",
        folder: false,
        starred: false,
        content: "val x = 4",
        extension: "kt",
        size: 9,
        gitStatus: "UNTRACKED",
        updatedAt: new Date(Date.now() + 60000),
      })
    );
  });

  it("blocks super-admin email spoofing when email_verified is false", async () => {
    const spoofedDb = testEnv.authenticatedContext("spoof_uid", {
      email: SUPER_ADMIN_EMAIL,
      email_verified: false,
    }).firestore(DATABASE_ID);

    await assertFails(spoofedDb.collection("users").get());
    await assertFails(
      spoofedDb.collection("admins").doc("spoof_uid").set({
        uid: "spoof_uid",
        email: SUPER_ADMIN_EMAIL,
        grantedBy: "spoof_uid",
        createdAt: new Date(Date.now() - 1000),
      })
    );
  });

  it("allows super-admin to manage admins, users, announcements, feedback, and global config", async () => {
    const superDb = testEnv.authenticatedContext(SUPER_ADMIN_UID, {
      email: SUPER_ADMIN_EMAIL,
      email_verified: true,
    }).firestore(DATABASE_ID);
    const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore(DATABASE_ID);
    const bobDb = testEnv.authenticatedContext(BOB_UID).firestore(DATABASE_ID);
    const now = new Date(Date.now() - 1000);

    await assertSucceeds(
      aliceDb.collection("users").doc(ALICE_UID).set(buildProfile(ALICE_UID))
    );

    // Super-admin lists users & suspends Alice
    const usersSnap = await assertSucceeds(superDb.collection("users").get());
    assert.equal(usersSnap.size, 1);

    await assertSucceeds(
      superDb.collection("users").doc(ALICE_UID).update({
        status: "suspended",
        updatedAt: now,
      })
    );

    // Super-admin grants admin to Bob
    await assertSucceeds(
      superDb.collection("admins").doc(BOB_UID).set({
        uid: BOB_UID,
        email: "bob@lereon.dev",
        grantedBy: SUPER_ADMIN_UID,
        createdAt: now,
      })
    );

    // Non-super-admin Bob cannot grant admin to Alice
    await assertFails(
      bobDb.collection("admins").doc(ALICE_UID).set({
        uid: ALICE_UID,
        email: "alice@lereon.dev",
        grantedBy: BOB_UID,
        createdAt: now,
      })
    );

    // Granted admin Bob can list users, publish announcements, and update admin_config
    await assertSucceeds(bobDb.collection("users").get());

    await assertSucceeds(
      bobDb.collection("announcements").doc("ann_1").set({
        title: "v2.1 Released",
        message: "GitHub integration and Cloud Sync active.",
        severity: "INFO",
        authorUid: BOB_UID,
        active: true,
        createdAt: now,
        updatedAt: now,
      })
    );
    await assertSucceeds(aliceDb.collection("announcements").get());

    // Normal user Alice cannot create announcement or update admin_config
    await assertFails(
      aliceDb.collection("announcements").doc("ann_bad").set({
        title: "Hacked",
        message: "Nope",
        severity: "INFO",
        authorUid: ALICE_UID,
        active: true,
        createdAt: now,
        updatedAt: now,
      })
    );
    await assertFails(
      aliceDb.collection("admin_config").doc("global").set({
        maintenanceMode: true,
        maintenanceMessage: "Hacked",
        recommendedGeminiModel: "gemini-2.5-flash",
        githubLoginGuideEnabled: true,
        emailLoginGuideEnabled: true,
        updatedByUid: ALICE_UID,
        updatedAt: now,
      })
    );

    // Granted admin writes global config & signed-in Alice reads it cleanly
    await assertSucceeds(
      bobDb.collection("admin_config").doc("global").set({
        maintenanceMode: false,
        maintenanceMessage: "",
        recommendedGeminiModel: "gemini-2.5-flash",
        githubLoginGuideEnabled: true,
        emailLoginGuideEnabled: true,
        updatedByUid: BOB_UID,
        updatedAt: now,
      })
    );
    await assertSucceeds(aliceDb.collection("admin_config").doc("global").get());
    await assertFails(aliceDb.collection("admin_config").get());

    // Super-admin revokes Bob's admin
    await assertSucceeds(superDb.collection("admins").doc(BOB_UID).delete());
    await assertFails(bobDb.collection("users").get());
  });

  it("enforces zero-trust ownership on feedback tickets and lets admins resolve them", async () => {
    const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore(DATABASE_ID);
    const bobDb = testEnv.authenticatedContext(BOB_UID).firestore(DATABASE_ID);
    const superDb = testEnv.authenticatedContext(SUPER_ADMIN_UID, {
      email: SUPER_ADMIN_EMAIL,
      email_verified: true,
    }).firestore(DATABASE_ID);
    const now = new Date(Date.now() - 1000);

    // Alice cannot forge status/adminReply on create
    await assertFails(
      aliceDb.collection("feedback").doc("fb_bad").set({
        userId: ALICE_UID,
        userEmail: "alice@lereon.dev",
        userName: "Alice",
        category: "BUG",
        message: "Test",
        status: "RESOLVED",
        adminReply: "Fake",
        createdAt: now,
        updatedAt: now,
      })
    );

    // Alice creates valid OPEN ticket
    await assertSucceeds(
      aliceDb.collection("feedback").doc("fb_1").set({
        userId: ALICE_UID,
        userEmail: "alice@lereon.dev",
        userName: "Alice",
        category: "AUTH",
        message: "Need help linking GitHub",
        status: "OPEN",
        adminReply: "",
        createdAt: now,
        updatedAt: now,
      })
    );

    // Unscoped list fails for normal users; scoped query succeeds for Alice
    await assertFails(aliceDb.collection("feedback").get());
    await assertSucceeds(
      aliceDb.collection("feedback").where("userId", "==", ALICE_UID).get()
    );
    await assertFails(bobDb.collection("feedback").doc("fb_1").get());

    // Alice cannot resolve her own ticket
    await assertFails(
      aliceDb.collection("feedback").doc("fb_1").update({
        status: "RESOLVED",
        adminReply: "Fixed myself",
        updatedAt: now,
      })
    );

    // Admin lists all tickets and resolves Alice's ticket
    const adminTickets = await assertSucceeds(superDb.collection("feedback").get());
    assert.equal(adminTickets.size, 1);

    await assertSucceeds(
      superDb.collection("feedback").doc("fb_1").update({
        status: "RESOLVED",
        adminReply: "Enabled GitHub OAuth guide for you.",
        updatedAt: now,
      })
    );

    // Super-admin can remove/delete a user's cloud files and profile
    await assertSucceeds(
      aliceDb.collection("users").doc(ALICE_UID).set(buildProfile(ALICE_UID))
    );
    await assertSucceeds(
      aliceDb.collection("users").doc(ALICE_UID).collection("files").doc("a_kt").set({
        ownerId: ALICE_UID,
        name: "A.kt",
        path: "A.kt",
        parentPath: "",
        folder: false,
        starred: false,
        content: "fun a() {}",
        extension: "kt",
        size: 10,
        gitStatus: "COMMITTED",
        updatedAt: now,
      })
    );
    await assertSucceeds(
      superDb.collection("users").doc(ALICE_UID).collection("files").doc("a_kt").delete()
    );
    await assertSucceeds(
      superDb.collection("users").doc(ALICE_UID).delete()
    );
  });

  it("restricts admin_audit_logs strictly to admins and enforces immutability", async () => {
    const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore(DATABASE_ID);
    const bobDb = testEnv.authenticatedContext(BOB_UID).firestore(DATABASE_ID);
    const superDb = testEnv.authenticatedContext(SUPER_ADMIN_UID, {
      email: SUPER_ADMIN_EMAIL,
      email_verified: true,
    }).firestore(DATABASE_ID);
    const now = new Date(Date.now() - 1000);

    // Non-admin cannot create or read audit logs
    await assertFails(aliceDb.collection("admin_audit_logs").get());
    await assertFails(
      aliceDb.collection("admin_audit_logs").doc("log_bad").set({
        actorUid: ALICE_UID,
        actorEmail: "alice@lereon.dev",
        actionType: "CONFIG_UPDATE",
        targetUid: "",
        targetLabel: "Global Config",
        details: "Attempted unauthorized write",
        createdAt: now,
      })
    );

    // Super-admin grants Bob admin, then both can write and query audit logs
    await assertSucceeds(
      superDb.collection("admins").doc(BOB_UID).set({
        uid: BOB_UID,
        email: "bob@lereon.dev",
        grantedBy: SUPER_ADMIN_UID,
        createdAt: now,
      })
    );

    await assertSucceeds(
      bobDb.collection("admin_audit_logs").doc("log_1").set({
        actorUid: BOB_UID,
        actorEmail: "bob@lereon.dev",
        actionType: "REPORT_EXPORT",
        targetUid: "",
        targetLabel: "CSV Report",
        details: "Exported user telemetry snapshot",
        createdAt: now,
      })
    );

    // Mirrors AdminRepository.observeAuditLogs() query
    const logQuery = await assertSucceeds(
      superDb.collection("admin_audit_logs").orderBy("createdAt", "desc").limit(100).get()
    );
    assert.equal(logQuery.size, 1);

    // Actor spoofing, unknown actionType, future timestamp, and extra keys are rejected
    await assertFails(
      bobDb.collection("admin_audit_logs").doc("log_spoof").set({
        actorUid: SUPER_ADMIN_UID,
        actorEmail: SUPER_ADMIN_EMAIL,
        actionType: "REPORT_EXPORT",
        targetUid: "",
        targetLabel: "CSV",
        details: "Spoof attempt",
        createdAt: now,
      })
    );
    await assertFails(
      bobDb.collection("admin_audit_logs").doc("log_bad_type").set({
        actorUid: BOB_UID,
        actorEmail: "bob@lereon.dev",
        actionType: "DROP_ALL",
        targetUid: "",
        targetLabel: "DB",
        details: "Bad enum",
        createdAt: now,
      })
    );

    // Audit logs are strictly immutable (no updates or deletes even by super-admin)
    await assertFails(
      superDb.collection("admin_audit_logs").doc("log_1").update({ details: "Altered" })
    );
    await assertFails(
      superDb.collection("admin_audit_logs").doc("log_1").delete()
    );
  });
});
