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
    firestore: { rules, host: emulatorHost, port: emulatorPort },
  });
});

after(async () => {
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  if (testEnv) await testEnv.clearFirestore();
});

test("Unauthenticated user cannot read or write user accounts or profiles", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const now = new Date(Date.now() - 1000);
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("profiles").get()
  );
});

test("Owner can create/update account, multiple profiles, library, and progress", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);
  const updated = new Date(Date.now() - 1000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Ayush Ranjan",
      photoUrl: "https://example.com/avatar.jpg",
      activeProfileId: "profile_main",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      activeProfileId: "profile_kids",
      updatedAt: updated,
    })
  );

  // Create profile with base64 jpeg avatar data URI
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("profiles")
      .doc("profile_main")
      .set({
        userId: ALICE_UID,
        name: "Ayush",
        avatarData: "data:image/jpeg;base64,/9j/4AAQSkZJRg==",
        accentColorHex: "#E5E7EB",
        kidsProfile: false,
        createdAt: created,
        updatedAt: created,
      })
  );

  // Create profile with realistic 45 KB base64 jpeg avatar data URI
  const largeJpegAvatar = "data:image/jpeg;base64," + "A".repeat(45000);
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("profiles")
      .doc("profile_photo")
      .set({
        userId: ALICE_UID,
        name: "Photo",
        avatarData: largeJpegAvatar,
        accentColorHex: "#60A5FA",
        kidsProfile: false,
        createdAt: created,
        updatedAt: created,
      })
  );

  // List own profiles succeeds even on subcollection
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("profiles").get()
  );

  // Save library item
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("profiles")
      .doc("profile_main")
      .collection("library")
      .doc("subj_101")
      .set({
        userId: ALICE_UID,
        profileId: "profile_main",
        subjectId: "subj_101",
        detailPath: "inception-101",
        title: "Inception",
        posterUrl: "https://example.com/p.jpg",
        backdropUrl: "",
        releaseYear: "2010",
        rating: "8.8",
        categoryValue: 1,
        genresCsv: "Sci-Fi,Action",
        inWatchlist: true,
        favorite: false,
        addedAtMs: Date.now(),
        createdAt: created,
        updatedAt: created,
      })
  );

  // Save watch progress
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("profiles")
      .doc("profile_main")
      .collection("progress")
      .doc("subj_101_0_0")
      .set({
        userId: ALICE_UID,
        profileId: "profile_main",
        progressKey: "subj_101:0:0",
        subjectId: "subj_101",
        detailPath: "inception-101",
        title: "Inception",
        posterUrl: "https://example.com/p.jpg",
        backdropUrl: "",
        categoryValue: 1,
        season: 0,
        episode: 0,
        positionMs: 120000,
        durationMs: 8880000,
        lastWatchedAtMs: Date.now(),
        completed: false,
        createdAt: created,
        updatedAt: created,
      })
  );
});

test("Cross-user access, ghost fields, unsafe avatars, and future timestamps are rejected", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 10000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("profiles").doc("p1").set({
      userId: ALICE_UID,
      name: "Main",
      avatarData: "",
      accentColorHex: "#FFFFFF",
      kidsProfile: false,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Cross-user read & write denied
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("profiles").get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("profiles").doc("p1").update({
      name: "Hijacked",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Unsafe avatar scheme denied
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("profiles").doc("p2").set({
      userId: ALICE_UID,
      name: "Bad",
      avatarData: "javascript:alert(1)",
      accentColorHex: "#FFFFFF",
      kidsProfile: false,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Ghost field & @DocumentId `id` field denied
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("profiles").doc("p3").set({
      id: "p3",
      userId: ALICE_UID,
      name: "ExtraId",
      avatarData: "",
      kidsProfile: false,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Immutable createdAt mutation denied
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("profiles").doc("p1").update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Future timestamp denied
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("profiles").doc("p4").set({
      userId: ALICE_UID,
      name: "Future",
      avatarData: "",
      kidsProfile: false,
      createdAt: new Date(Date.now() + 60000),
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  // Listing root users collection is forbidden
  await assertFails(aliceDb.collection("users").get());
});
