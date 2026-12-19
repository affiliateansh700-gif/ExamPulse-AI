const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_123";
const BOB_UID = "bob_uid_456";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function pastDate(offsetMs = 5000) {
  return new Date(Date.now() - offsetMs);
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

test("Unauthenticated users: cannot read or write any user collections", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const ts = pastDate();

  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("reports").get()
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .set({
        userId: ALICE_UID,
        email: "alice@example.com",
        displayName: "Alice",
        lastActiveAt: ts,
        createdAt: ts,
        updatedAt: ts,
      })
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("sessions")
      .doc("dev_1")
      .set({
        userId: ALICE_UID,
        deviceId: "dev_1",
        deviceName: "Pixel 7",
        sessionToken: "tok_1",
        active: true,
        kickedByDeviceId: "",
        kickedByDeviceName: "",
        lastSeenAt: ts,
        createdAt: ts,
        updatedAt: ts,
      })
  );
});

test("User profile: owner create, partial update, immutable field guards, and cross-user isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = pastDate(20000);

  const profileRef = aliceDb.collection("users").doc(ALICE_UID);
  await assertSucceeds(
    profileRef.set({
      userId: ALICE_UID,
      email: "alice@example.com",
      displayName: "Alice",
      lastActiveAt: created,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    profileRef.update({
      email: "alice.updated@example.com",
      displayName: "Alice Sharma",
      lastActiveAt: pastDate(1000),
      updatedAt: pastDate(1000),
    })
  );

  // Immutable createdAt cannot be altered
  await assertFails(
    profileRef.update({
      createdAt: pastDate(500),
      updatedAt: pastDate(500),
    })
  );

  // Future timestamp rejected
  await assertFails(
    aliceDb
      .collection("users")
      .doc(BOB_UID)
      .set({
        userId: BOB_UID,
        email: "fake@example.com",
        displayName: "Fake",
        lastActiveAt: created,
        createdAt: created,
        updatedAt: created,
      })
  );

  // Cross-user read & write rejected
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({
      displayName: "Hijacked",
      updatedAt: pastDate(500),
    })
  );
  // Delete always denied on profile
  await assertFails(profileRef.delete());
});

test("Device sessions (2-device limit): create, query active==true, batch kick by 3rd device, and guards", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const sessionsCol = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("sessions");
  const ts1 = pastDate(30000);
  const ts2 = pastDate(20000);

  // Device 1 & Device 2 sign in
  await assertSucceeds(
    sessionsCol.doc("dev_1").set({
      userId: ALICE_UID,
      deviceId: "dev_1",
      deviceName: "Redmi Note 10",
      sessionToken: "token_1",
      active: true,
      kickedByDeviceId: "",
      kickedByDeviceName: "",
      lastSeenAt: ts1,
      createdAt: ts1,
      updatedAt: ts1,
    })
  );
  await assertSucceeds(
    sessionsCol.doc("dev_2").set({
      userId: ALICE_UID,
      deviceId: "dev_2",
      deviceName: "Samsung Galaxy M12",
      sessionToken: "token_2",
      active: true,
      kickedByDeviceId: "",
      kickedByDeviceName: "",
      lastSeenAt: ts2,
      createdAt: ts2,
      updatedAt: ts2,
    })
  );

  // Matches Kotlin activeListWatchJob: sessionsCol.whereEqualTo("active", true)
  await assertSucceeds(sessionsCol.where("active", "==", true).get());

  // Device 3 logs in -> batch kicks Device 1 & Device 2 and sets Device 3 active
  const ts3 = pastDate(1000);
  const batch = aliceDb.batch();
  batch.update(sessionsCol.doc("dev_1"), {
    active: false,
    kickedByDeviceId: "dev_3",
    kickedByDeviceName: "Pixel 8a",
    updatedAt: ts3,
  });
  batch.update(sessionsCol.doc("dev_2"), {
    active: false,
    kickedByDeviceId: "dev_3",
    kickedByDeviceName: "Pixel 8a",
    updatedAt: ts3,
  });
  batch.set(sessionsCol.doc("dev_3"), {
    userId: ALICE_UID,
    deviceId: "dev_3",
    deviceName: "Pixel 8a",
    sessionToken: "token_3",
    active: true,
    kickedByDeviceId: "",
    kickedByDeviceName: "",
    lastSeenAt: ts3,
    createdAt: ts3,
    updatedAt: ts3,
  });
  await assertSucceeds(batch.commit());

  // Invalid session: @DocumentId extra "id" key rejected, immutable deviceId update rejected, cross-user rejected
  await assertFails(
    sessionsCol.doc("dev_4").set({
      id: "dev_4",
      userId: ALICE_UID,
      deviceId: "dev_4",
      deviceName: "Extra ID",
      sessionToken: "token_4",
      active: true,
      kickedByDeviceId: "",
      kickedByDeviceName: "",
      lastSeenAt: ts3,
      createdAt: ts3,
      updatedAt: ts3,
    })
  );
  await assertFails(
    sessionsCol.doc("dev_1").update({
      deviceId: "dev_99",
      updatedAt: pastDate(500),
    })
  );
  await assertFails(
    sessionsCol.doc("dev_5").set({
      userId: ALICE_UID,
      deviceId: "dev_5",
      deviceName: "Future Device",
      sessionToken: "token_5",
      active: true,
      kickedByDeviceId: "",
      kickedByDeviceName: "",
      lastSeenAt: new Date(Date.now() + 60000),
      createdAt: ts3,
      updatedAt: ts3,
    })
  );
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("sessions")
      .where("active", "==", true)
      .get()
  );
});

