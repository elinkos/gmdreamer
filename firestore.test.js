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

function validCreatePayload(uid) {
  const now = new Date(Date.now() - 5000);
  return {
    userId: uid,
    title: "Neon Dungeon Knight",
    description: "Godot 4 2D platformer with TileMap and Shader",
    orientation: "landscape",
    engineType: "godot4",
    code: "extends CharacterBody2D\nfunc _physics_process(delta):\n  pass",
    shaderCode: "shader_type canvas_item;\nvoid fragment() { COLOR = texture(TEXTURE, UV); }",
    sceneJson: "{\"world\":{\"gravity\":960},\"nodes\":[]}",
    aiSummary: "Initial Godot 4 2D template generated",
    tunableParams: [
      { key: "moveSpeed", label: "移动速度", min: 80, max: 400, step: 10, value: 210 }
    ],
    sprites: [
      { id: "hero", name: "hero", size: 16, palette: ["#38BDF8"], rows: ["................"] }
    ],
    createdAt: now,
    updatedAt: now,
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

test("Unauthenticated user cannot list, read, or write projects", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("projects").get()
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("projects")
      .doc("proj_1")
      .set(validCreatePayload(ALICE_UID))
  );
});

test("Authenticated owner can create, list, partially update, and delete own project", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const projectsRef = aliceDb.collection("users").doc(ALICE_UID).collection("projects");

  // List even when empty must succeed
  await assertSucceeds(projectsRef.get());

  // Create valid project (no @DocumentId `id` field in payload)
  await assertSucceeds(projectsRef.doc("proj_1").set(validCreatePayload(ALICE_UID)));

  // Partial update preserving createdAt and userId
  await assertSucceeds(
    projectsRef.doc("proj_1").update({
      title: "Neon Space Defender v2",
      code: "function onUpdate(dt) { player.x += 1; }",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // List populated collection
  await assertSucceeds(projectsRef.get());

  // Delete own project
  await assertSucceeds(projectsRef.doc("proj_1").delete());
});

test("Authenticated user cannot access or mutate another user's project", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx
      .firestore()
      .collection("users")
      .doc(BOB_UID)
      .collection("projects")
      .doc("bob_proj")
      .set(validCreatePayload(BOB_UID));
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobProjects = aliceDb.collection("users").doc(BOB_UID).collection("projects");

  await assertFails(bobProjects.get());
  await assertFails(bobProjects.doc("bob_proj").get());
  await assertFails(bobProjects.doc("bob_proj").update({ title: "Hijacked" }));
  await assertFails(bobProjects.doc("bob_proj").delete());
  await assertFails(bobProjects.doc("new_proj").set(validCreatePayload(ALICE_UID)));
});

test("Rejects shadow ghost fields, @DocumentId id field, immutable field mutations, and invalid types", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const projectsRef = aliceDb.collection("users").doc(ALICE_UID).collection("projects");

  await assertSucceeds(projectsRef.doc("proj_valid").set(validCreatePayload(ALICE_UID)));

  // Reject ghost field on create
  await assertFails(
    projectsRef.doc("proj_ghost").set({
      ...validCreatePayload(ALICE_UID),
      isAdmin: true,
    })
  );

  // Reject storing `@DocumentId` `id` inside document body
  await assertFails(
    projectsRef.doc("proj_with_id").set({
      ...validCreatePayload(ALICE_UID),
      id: "proj_with_id",
    })
  );

  // Reject invalid orientation enum
  await assertFails(
    projectsRef.doc("proj_bad_orient").set({
      ...validCreatePayload(ALICE_UID),
      orientation: "diagonal",
    })
  );

  // Reject future timestamp
  await assertFails(
    projectsRef.doc("proj_future").set({
      ...validCreatePayload(ALICE_UID),
      createdAt: new Date(Date.now() + 60000),
    })
  );

  // Reject mutating createdAt or userId on update
  await assertFails(
    projectsRef.doc("proj_valid").update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    projectsRef.doc("proj_valid").update({
      userId: BOB_UID,
      updatedAt: new Date(Date.now() - 500),
    })
  );
});
