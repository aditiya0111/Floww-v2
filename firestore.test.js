const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_flow_01";
const BOB_UID = "bob_flow_02";
const ADMIN_UID = "admin_flow_99";
const ADMIN_EMAIL = "bca167430@gmail.com";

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

function sampleProject(uid, ts) {
  return {
    userId: uid,
    title: "Film Neon Jakarta",
    aspectRatio: "16:9",
    defaultModel: "gemini-nano-banana-2.1",
    stylePreset: "Anamorphic 35mm",
    notes: "Trailer pendek atmosfer hujan malam.",
    createdAt: ts,
    updatedAt: ts,
  };
}

function sampleShot(uid, projectId, ts) {
  return {
    userId: uid,
    projectId,
    title: "Shot 01 - Establishing",
    prompt: "Sudut lebar jalanan malam hujan dengan refleksi neon cyan",
    mode: "TEXT_TO_SCENE",
    modelName: "gemini-nano-banana-2.1",
    aspectRatio: "16:9",
    cameraMotion: "SLOW_ZOOM_IN",
    durationSec: 5,
    trimStartMs: 0,
    trimEndMs: 5000,
    orderIndex: 0,
    onTimeline: true,
    ingredientTags: ["nara", "jakarta_malam"],
    thumbnailResKey: "hero",
    versionNumber: 1,
    createdAt: ts,
    updatedAt: ts,
  };
}

test("Unauthenticated users cannot read or write any Flow Studio collections", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  const ts = new Date(Date.now() - 2000);

  await assertFails(unauth.collection("users").doc(ALICE_UID).collection("projects").get());
  await assertFails(unauth.collection("user_profiles").get());
  await assertFails(unauth.collection("admins").get());
  await assertFails(unauth.collection("studio_config").doc("global").get());
  await assertFails(
    unauth.collection("users").doc(ALICE_UID).collection("projects").doc("proj_1").set(sampleProject(ALICE_UID, ts))
  );
});

test("Owner can create, list, partially update, and delete projects; ghost keys & bad timestamps rejected", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 5000);
  const projectsRef = alice.collection("users").doc(ALICE_UID).collection("projects");

  await assertSucceeds(projectsRef.get());
  await assertSucceeds(projectsRef.doc("proj_1").set(sampleProject(ALICE_UID, created)));
  await assertSucceeds(
    projectsRef.doc("proj_1").update({
      title: "Film Neon Jakarta v2",
      stylePreset: "Cyber Noir",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    projectsRef.doc("proj_2").set({ ...sampleProject(ALICE_UID, created), isAdmin: true })
  );
  await assertFails(
    projectsRef.doc("proj_3").set({ ...sampleProject(ALICE_UID, created), id: "proj_3" })
  );
  await assertFails(
    projectsRef.doc("proj_1").update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    projectsRef.doc("proj_future").set(sampleProject(ALICE_UID, new Date(Date.now() + 60000)))
  );
  await assertSucceeds(projectsRef.doc("proj_1").delete());
});

