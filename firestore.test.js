const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_dev_123";
const BOB_UID = "bob_dev_456";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validReviewPayload(uid, overrides = {}) {
  const now = new Date(Date.now() - 2000);
  return {
    userId: uid,
    repoFullName: "square/okhttp",
    prNumber: 8421,
    title: "Optimize HTTP/2 header frame parsing",
    sourceUrl: "https://github.com/square/okhttp/pull/8421",
    summary: "Reduces byte buffer allocations during HPACK decoding and adds bounds guards.",
    qualityScore: 88,
    securityScore: 92,
    riskLevel: "LOW",
    additions: 120,
    deletions: 45,
    filesChanged: 4,
    diffSnippet: "@@ -10,4 +10,6 @@\n+val buffer = ByteArray(1024)",
    securityCount: 1,
    refactorCount: 2,
    perfCount: 2,
    bookmarked: false,
    notes: "Looks solid after buffer pool rename.",
    findings: [
      {
        title: "Cleartext URL literal",
        severity: "MEDIUM",
        category: "NETWORK_WEBVIEW",
        filePath: "HttpClient.kt",
        lineHint: "L42",
        description: "Found http:// endpoint in test helper.",
        remediation: "Use https:// or restrict to localhost.",
        source: "STATIC_SCANNER",
      },
    ],
    refactors: [
      {
        title: "Rename single-letter loop variable",
        category: "VARIABLE_NAMING",
        impact: "MEDIUM",
        filePath: "Hpack.kt",
        explanation: "Use headerIndex instead of x for clarity.",
        beforeCode: "for (x in 0 until count)",
        afterCode: "for (headerIndex in 0 until count)",
      },
    ],
    performanceTips: ["Reuse pooled Okio Buffer inside hot decoding loop."],
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

function validRepoPayload(uid, overrides = {}) {
  const now = new Date(Date.now() - 2000);
  return {
    userId: uid,
    owner: "square",
    name: "okhttp",
    fullName: "square/okhttp",
    defaultBranch: "master",
    description: "Square HTTP client for Android and Java.",
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

function validChatPayload(uid, overrides = {}) {
  return {
    userId: uid,
    role: "user",
    text: "How can I fix the SQL injection risk in UserDao.kt?",
    contextTitle: "square/okhttp #8421",
    createdAt: new Date(Date.now() - 2000),
    ...overrides,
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

// --- UNAUTHENTICATED ACCESS DENIAL ---

test("Unauthenticated user: denied read/write on reviews, tracked_repos, chat_messages", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();

  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("reviews").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("reviews").doc("rev_1").set(validReviewPayload(ALICE_UID))
  );
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("tracked_repos").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("chat_messages").get());
});

// --- CODE REVIEWS CRUD & SECURITY BOUNDS ---

test("Authenticated owner: valid Kotlin review create, list, partial updates, and delete succeed", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const reviewsRef = aliceDb.collection("users").doc(ALICE_UID).collection("reviews");

  // List empty subcollection (mirrors observeReviews())
  await assertSucceeds(reviewsRef.get());

  // Create review (NO @DocumentId `id` field)
  await assertSucceeds(reviewsRef.doc("rev_1").set(validReviewPayload(ALICE_UID)));

  // List & get own review
  await assertSucceeds(reviewsRef.get());
  await assertSucceeds(reviewsRef.doc("rev_1").get());

  // Partial update: toggle bookmark
  await assertSucceeds(
    reviewsRef.doc("rev_1").update({
      bookmarked: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Partial update: edit notes
  await assertSucceeds(
    reviewsRef.doc("rev_1").update({
      notes: "Approved after fixing SQL parameterization.",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Partial update: attach search grounding advisory
  await assertSucceeds(
    reviewsRef.doc("rev_1").update({
      groundingSummary: "Verified against OWASP MASVS-STORAGE-1.",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Delete own review
  await assertSucceeds(reviewsRef.doc("rev_1").delete());
});

test("Code reviews: rejects shadow fields, @DocumentId id field, immutable changes, future timestamps, invalid enum", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const reviewsRef = aliceDb.collection("users").doc(ALICE_UID).collection("reviews");

  // Reject @DocumentId `id` field in create payload
  await assertFails(
    reviewsRef.doc("rev_with_id").set(validReviewPayload(ALICE_UID, { id: "rev_with_id" }))
  );

  // Reject ghost/shadow field
  await assertFails(
    reviewsRef.doc("rev_ghost").set(validReviewPayload(ALICE_UID, { isAdminApproved: true }))
  );

  // Reject invalid riskLevel enum
  await assertFails(
    reviewsRef.doc("rev_bad_risk").set(validReviewPayload(ALICE_UID, { riskLevel: "EXTREME" }))
  );

  // Reject future timestamp
  await assertFails(
    reviewsRef.doc("rev_future").set(validReviewPayload(ALICE_UID, { createdAt: new Date(Date.now() + 60000) }))
  );

  // Reject spoofed userId
  await assertFails(
    reviewsRef.doc("rev_spoof").set(validReviewPayload(BOB_UID))
  );

  // Seed valid doc for update checks
  await assertSucceeds(reviewsRef.doc("rev_1").set(validReviewPayload(ALICE_UID)));

  // Reject mutating immutable createdAt
  await assertFails(
    reviewsRef.doc("rev_1").update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject mutating score directly via update
  await assertFails(
    reviewsRef.doc("rev_1").update({
      qualityScore: 100,
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

// --- CROSS-USER ISOLATION ---

test("Cross-user isolation: Alice cannot read, update, or delete Bob's reviews, repos, or chat", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const adminDb = ctx.firestore();
    await adminDb.collection("users").doc(BOB_UID).collection("reviews").doc("bob_rev").set(validReviewPayload(BOB_UID));
    await adminDb.collection("users").doc(BOB_UID).collection("tracked_repos").doc("bob_repo").set(validRepoPayload(BOB_UID));
    await adminDb.collection("users").doc(BOB_UID).collection("chat_messages").doc("bob_msg").set(validChatPayload(BOB_UID));
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();

  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("reviews").get());
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("reviews").doc("bob_rev").get());
  await assertFails(
    aliceDb.collection("users").doc(BOB_UID).collection("reviews").doc("bob_rev").update({
      bookmarked: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("reviews").doc("bob_rev").delete());

  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("tracked_repos").get());
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("chat_messages").get());
});

// --- TRACKED REPOS & CHAT MESSAGES ---

test("Tracked repos: owner CRUD succeeds and rejects invalid payloads", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const reposRef = aliceDb.collection("users").doc(ALICE_UID).collection("tracked_repos");

  await assertSucceeds(reposRef.doc("square_okhttp").set(validRepoPayload(ALICE_UID)));
  await assertSucceeds(reposRef.get());
  await assertSucceeds(
    reposRef.doc("square_okhttp").update({
      description: "Updated description",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    reposRef.doc("square_okhttp").update({
      fullName: "evil/hijack",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertSucceeds(reposRef.doc("square_okhttp").delete());
});

test("Chat messages: owner create, list, delete succeed; update is forbidden", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const chatRef = aliceDb.collection("users").doc(ALICE_UID).collection("chat_messages");

  await assertSucceeds(chatRef.doc("msg_1").set(validChatPayload(ALICE_UID)));
  await assertSucceeds(chatRef.doc("msg_2").set(validChatPayload(ALICE_UID, { role: "model", text: "Use parameterized Room queries." })));
  await assertSucceeds(chatRef.get());

  // Invalid role rejected
  await assertFails(chatRef.doc("msg_bad").set(validChatPayload(ALICE_UID, { role: "system" })));

  // Updates forbidden on chat messages
  await assertFails(chatRef.doc("msg_1").update({ text: "Tampered history" }));

  // Delete allowed
  await assertSucceeds(chatRef.doc("msg_1").delete());
});
