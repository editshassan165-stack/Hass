const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_hassan_01";
const BOB_UID = "bob_other_02";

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

function pastDate(offsetMs = 5000) {
  return new Date(Date.now() - offsetMs);
}

test("Unauthenticated user cannot read or write any user studio data", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("projects").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Hacker",
      firstVideoApproved: false,
      autoModeEnabled: false,
      automationPaused: false,
      primaryAiProvider: "GEMINI",
      backupAiProvider: "GROQ",
      createdAt: pastDate(),
      updatedAt: pastDate(),
    })
  );
});

test("User profile creation, autoMode guard, and cross-user isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  // Cannot enable autoModeEnabled before firstVideoApproved == true
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Hassan",
      firstVideoApproved: false,
      autoModeEnabled: true,
      automationPaused: false,
      primaryAiProvider: "GEMINI",
      backupAiProvider: "GROQ",
      createdAt: pastDate(),
      updatedAt: pastDate(),
    })
  );

  // Valid initial profile creation
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Hassan",
      email: "hassan@example.com",
      firstVideoApproved: false,
      autoModeEnabled: false,
      automationPaused: false,
      primaryAiProvider: "GEMINI",
      backupAiProvider: "GROQ",
      defaultNiche: "Technology",
      defaultLanguage: "ENGLISH",
      defaultDurationSec: 45,
      defaultResolution: "1080x1920",
      subtitlesEnabled: true,
      ttsVoiceName: "en-us-x-sfg-local",
      ttsSpeed: 1.0,
      musicTrackId: "cyber_pulse",
      musicVolume: 0.25,
      defaultTimezone: "Asia/Karachi",
      dailyUploadLimit: 2,
      scheduleHour: 18,
      scheduleMinute: 0,
      selectedDays: ["MON", "WED", "FRI"],
      youtubeConnected: false,
      youtubeSubscribers: 0,
      youtubeVideoCount: 0,
      youtubeTotalViews: 0,
      createdAt: pastDate(10000),
      updatedAt: pastDate(10000),
    })
  );

  // Bob cannot read or modify Alice's profile
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({
      displayName: "Compromised",
      updatedAt: pastDate(1000),
    })
  );

  // Alice can approve first video and enable autoMode
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      firstVideoApproved: true,
      autoModeEnabled: true,
      updatedAt: pastDate(1000),
    })
  );

  // Ghost field injection fails
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: pastDate(500),
    })
  );
});

test("Video projects create, partial update, terminal UPLOADED lock, and cross-user denial", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const projectRef = aliceDb.collection("users").doc(ALICE_UID).collection("projects").doc("proj_01");

  await assertSucceeds(
    projectRef.set({
      userId: ALICE_UID,
      title: "5 AI Tools Replacing Boring Tasks",
      description: "Automated Shorts description",
      tags: ["ai", "shorts", "tech"],
      hashtags: ["#AI", "#Shorts"],
      niche: "Technology",
      language: "ENGLISH",
      durationSec: 45,
      style: "Fast Facts",
      audience: "Tech Enthusiasts",
      tone: "Energetic",
      topic: "5 AI Tools Replacing Boring Tasks",
      topicNormalized: "5 ai tools replacing boring tasks",
      hook: "Stop doing these 5 tasks manually!",
      scriptText: "Full narration script",
      voiceoverText: "Full narration script",
      scenesJson: "[]",
      thumbnailConcept: "Neon robot at desk",
      thumbnailText: "5 AI TOOLS",
      status: "READY_FOR_REVIEW",
      lastCompletedStep: 9,
      youtubePrivacy: "private",
      views: 0,
      likes: 0,
      comments: 0,
      scheduledAtMillis: 0,
      aiProviderUsed: "GEMINI",
      stockSourceSummary: "Pexels Portrait",
      musicTrackName: "Cyber Pulse",
      approvedByOwner: false,
      createdAt: pastDate(10000),
      updatedAt: pastDate(10000),
    })
  );

  // Bob cannot list or read Alice's projects
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("projects").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("projects").doc("proj_01").get());

  // @DocumentId `id` field in payload must fail
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("projects").doc("proj_bad").set({
      id: "proj_bad",
      userId: ALICE_UID,
      title: "Bad Project",
      niche: "Tech",
      language: "ENGLISH",
      durationSec: 30,
      topic: "Bad",
      topicNormalized: "bad",
      status: "DRAFT",
      approvedByOwner: false,
      createdAt: pastDate(5000),
      updatedAt: pastDate(5000),
    })
  );

  // Approve & transition to UPLOADED
  await assertSucceeds(
    projectRef.update({
      approvedByOwner: true,
      status: "UPLOADED",
      youtubeVideoId: "yt_abc123",
      updatedAt: pastDate(2000),
    })
  );

  // Terminal UPLOADED lock: cannot overwrite scriptText or revert status after upload
  await assertFails(
    projectRef.update({
      status: "DRAFT",
      scriptText: "Tampered",
      updatedAt: pastDate(1000),
    })
  );

  // Terminal UPLOADED analytics refresh succeeds
  await assertSucceeds(
    projectRef.update({
      views: 1420,
      likes: 98,
      comments: 14,
      updatedAt: pastDate(500),
    })
  );
});