test("Shots enforce projectId parity, trim bounds, orderIndex, and cross-user isolation", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 5000);
  const shotsRef = alice
    .collection("users")
    .doc(ALICE_UID)
    .collection("projects")
    .doc("proj_1")
    .collection("shots");

  await assertSucceeds(shotsRef.doc("shot_1").set(sampleShot(ALICE_UID, "proj_1", created)));
  await assertSucceeds(shotsRef.orderBy("orderIndex", "asc").get());
  await assertSucceeds(
    shotsRef.doc("shot_1").update({
      trimStartMs: 500,
      trimEndMs: 4200,
      cameraMotion: "PAN_RIGHT",
      onTimeline: false,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    shotsRef.doc("shot_1").update({
      trimStartMs: 4500,
      trimEndMs: 4000,
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(shotsRef.doc("shot_bad_proj").set(sampleShot(ALICE_UID, "other_proj", created)));

  const bobShotsRef = bob
    .collection("users")
    .doc(ALICE_UID)
    .collection("projects")
    .doc("proj_1")
    .collection("shots");
  await assertFails(bobShotsRef.doc("shot_1").get());
  await assertFails(bobShotsRef.doc("shot_1").update({ title: "Hacked" }));
});

function sampleUserProfile(uid, email, displayName, ts, overrides = {}) {
  return {
    userId: uid,
    email,
    displayName,
    planStatus: "GRATIS",
    totalVideoGratis: 0,
    videoHariIni: 0,
    videoMingguIni: 0,
    videoBulanIni: 0,
    lastDayKey: "2026-12-28",
    lastWeekKey: "2026-W52",
    lastMonthKey: "2026-12",
    lastLoginAt: ts,
    createdAt: ts,
    ...overrides,
  };
}

test("Admin security: spoofed unverified email and regular users are strictly denied", async () => {
  const ts = new Date(Date.now() - 3000);
  const alice = testEnv.authenticatedContext(ALICE_UID, {
    email: "alice@example.com",
    email_verified: true,
  }).firestore();
  const spoofedAdmin = testEnv.authenticatedContext("spoof_uid", {
    email: ADMIN_EMAIL,
    email_verified: false,
  }).firestore();

  // Regular user cannot self-assign role or start with PRO plan
  await assertFails(
    alice.collection("user_profiles").doc(ALICE_UID).set({
      ...sampleUserProfile(ALICE_UID, "alice@example.com", "Alice", ts),
      role: "admin",
    })
  );
  await assertFails(
    alice.collection("user_profiles").doc(ALICE_UID).set(
      sampleUserProfile(ALICE_UID, "alice@example.com", "Alice", ts, { planStatus: "BULANAN PRO" })
    )
  );
  // Valid GRATIS init succeeds
  await assertSucceeds(
    alice.collection("user_profiles").doc(ALICE_UID).set(
      sampleUserProfile(ALICE_UID, "alice@example.com", "Alice", ts)
    )
  );
  // Owner CANNOT self-upgrade planStatus
  await assertFails(
    alice.collection("user_profiles").doc(ALICE_UID).update({
      planStatus: "PREMIUM Veo",
      lastLoginAt: ts,
    })
  );
  // Owner CAN increment quota by +1 on same day
  await assertSucceeds(
    alice.collection("user_profiles").doc(ALICE_UID).update({
      totalVideoGratis: 1,
      videoHariIni: 1,
      videoMingguIni: 1,
      videoBulanIni: 1,
      lastLoginAt: ts,
    })
  );
  // Owner CANNOT decrease totalVideoGratis or reset counter on same day
  await assertFails(
    alice.collection("user_profiles").doc(ALICE_UID).update({
      totalVideoGratis: 0,
      videoHariIni: 0,
      lastLoginAt: ts,
    })
  );
  // Owner CAN roll over videoHariIni when advancing to a strictly newer day key
  await assertSucceeds(
    alice.collection("user_profiles").doc(ALICE_UID).update({
      totalVideoGratis: 2,
      videoHariIni: 1,
      videoMingguIni: 2,
      videoBulanIni: 2,
      lastDayKey: "2026-12-29",
      lastLoginAt: ts,
    })
  );
  // Owner CANNOT exceed GRATIS daily limit (1/day) even via +1 increment
  await assertFails(
    alice.collection("user_profiles").doc(ALICE_UID).update({
      totalVideoGratis: 3,
      videoHariIni: 2,
      videoMingguIni: 3,
      videoBulanIni: 3,
      lastLoginAt: ts,
    })
  );
  // Owner CAN use 3rd free video on a newer day
  await assertSucceeds(
    alice.collection("user_profiles").doc(ALICE_UID).update({
      totalVideoGratis: 3,
      videoHariIni: 1,
      videoMingguIni: 3,
      videoBulanIni: 3,
      lastDayKey: "2026-12-30",
      lastLoginAt: ts,
    })
  );
  // Owner CANNOT exceed GRATIS total cap (3 lifetime) even on a new day
  await assertFails(
    alice.collection("user_profiles").doc(ALICE_UID).update({
      totalVideoGratis: 4,
      videoHariIni: 1,
      videoMingguIni: 4,
      videoBulanIni: 4,
      lastDayKey: "2026-12-31",
      lastLoginAt: ts,
    })
  );
  // Owner CANNOT rewind day key backward to cheat daily limit
  await assertFails(
    alice.collection("user_profiles").doc(ALICE_UID).update({
      videoHariIni: 0,
      lastDayKey: "2026-12-20",
      lastLoginAt: ts,
    })
  );

  await assertFails(alice.collection("user_profiles").get());
  await assertFails(alice.collection("admins").get());
  await assertFails(
    alice.collection("admins").doc(ALICE_UID).set({
      uid: ALICE_UID,
      label: "Self-promo",
      addedBy: ALICE_UID,
      createdAt: ts,
    })
  );
  await assertFails(
    alice.collection("studio_config").doc("global").set({
      defaultModel: "gemini-nano-banana-2.1",
      defaultStylePreset: "Cyber Noir",
      announcement: "Hacked!",
      maintenanceEnabled: true,
      updatedBy: ALICE_UID,
      updatedAt: ts,
    })
  );

  // Email spoofing test (email matches admin, email_verified === false) MUST FAIL
  await assertFails(spoofedAdmin.collection("user_profiles").get());
  await assertFails(spoofedAdmin.collection("admins").get());
  await assertFails(
    spoofedAdmin.collection("studio_config").doc("global").set({
      defaultModel: "gemini-nano-banana-2.1",
      defaultStylePreset: "Cyber Noir",
      announcement: "Spoof!",
      maintenanceEnabled: true,
      updatedBy: "spoof_uid",
      updatedAt: ts,
    })
  );

  // Regular user CAN read /studio_config/global and own /admins/{uid} status
  await assertSucceeds(alice.collection("admins").doc(ALICE_UID).get());
  await assertSucceeds(alice.collection("studio_config").doc("global").get());
});

test("Verified admin can upgrade user planStatus, manage /admins, /studio_config/global, and list /user_profiles", async () => {
  const ts = new Date(Date.now() - 3000);
  const admin = testEnv.authenticatedContext(ADMIN_UID, {
    email: ADMIN_EMAIL,
    email_verified: true,
  }).firestore();
  const alice = testEnv.authenticatedContext(ALICE_UID, {
    email: "alice@example.com",
    email_verified: true,
  }).firestore();

  await assertSucceeds(
    alice.collection("user_profiles").doc(ALICE_UID).set(
      sampleUserProfile(ALICE_UID, "alice@example.com", "Alice", ts)
    )
  );

  // Verified admin lists users and upgrades Alice to BULANAN PRO and PREMIUM Veo
  await assertSucceeds(admin.collection("user_profiles").get());
  await assertSucceeds(
    admin.collection("user_profiles").doc(ALICE_UID).update({
      planStatus: "BULANAN PRO",
      lastLoginAt: ts,
    })
  );
  await assertSucceeds(
    admin.collection("user_profiles").doc(ALICE_UID).update({
      planStatus: "PREMIUM Veo",
      videoHariIni: 0,
      lastLoginAt: ts,
    })
  );

  // Verified admin updates global studio config
  await assertSucceeds(
    admin.collection("studio_config").doc("global").set({
      defaultModel: "gemini-3-pro-image",
      defaultStylePreset: "Cyber Noir",
      announcement: "Pembaruan model studio aktif!",
      maintenanceEnabled: false,
      updatedBy: ADMIN_UID,
      updatedAt: ts,
    })
  );

  // Verified admin promotes Alice into /admins
  await assertSucceeds(
    admin.collection("admins").doc(ALICE_UID).set({
      uid: ALICE_UID,
      label: "Alice Co-Admin",
      addedBy: ADMIN_UID,
      createdAt: ts,
    })
  );

  await assertSucceeds(alice.collection("user_profiles").get());
  await assertSucceeds(alice.collection("admins").get());
  await assertSucceeds(admin.collection("admins").doc(ALICE_UID).delete());
});
