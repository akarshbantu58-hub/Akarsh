const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_101";
const BOB_UID = "bob_uid_202";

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

function validUserProfile(uid, ts) {
  return {
    userId: uid,
    displayName: "Alice Dev",
    darkMode: true,
    mouseInputMode: "TOUCHPAD",
    qemuFirmwareInstalled: false,
    qemuFirmwareVersion: "",
    createdAt: ts,
    updatedAt: ts,
  };
}

function validVmProfile(uid, ts) {
  return {
    userId: uid,
    name: "Windows 11 Lite x64",
    cpuCores: 2,
    ramMb: 1536,
    diskSizeGb: 24,
    diskFormat: "qcow2",
    bootDevice: "CDROM_FIRST",
    firmware: "UEFI",
    resolution: "R1024X768",
    graphics: "STD_VGA",
    audioAdapter: "NONE",
    networkAdapter: "USER_E1000",
    isoDisplayName: "Win11_Lite_x64.iso",
    isoSizeBytes: 3200000000,
    createdAt: ts,
    updatedAt: ts,
  };
}

test("Unauthenticated user: denied on all collections", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const ts = new Date(Date.now() - 2000);

  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).set(validUserProfile(ALICE_UID, ts))
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("vm_profiles").get()
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("crash_reports").get()
  );
});

test("UserProfile: owner create & partial update succeed; ghost fields & cross-user fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 10000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set(validUserProfile(ALICE_UID, created))
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      qemuFirmwareInstalled: true,
      qemuFirmwareVersion: "edk2-ovmf-2026",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Immutable createdAt cannot change
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Shadow update with ghost field rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Cross-user read/write rejected
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({
      displayName: "Hijacked",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("CloudVmProfile: Kotlin-mirrored create, update, list succeed; invalid RAM or extra id field fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 10000);

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("vm_profiles")
      .doc("vm_1")
      .set(validVmProfile(ALICE_UID, created))
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("vm_profiles").get()
  );

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("vm_profiles")
      .doc("vm_1")
      .update({
        ramMb: 2048,
        updatedAt: new Date(Date.now() - 1000),
      })
  );

  // Reject RAM out of bounds (> 8192)
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("vm_profiles")
      .doc("vm_bad_ram")
      .set({ ...validVmProfile(ALICE_UID, created), ramMb: 65536 })
  );

  // Reject @DocumentId 'id' inside payload
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("vm_profiles")
      .doc("vm_extra_id")
      .set({ ...validVmProfile(ALICE_UID, created), id: "vm_extra_id" })
  );

  // Reject tampered future timestamp
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("vm_profiles")
      .doc("vm_future")
      .set(validVmProfile(ALICE_UID, new Date(Date.now() + 120000)))
  );

  // Cross-user list & get rejected
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("vm_profiles").get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("vm_profiles").doc("vm_1").get()
  );
});

test("CloudCrashReport & CloudVmActivity: append-only owner writes succeed; updates & cross-user fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = new Date(Date.now() - 3000);

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("crash_reports")
      .doc("rep_1")
      .set({
        userId: ALICE_UID,
        title: "QEMU Runtime Not Packaged",
        errorMessage: "libqemu_system_x86_64.so missing",
        exceptionType: "QemuBinaryMissingException",
        appVersion: "1.0.0 (1)",
        androidVersion: "Android 16 (API 36)",
        deviceModel: "Samsung SM-X110",
        vmConfigSummary: "Name=Win11 Lite, RAM=1536MB",
        qemuLogs: "[12:00:00] Checking runtime...",
        createdAt: ts,
      })
  );

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("vm_activity")
      .doc("act_1")
      .set({
        userId: ALICE_UID,
        title: "Firmware Installed",
        detail: "OVMF UEFI firmware verified",
        status: "STOPPED",
        createdAt: ts,
      })
  );

  // Append-only: updates must fail
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("crash_reports")
      .doc("rep_1")
      .update({ title: "Tampered" })
  );
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("vm_activity")
      .doc("act_1")
      .update({ status: "RUNNING" })
  );

  // Cross-user access denied
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("crash_reports").get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("vm_activity").get()
  );
});
