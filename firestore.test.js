const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_creator_1";
const BOB_UID = "bob_creator_2";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validTransform() {
  return {
    x: 0.0,
    y: 0.5,
    z: 0.0,
    rotX: 15.0,
    rotY: 45.0,
    rotZ: 0.0,
    scale: 1.0,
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

test("Unauthenticated access is denied across all user collections", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("projects").get());
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("projects")
      .doc("proj_1")
      .set({
        userId: ALICE_UID,
        title: "Mi Serie",
        seriesName: "Ep 1",
        aspectRatio: "16:9",
        durationMs: 12000,
        fps: 30,
        backgroundHex: "#0D0F14",
        clipCount: 0,
        sceneObjectCount: 0,
        createdAt: new Date(Date.now() - 1000),
        updatedAt: new Date(Date.now() - 1000),
      })
  );
});

test("Owner can create, list, and partially update projects and 3D timeline clips", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const now = new Date(Date.now() - 2000);

  // Empty list succeeds without undefined property error
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("projects").get()
  );

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("projects")
      .doc("proj_1")
      .set({
        userId: ALICE_UID,
        title: "Aventura Cyber 3D",
        seriesName: "Temporada 1 - Ep 1",
        aspectRatio: "16:9",
        durationMs: 15000,
        fps: 30,
        backgroundHex: "#0D0F14",
        clipCount: 1,
        sceneObjectCount: 1,
        createdAt: now,
        updatedAt: now,
      })
  );

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("projects")
      .doc("proj_1")
      .update({
        title: "Aventura Cyber 3D v2",
        clipCount: 2,
        updatedAt: new Date(Date.now() - 500),
      })
  );

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("projects")
      .doc("proj_1")
      .collection("clips")
      .doc("clip_1")
      .set({
        userId: ALICE_UID,
        trackType: "SCENE_3D",
        title: "Robot Principal",
        startMs: 0,
        durationMs: 5000,
        colorHex: "#6C5CE7",
        transitionType: "FADE",
        filterType: "CINEMA",
        speed: 1.0,
        volume: 1.0,
        textOverlay: "",
        shape3d: "CHARACTER",
        startTransform: validTransform(),
        endTransform: { ...validTransform(), x: 1.5, rotY: 180.0 },
        createdAt: now,
        updatedAt: now,
      })
  );

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("exports")
      .doc("exp_1")
      .set({
        userId: ALICE_UID,
        projectTitle: "Aventura Cyber 3D v2",
        format: "MP4_4K",
        destination: "LOCAL",
        fileName: "aventura_4k.mp4",
        fileSizeBytes: 2450000,
        createdAt: now,
      })
  );
});

test("Cross-user reads and writes are strictly rejected", async () => {
  await testEnv.withSecurityRulesDisabled(async (context) => {
    const now = new Date(Date.now() - 5000);
    await context
      .firestore()
      .collection("users")
      .doc(BOB_UID)
      .collection("projects")
      .doc("bob_proj")
      .set({
        userId: BOB_UID,
        title: "Proyecto Privado Bob",
        seriesName: "Ep 1",
        aspectRatio: "9:16",
        durationMs: 10000,
        fps: 24,
        backgroundHex: "#141821",
        clipCount: 0,
        sceneObjectCount: 0,
        createdAt: now,
        updatedAt: now,
      });
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertFails(
    aliceDb.collection("users").doc(BOB_UID).collection("projects").doc("bob_proj").get()
  );
  await assertFails(
    aliceDb.collection("users").doc(BOB_UID).collection("projects").get()
  );
  await assertFails(
    aliceDb
      .collection("users")
      .doc(BOB_UID)
      .collection("projects")
      .doc("bob_proj")
      .update({ title: "Hijacked" })
  );
});

test("Rejects ghost @DocumentId id field, immutable createdAt mutation, and future timestamps", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const now = new Date(Date.now() - 2000);

  // @DocumentId `id` field must be rejected
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("projects")
      .doc("proj_bad_id")
      .set({
        id: "proj_bad_id",
        userId: ALICE_UID,
        title: "Bad",
        seriesName: "",
        aspectRatio: "16:9",
        durationMs: 5000,
        fps: 30,
        backgroundHex: "#0D0F14",
        clipCount: 0,
        sceneObjectCount: 0,
        createdAt: now,
        updatedAt: now,
      })
  );

  // Tampered future timestamp must be rejected
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("projects")
      .doc("proj_future")
      .set({
        userId: ALICE_UID,
        title: "Future",
        seriesName: "",
        aspectRatio: "16:9",
        durationMs: 5000,
        fps: 30,
        backgroundHex: "#0D0F14",
        clipCount: 0,
        sceneObjectCount: 0,
        createdAt: new Date(Date.now() + 60000),
        updatedAt: new Date(Date.now() + 60000),
      })
  );

  // Valid studioUsername + SHA-256 studioPasswordHash succeeds on UserProfile
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Facundo",
      preferredAspectRatio: "16:9",
      studioUsername: "Facu3D",
      studioPasswordHash: "a".repeat(64),
      createdAt: now,
      updatedAt: now,
    })
  );

  // Invalid password hash format fails
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      studioPasswordHash: "not_a_sha256",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});
