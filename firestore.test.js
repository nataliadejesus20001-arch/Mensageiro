const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_01";
const BOB_UID = "bob_uid_02";
const EVE_UID = "eve_uid_03";
const ADMIN_UID = "admin_uid_01";
const ADMIN_EMAIL = "nataliadejesus20001@gmail.com";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function pastDate(offsetMs = 5000) {
  return new Date(Date.now() - offsetMs);
}

function makeUserPayload(uid, email, overrides = {}) {
  const ts = pastDate(10000);
  return {
    userId: uid,
    email,
    displayName: "Ana Silva",
    username: "anasilva",
    bio: "Privacidade em primeiro lugar",
    phoneNumber: "+5511999990001",
    phoneVerified: false,
    verifiedBadge: false,
    avatarColorHex: "#10B981",
    publicKeyBase64: "MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEA1234567890",
    safetyFingerprint: "4F9A-82C1-E7B3-90D2",
    role: "user",
    status: "active",
    pushEnabled: true,
    readReceiptsEnabled: true,
    autoBackupEnabled: true,
    backupFrequency: "daily",
    backupIncludeMedia: false,
    backupWifiOnly: true,
    createdAt: ts,
    updatedAt: ts,
    ...overrides,
  };
}

function makeDirectoryPayload(uid, overrides = {}) {
  const ts = pastDate(10000);
  return {
    userId: uid,
    displayName: "Ana Silva",
    username: "anasilva",
    bio: "Disponível",
    avatarColorHex: "#10B981",
    publicKeyBase64: "MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEA1234567890",
    safetyFingerprint: "4F9A-82C1-E7B3-90D2",
    verifiedBadge: false,
    phoneVerified: false,
    status: "active",
    createdAt: ts,
    updatedAt: ts,
    ...overrides,
  };
}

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

test("Unauthenticated requests are denied across collections", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauth.collection("users").doc(ALICE_UID).get());
  await assertFails(unauth.collection("directory").where("status", "==", "active").get());
  await assertFails(unauth.collection("conversations").where("memberUids", "array-contains", ALICE_UID).get());
  await assertFails(unauth.collection("reports").where("reporterId", "==", ALICE_UID).get());
});

test("Users isolate private PII profiles and block self-assigned admin roles", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: "alice@example.com", email_verified: true }).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, { email: "bob@example.com", email_verified: true }).firestore();

  // Owner creates valid profile
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).set(makeUserPayload(ALICE_UID, "alice@example.com")));
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).get());

  // Cross-user read/list denied
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(bobDb.collection("users").get());

  // Self-escalation to admin denied
  await assertFails(
    bobDb.collection("users").doc(BOB_UID).set(makeUserPayload(BOB_UID, "bob@example.com", { role: "admin" }))
  );

  // Ghost field / @DocumentId `id` rejected
  await assertFails(
    bobDb.collection("users").doc(BOB_UID).set({ ...makeUserPayload(BOB_UID, "bob@example.com"), id: BOB_UID })
  );

  // Partial update of user-editable fields succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      phoneNumber: "+5511988887777",
      phoneVerified: true,
      updatedAt: pastDate(1000),
    })
  );

  // User cannot alter role or status on update
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      status: "suspended",
      updatedAt: pastDate(500),
    })
  );
});

test("Public directory allows filtered active query and blocks cross-user tampering", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  await assertSucceeds(aliceDb.collection("directory").doc(ALICE_UID).set(makeDirectoryPayload(ALICE_UID)));
  await assertSucceeds(bobDb.collection("directory").where("status", "==", "active").get());
  await assertFails(bobDb.collection("directory").get());
  await assertFails(bobDb.collection("directory").doc(ALICE_UID).update({ displayName: "Hacked", updatedAt: pastDate(500) }));
});

test("Bootstrapped admin with verified email can list users and moderate; spoofed unverified email fails", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("users").doc(ALICE_UID).set(makeUserPayload(ALICE_UID, "alice@example.com"));
  });

  const spoofedAdmin = testEnv.authenticatedContext(EVE_UID, { email: ADMIN_EMAIL, email_verified: false }).firestore();
  await assertFails(spoofedAdmin.collection("users").get());

  const realAdmin = testEnv.authenticatedContext(ADMIN_UID, { email: ADMIN_EMAIL, email_verified: true }).firestore();
  await assertSucceeds(realAdmin.collection("users").get());
  await assertSucceeds(
    realAdmin.collection("users").doc(ALICE_UID).update({
      status: "suspended",
      verifiedBadge: true,
      updatedAt: pastDate(500),
    })
  );
  await assertSucceeds(
    realAdmin.collection("audit_logs").doc("log_1").set({
      adminUid: ADMIN_UID,
      adminEmail: ADMIN_EMAIL,
      action: "suspend_user",
      targetType: "user",
      targetId: ALICE_UID,
      summary: "Suspensão preventiva",
      createdAt: pastDate(500),
    })
  );
});