test("Reports & Questions: Kotlin create, testDateMillis/markStatus partial updates, and validation bounds", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = pastDate(15000);
  const reportRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("reports")
    .doc("rep_101");

  await assertSucceeds(
    reportRef.set({
      userId: ALICE_UID,
      title: "AITS Mains Test 04",
      subject: "Physics",
      questionPaperName: "qp.pdf",
      answerKeyName: "ak.pdf",
      totalQuestions: 30,
      correctCount: 20,
      wrongCount: 5,
      skippedCount: 5,
      accuracyPercent: 80.0,
      summaryInsight: "Strong mechanics, revise rotational dynamics.",
      weakTopics: [
        {
          topic: "Rotational Dynamics",
          totalQuestions: 4,
          correctCount: 1,
          wrongCount: 2,
          skippedCount: 1,
          accuracyPercent: 25,
          severity: "CRITICAL",
          mistakePattern: "Moment of inertia sign errors",
          recommendation: "Revise parallel axis theorem",
        },
      ],
      studyPlan: [
        {
          priority: 1,
          title: "Rotational Drill",
          actionDetail: "Solve 20 torque problems",
          estimatedMinutes: 45,
        },
      ],
      aiEngineUsed: "Cloud AI (Server)",
      testDateMillis: 1763769600000,
      clientCreatedAtMillis: 1763770000000,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Partial update mirroring syncReportTestDate
  await assertSucceeds(
    reportRef.update({
      testDateMillis: 1763856000000,
      updatedAt: pastDate(2000),
    })
  );

  // Create & update question under report
  const qRef = reportRef.collection("questions").doc("q_1");
  await assertSucceeds(
    qRef.set({
      userId: ALICE_UID,
      reportId: "rep_101",
      questionNumber: 1,
      questionSummary: "Torque about hinge for uniform rod",
      topic: "Rotational Dynamics",
      difficulty: "Medium",
      officialAnswer: "B",
      markStatus: "WRONG",
      explanation: "Apply tau = I alpha",
      diagramSpec: "",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    qRef.update({
      markStatus: "CORRECT",
      updatedAt: pastDate(1000),
    })
  );

  // Invalid markStatus must fail
  await assertFails(
    qRef.update({
      markStatus: "GUESSED",
      updatedAt: pastDate(500),
    })
  );

  // Out-of-range accuracyPercent must fail
  await assertFails(
    reportRef.update({
      accuracyPercent: 145.0,
      updatedAt: pastDate(500),
    })
  );

  // Immutable clientCreatedAtMillis cannot be modified on update
  await assertFails(
    reportRef.update({
      clientCreatedAtMillis: 12345,
      updatedAt: pastDate(500),
    })
  );

  // Cross-user question read denied
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("reports")
      .doc("rep_101")
      .collection("questions")
      .get()
  );

  // Delete question then report succeeds for owner
  await assertSucceeds(qRef.delete());
  await assertSucceeds(reportRef.delete());
});

test("Chats, Chapter Reviews, and Settings (preferences & chapter_catalog): valid writes and rule guards", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = pastDate(10000);
  const aliceRoot = aliceDb.collection("users").doc(ALICE_UID);

  // Chat message
  const chatRef = aliceRoot.collection("chats").doc("msg_1");
  await assertSucceeds(
    chatRef.set({
      userId: ALICE_UID,
      reportCloudId: "rep_101",
      role: "USER",
      content: "Explain moment of inertia of a hollow sphere",
      engineUsed: "User",
      clientTimestamp: Date.now() - 10000,
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertSucceeds(
    chatRef.update({
      content: "Explain I = (2/3)MR^2",
      engineUsed: "Cloud AI (Gemini)",
      updatedAt: pastDate(500),
    })
  );
  await assertFails(
    aliceRoot.collection("chats").doc("msg_bad_role").set({
      userId: ALICE_UID,
      reportCloudId: "",
      role: "ADMIN",
      content: "Tampered role",
      engineUsed: "Cloud AI",
      clientTimestamp: Date.now() - 5000,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Chapter Review
  const revRef = aliceRoot.collection("chapter_reviews").doc("11_phy_rotation");
  await assertSucceeds(
    revRef.set({
      userId: ALICE_UID,
      chapterId: "11_phy_rotation",
      chapterName: "Rotational Motion",
      classLevel: "11th",
      subject: "Physics",
      weakTopics: ["Rolling without slipping"],
      reviseTopics: ["Pure rolling condition v = wR"],
      practiceQuestionsCount: 25,
      clientUpdatedAt: Date.now() - 5000,
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertSucceeds(
    revRef.update({
      practiceQuestionsCount: 30,
      updatedAt: pastDate(500),
    })
  );
  await assertFails(
    revRef.update({
      chapterId: "tampered_id",
      updatedAt: pastDate(500),
    })
  );

  // Settings: preferences & chapter_catalog
  const prefsRef = aliceRoot.collection("settings").doc("preferences");
  await assertSucceeds(
    prefsRef.set({
      userId: ALICE_UID,
      selectedAiEngine: "Cloud AI",
      customPromptTemplate: "Custom prompt template",
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertSucceeds(
    prefsRef.update({
      selectedAiEngine: "ChatGPT",
      customPromptTemplate: "Updated prompt",
      updatedAt: pastDate(500),
    })
  );

  const catalogRef = aliceRoot.collection("settings").doc("chapter_catalog");
  await assertSucceeds(
    catalogRef.set({
      userId: ALICE_UID,
      customChapters: [
        {
          id: "custom_1",
          name: "Fluid Dynamics",
          classLevel: "11th",
          subject: "Physics",
        },
      ],
      deletedChapterIds: ["12_bio_ecosystem"],
      createdAt: created,
      updatedAt: created,
    })
  );

  // Unknown setting document ID rejected
  await assertFails(
    aliceRoot.collection("settings").doc("admin_flags").set({
      userId: ALICE_UID,
      isAdmin: true,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Default-deny catches arbitrary top-level paths
  await assertFails(
    aliceDb.collection("public_notes").doc("doc1").set({ text: "nope" })
  );
});

test("App release config: signed-in users can get latest_release; list, unauth, and all client writes fail", async () => {
  await testEnv.withSecurityRulesDisabled(async (context) => {
    await context.firestore().collection("app_config").doc("latest_release").set({
      latestVersionCode: 2,
      latestVersionName: "1.1",
      apkUrl: "https://example.com/exampulse-v1.1.apk",
      releaseNotes: "Faster diagram rendering and bug fixes",
      sha256: "",
      fileSizeBytes: 12345678,
      mandatory: false,
      updatedAt: pastDate(2000),
    });
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const unauthDb = testEnv.unauthenticatedContext().firestore();

  // Signed-in get on latest_release succeeds
  await assertSucceeds(aliceDb.collection("app_config").doc("latest_release").get());

  // Unauthenticated get fails
  await assertFails(unauthDb.collection("app_config").doc("latest_release").get());

  // Other doc IDs, list queries, and all client writes fail
  await assertFails(aliceDb.collection("app_config").doc("other_doc").get());
  await assertFails(aliceDb.collection("app_config").get());
  await assertFails(
    aliceDb.collection("app_config").doc("latest_release").set({
      latestVersionCode: 99,
      latestVersionName: "9.9",
      apkUrl: "https://evil.example.com/app.apk",
    })
  );
  await assertFails(
    aliceDb.collection("app_config").doc("latest_release").update({
      apkUrl: "https://evil.example.com/app.apk",
    })
  );
  await assertFails(
    aliceDb.collection("app_config").doc("latest_release").delete()
  );
});