test("Topic history, scheduled jobs, and activity logs enforce relational integrity & ownership", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  // Create project first
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("projects").doc("proj_sched").set({
      userId: ALICE_UID,
      title: "Quantum Computing Explained",
      niche: "Science",
      language: "ENGLISH",
      durationSec: 60,
      topic: "Quantum Computing Explained",
      topicNormalized: "quantum computing explained",
      status: "APPROVED",
      approvedByOwner: true,
      createdAt: pastDate(10000),
      updatedAt: pastDate(10000),
    })
  );

  // Topic history create succeeds, update denied
  const topicRef = aliceDb.collection("users").doc(ALICE_UID).collection("topics").doc("topic_1");
  await assertSucceeds(
    topicRef.set({
      userId: ALICE_UID,
      topic: "Quantum Computing Explained",
      topicNormalized: "quantum computing explained",
      niche: "Science",
      language: "ENGLISH",
      projectId: "proj_sched",
      createdAt: pastDate(5000),
    })
  );
  await assertFails(topicRef.update({ topic: "Mutated" }));

  // Scheduled job fails if project does not exist
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("scheduled_jobs").doc("job_orphan").set({
      userId: ALICE_UID,
      projectId: "missing_project",
      projectTitle: "Orphan",
      scheduledAtMillis: Date.now() + 3600000,
      timezone: "Asia/Karachi",
      status: "PENDING",
      attemptCount: 0,
      createdAt: pastDate(5000),
      updatedAt: pastDate(5000),
    })
  );

  // Scheduled job succeeds for existing project
  const jobRef = aliceDb.collection("users").doc(ALICE_UID).collection("scheduled_jobs").doc("job_1");
  await assertSucceeds(
    jobRef.set({
      userId: ALICE_UID,
      projectId: "proj_sched",
      projectTitle: "Quantum Computing Explained",
      scheduledAtMillis: Date.now() + 3600000,
      timezone: "Asia/Karachi",
      status: "PENDING",
      attemptCount: 0,
      createdAt: pastDate(5000),
      updatedAt: pastDate(5000),
    })
  );

  // Activity log create succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("activity_logs").doc("log_1").set({
      userId: ALICE_UID,
      type: "SCHEDULER",
      title: "Upload Scheduled",
      message: "Scheduled for 18:00 Asia/Karachi",
      severity: "INFO",
      projectId: "proj_sched",
      recoverable: true,
      createdAt: pastDate(3000),
    })
  );

  // Bob denied across all subcollections
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("topics").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("scheduled_jobs").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("activity_logs").get());
});