test("E2EE conversations and messages enforce member isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const eveDb = testEnv.authenticatedContext(EVE_UID).firestore();
  const ts = pastDate(8000);
  const convId = "alice_uid_01_bob_uid_02";

  await assertSucceeds(
    aliceDb.collection("conversations").doc(convId).set({
      title: "Ana & Bruno",
      convType: "direct",
      createdBy: ALICE_UID,
      memberUids: [ALICE_UID, BOB_UID],
      memberNames: { [ALICE_UID]: "Ana", [BOB_UID]: "Bruno" },
      memberColors: { [ALICE_UID]: "#10B981", [BOB_UID]: "#0EA5E9" },
      memberPublicKeys: { [ALICE_UID]: "keyA", [BOB_UID]: "keyB" },
      lastMessageLabel: "Mensagem criptografada",
      lastMessageType: "text",
      lastMessageSenderId: ALICE_UID,
      lastMessageAt: ts,
      messageCount: 1,
      reportedCount: 0,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Member query succeeds; non-member blocked
  await assertSucceeds(bobDb.collection("conversations").where("memberUids", "array-contains", BOB_UID).get());
  await assertFails(eveDb.collection("conversations").doc(convId).get());

  // Send E2EE message
  await assertSucceeds(
    aliceDb.collection("conversations").doc(convId).collection("messages").doc("msg_001").set({
      conversationId: convId,
      senderId: ALICE_UID,
      senderName: "Ana",
      memberUids: [ALICE_UID, BOB_UID],
      messageType: "text",
      ciphertext: "dGVzdC1jaXBoZXJ0ZXh0",
      iv: "MTIzNDU2Nzg5MDEy",
      encryptedKeys: { [ALICE_UID]: "wrappedA", [BOB_UID]: "wrappedB" },
      encryptionAlgo: "AES-256-GCM+RSA-OAEP",
      keyFingerprint: "4F9A-82C1-E7B3-90D2",
      moderationStatus: "clean",
      reportCount: 0,
      readBy: [ALICE_UID],
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertSucceeds(
    bobDb.collection("conversations").doc(convId).collection("messages").where("memberUids", "array-contains", BOB_UID).get()
  );
  await assertFails(
    eveDb.collection("conversations").doc(convId).collection("messages").doc("msg_001").get()
  );

  // Tampered future timestamp rejected
  await assertFails(
    aliceDb.collection("conversations").doc(convId).collection("messages").doc("msg_002").set({
      conversationId: convId,
      senderId: ALICE_UID,
      senderName: "Ana",
      memberUids: [ALICE_UID, BOB_UID],
      messageType: "text",
      ciphertext: "dGVzdA==",
      iv: "MTIzNDU2Nzg5MDEy",
      encryptedKeys: { [ALICE_UID]: "wA", [BOB_UID]: "wB" },
      encryptionAlgo: "AES-256-GCM+RSA-OAEP",
      keyFingerprint: "4F9A-82C1",
      moderationStatus: "clean",
      reportCount: 0,
      readBy: [ALICE_UID],
      createdAt: new Date(Date.now() + 60000),
      updatedAt: new Date(Date.now() + 60000),
    })
  );
});

test("Backups subcollection and reports follow strict ownership and admin rules", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const realAdmin = testEnv.authenticatedContext(ADMIN_UID, { email: ADMIN_EMAIL, email_verified: true }).firestore();
  const ts = pastDate(5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("backups").doc("bk_1").set({
      userId: ALICE_UID,
      label: "Backup automático",
      target: "google_drive",
      status: "completed",
      messageCount: 12,
      mediaCount: 3,
      sizeBytes: 24576,
      checksumSha256: "abcdef0123456789abcdef0123456789",
      includeMedia: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("backups").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("backups").get());

  await assertSucceeds(
    aliceDb.collection("reports").doc("rep_1").set({
      reporterId: ALICE_UID,
      reporterName: "Ana",
      conversationId: "alice_uid_01_bob_uid_02",
      messageId: "msg_001",
      targetUserId: BOB_UID,
      reason: "Conteúdo suspeito reportado",
      status: "pending",
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(bobDb.collection("reports").doc("rep_1").get());
  await assertSucceeds(realAdmin.collection("reports").get());
  await assertSucceeds(
    realAdmin.collection("reports").doc("rep_1").update({
      status: "resolved",
      adminNote: "Verificado sem quebra de E2EE",
      updatedAt: pastDate(500),
    })
  );
});

test("Telegram features: channels discovery/join, saved messages, reactions, polls, and sender edit", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = pastDate(5000);

  // Create public channel
  await assertSucceeds(
    aliceDb.collection("conversations").doc("chan_news").set({
      title: "Canal Privacidade",
      convType: "channel",
      createdBy: ALICE_UID,
      memberUids: [ALICE_UID],
      memberNames: { [ALICE_UID]: "Ana" },
      memberColors: { [ALICE_UID]: "#0F513E" },
      memberPublicKeys: { [ALICE_UID]: "keyA" },
      description: "Novidades de segurança",
      handle: "privacidade_br",
      adminUids: [ALICE_UID],
      lastMessageLabel: "Canal criado",
      lastMessageType: "system",
      lastMessageSenderId: ALICE_UID,
      lastMessageAt: ts,
      messageCount: 0,
      reportedCount: 0,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Bob can discover & subscribe to public channel
  await assertSucceeds(bobDb.collection("conversations").where("convType", "==", "channel").get());
  await assertSucceeds(
    bobDb.collection("conversations").doc("chan_news").update({
      memberUids: [ALICE_UID, BOB_UID],
      memberNames: { [ALICE_UID]: "Ana", [BOB_UID]: "Bruno" },
      memberColors: { [ALICE_UID]: "#0F513E", [BOB_UID]: "#0284C7" },
      memberPublicKeys: { [ALICE_UID]: "keyA", [BOB_UID]: "keyB" },
      updatedAt: pastDate(1000),
    })
  );

  // Create poll message with reaction & pin metadata
  await assertSucceeds(
    aliceDb.collection("conversations").doc("chan_news").collection("messages").doc("poll_1").set({
      conversationId: "chan_news",
      senderId: ALICE_UID,
      senderName: "Ana",
      memberUids: [ALICE_UID, BOB_UID],
      messageType: "poll",
      ciphertext: "cG9sbA==",
      iv: "MTIzNDU2Nzg5MDEy",
      encryptedKeys: { [ALICE_UID]: "wA", [BOB_UID]: "wB" },
      encryptionAlgo: "AES-256-GCM+RSA-OAEP",
      keyFingerprint: "4F9A-82C1",
      pollQuestion: "Qual recurso prefere?",
      pollOptions: ["Canais", "Enquetes", "Voz E2EE"],
      pollVotesByUid: {},
      reactionsByUid: {},
      moderationStatus: "clean",
      reportCount: 0,
      readBy: [ALICE_UID],
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Bob votes and reacts; cannot edit ciphertext
  await assertSucceeds(
    bobDb.collection("conversations").doc("chan_news").collection("messages").doc("poll_1").update({
      pollVotesByUid: { [BOB_UID]: 2 },
      reactionsByUid: { [BOB_UID]: "🔥" },
      updatedAt: pastDate(500),
    })
  );
  await assertFails(
    bobDb.collection("conversations").doc("chan_news").collection("messages").doc("poll_1").update({
      ciphertext: "dGFtcGVyZWQ=",
      updatedAt: pastDate(400),
    })
  );

  // Sender Alice can edit message
  await assertSucceeds(
    aliceDb.collection("conversations").doc("chan_news").collection("messages").doc("poll_1").update({
      ciphertext: "ZWRpdGVk",
      editedFlag: true,
      updatedAt: pastDate(300),
    })
  );
});

test("Profile photo avatarBase64 update allowed for owner within size limit", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).set(makeUserPayload(ALICE_UID, "alice@users.cifrachat.app")));
  await assertSucceeds(aliceDb.collection("directory").doc(ALICE_UID).set(makeDirectoryPayload(ALICE_UID)));

  const validAvatar = "A".repeat(12000);
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      avatarBase64: validAvatar,
      updatedAt: pastDate(500),
    })
  );
  await assertSucceeds(
    aliceDb.collection("directory").doc(ALICE_UID).update({
      avatarBase64: validAvatar,
      updatedAt: pastDate(500),
    })
  );

  // Oversized avatarBase64 (>80000 chars) rejected on both users & directory
  const oversizedAvatar = "B".repeat(80001);
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      avatarBase64: oversizedAvatar,
      updatedAt: pastDate(400),
    })
  );
  await assertFails(
    aliceDb.collection("directory").doc(ALICE_UID).update({
      avatarBase64: oversizedAvatar,
      updatedAt: pastDate(400),
    })
  );

  // Non-owner cannot overwrite avatarBase64
  await assertFails(
    bobDb.collection("directory").doc(ALICE_UID).update({
      avatarBase64: validAvatar,
      updatedAt: pastDate(300),
    })
  );

  // Removing photo (empty string) succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      avatarBase64: "",
      updatedAt: pastDate(200),
    })
  );
});

