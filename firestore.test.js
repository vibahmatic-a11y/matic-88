const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const DATABASE_ID = "ai-studio-android-vmchat-b88fa7d6-ea36-4a57-af9a-b1665d5432cc";
const ALICE_UID = "alice_vm_123";
const BOB_UID = "bob_vm_456";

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

test("Unauthenticated user cannot read or write any user profile or collection", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore(DATABASE_ID);
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Unauth",
      createdAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Authenticated owner: valid Kotlin create & partial update payloads succeed", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore(DATABASE_ID);
  const created = new Date(Date.now() - 5000);

  // Full create with optional email & photoUrl (matches UserProfileRepository.syncSignedInUser)
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Vibah User",
      email: "vibahmatic@gmail.com",
      photoUrl: "https://lh3.googleusercontent.com/avatar",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).get());
  await assertSucceeds(
    aliceDb.collection("users").where("userId", "==", ALICE_UID).get()
  );

  // Partial update preserves immutable userId & createdAt
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      displayName: "Vibah Updated",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Authenticated owner: create without optional email/photoUrl succeeds", async () => {
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore(DATABASE_ID);
  const created = new Date(Date.now() - 5000);

  await assertSucceeds(
    bobDb.collection("users").doc(BOB_UID).set({
      userId: BOB_UID,
      displayName: "Bob Minimal",
      createdAt: created,
      updatedAt: created,
    })
  );
});

test("Authenticated phone user: create & update with phoneNumber succeeds; invalid phoneNumber rejected", async () => {
  const phoneUid = "phone_vm_789";
  const phoneDb = testEnv.authenticatedContext(phoneUid).firestore(DATABASE_ID);
  const created = new Date(Date.now() - 5000);

  await assertSucceeds(
    phoneDb.collection("users").doc(phoneUid).set({
      userId: phoneUid,
      displayName: "VM 1754",
      phoneNumber: "+256755711754",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    phoneDb.collection("users").doc(phoneUid).update({
      displayName: "Airtel Trader",
      phoneNumber: "+256755711754",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  await assertFails(
    phoneDb.collection("users").doc("phone_invalid_short").set({
      userId: "phone_invalid_short",
      displayName: "Short",
      phoneNumber: "123",
      createdAt: created,
      updatedAt: created,
    })
  );
});

test("Cross-user isolation: Alice cannot read, query, create, update, or delete Bob profile", async () => {
  await testEnv.withSecurityRulesDisabled(async (context) => {
    await context.firestore(DATABASE_ID).collection("users").doc(BOB_UID).set({
      userId: BOB_UID,
      displayName: "Bob",
      email: "bob@example.com",
      createdAt: new Date(Date.now() - 5000),
      updatedAt: new Date(Date.now() - 5000),
    });
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore(DATABASE_ID);
  await assertFails(aliceDb.collection("users").doc(BOB_UID).get());
  await assertFails(aliceDb.collection("users").get());
  await assertFails(
    aliceDb.collection("users").doc(BOB_UID).update({ displayName: "Hacked" })
  );
  await assertFails(aliceDb.collection("users").doc(BOB_UID).delete());
  await assertFails(
    aliceDb.collection("users").doc("other_doc").set({
      userId: BOB_UID,
      displayName: "Spoof",
      createdAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Negative validation bounds: reject shadow fields, immutable mutation, future timestamps, oversized strings", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore(DATABASE_ID);
  const created = new Date(Date.now() - 5000);

  // Shadow fields (`id`, `isAdmin`)
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).set({
      id: ALICE_UID,
      userId: ALICE_UID,
      displayName: "Shadow ID",
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Admin Escalation",
      isAdmin: true,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Future timestamp rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Future",
      createdAt: new Date(Date.now() + 60000),
      updatedAt: created,
    })
  );

  // Oversized displayName rejected (> 80 chars)
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "x".repeat(81),
      createdAt: created,
      updatedAt: created,
    })
  );

  // Valid create, then immutable createdAt & userId mutation rejected on update
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Valid Name",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      userId: BOB_UID,
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("LiveConfig: verified admin can create and update; unverified/spoofed email, non-admins, and invalid payloads rejected", async () => {
  const ADMIN_UID = "admin_vibah_001";
  const created = new Date(Date.now() - 5000);

  const unauthDb = testEnv.unauthenticatedContext().firestore(DATABASE_ID);
  await assertFails(unauthDb.collection("app_config").doc("live").get());

  // Spoofed admin email with email_verified = false MUST fail
  const spoofedAdminDb = testEnv
    .authenticatedContext("spoof_uid", {
      email: "vibahmatic@gmail.com",
      email_verified: false,
    })
    .firestore(DATABASE_ID);
  await assertFails(
    spoofedAdminDb.collection("app_config").doc("live").set({
      latestVersionCode: 2,
      latestVersionName: "1.1",
      updateUrl: "https://vm-chat-sever.onrender.com/app",
      announcementTitle: "Spoof",
      announcementText: "Should fail",
      airtelLiveEnabled: true,
      merchantCode: "ITHIVSD2",
      merchantNumber: "0755711754",
      serverBaseUrl: "https://vm-chat-sever.onrender.com",
      updatedBy: "spoof_uid",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Regular signed-in user (Alice) cannot write or list /app_config
  const aliceDb = testEnv
    .authenticatedContext(ALICE_UID, {
      email: "alice@example.com",
      email_verified: true,
    })
    .firestore(DATABASE_ID);
  await assertFails(aliceDb.collection("app_config").get());
  await assertFails(
    aliceDb.collection("app_config").doc("live").set({
      latestVersionCode: 2,
      latestVersionName: "1.1",
      airtelLiveEnabled: true,
      merchantCode: "ITHIVSD2",
      merchantNumber: "0755711754",
      serverBaseUrl: "https://vm-chat-sever.onrender.com",
      updatedBy: ALICE_UID,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Verified admin creates /app_config/live cleanly
  const adminDb = testEnv
    .authenticatedContext(ADMIN_UID, {
      email: "vibahmatic@gmail.com",
      email_verified: true,
    })
    .firestore(DATABASE_ID);
  await assertSucceeds(
    adminDb.collection("app_config").doc("live").set({
      latestVersionCode: 2,
      latestVersionName: "1.1",
      updateUrl: "https://vm-chat-sever.onrender.com/download",
      announcementTitle: "Live Notice",
      announcementText: "New update ready on VM Chat!",
      airtelLiveEnabled: true,
      merchantCode: "ITHIVSD2",
      merchantNumber: "0755711754",
      serverBaseUrl: "https://vm-chat-sever.onrender.com",
      updatedBy: ADMIN_UID,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Signed-in user can read /app_config/live
  await assertSucceeds(aliceDb.collection("app_config").doc("live").get());

  // Verified admin partial update succeeds; shadow field or http:// updateUrl rejected
  await assertSucceeds(
    adminDb.collection("app_config").doc("live").update({
      announcementTitle: "Updated Live",
      announcementText: "Airtel live active",
      maintenanceMode: true,
      maintenanceMessage: "Scheduled maintenance in progress",
      forceUpdate: false,
      callsEnabled: true,
      shopEnabled: true,
      updatedBy: ADMIN_UID,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    adminDb.collection("app_config").doc("live").update({
      maintenanceMessage: "m".repeat(401),
      updatedBy: ADMIN_UID,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    adminDb.collection("app_config").doc("live").update({
      updateUrl: "http://insecure.example.com/app.apk",
      updatedBy: ADMIN_UID,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertSucceeds(
    adminDb.collection("app_config").doc("live").update({
      tickerVisible: true,
      tickerText: "DEEJAY HUSSEIN PRO UG..Vibah Entertainment DJs Academy call.. 0757082580",
      tickerFont: "Kalam",
      tickerTextColor: "green",
      tickerOutline: true,
      tickerOutlineColor: "black",
      tickerScroll: true,
      tickerSpeed: 65,
      updatedBy: ADMIN_UID,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    adminDb.collection("app_config").doc("live").update({
      tickerFont: "BadFont",
      updatedBy: ADMIN_UID,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    adminDb.collection("app_config").doc("live").update({
      tickerSpeed: 999,
      updatedBy: ADMIN_UID,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    adminDb.collection("app_config").doc("live").update({
      tickerText: "t".repeat(501),
      updatedBy: ADMIN_UID,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    adminDb.collection("app_config").doc("live").update({
      rogueFlag: true,
      updatedBy: ADMIN_UID,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(adminDb.collection("app_config").doc("live").delete());
});

test("Developer user directory: verified admin can list and read users; non-admins and unverified accounts cannot", async () => {
  await testEnv.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore(DATABASE_ID);
    await db.collection("users").doc(BOB_UID).set({
      userId: BOB_UID,
      displayName: "Bob",
      email: "bob@example.com",
      createdAt: new Date(Date.now() - 5000),
      updatedAt: new Date(Date.now() - 5000),
    });
  });

  const adminDb = testEnv
    .authenticatedContext("admin_vibah_001", {
      email: "vibahmatic@gmail.com",
      email_verified: true,
    })
    .firestore(DATABASE_ID);
  await assertSucceeds(adminDb.collection("users").limit(50).get());
  await assertSucceeds(adminDb.collection("users").doc(BOB_UID).get());

  const spoofedAdminDb = testEnv
    .authenticatedContext("spoof_uid", {
      email: "vibahmatic@gmail.com",
      email_verified: false,
    })
    .firestore(DATABASE_ID);
  await assertFails(spoofedAdminDb.collection("users").limit(50).get());
  await assertFails(spoofedAdminDb.collection("users").doc(BOB_UID).get());
});

test("UserDirectory: owner sync, discoverable query, admin backfill, and PII/XSS isolation", async () => {
  const created = new Date(Date.now() - 5000);
  const shaA = "a".repeat(64);
  const shaB = "b".repeat(64);

  const unauthDb = testEnv.unauthenticatedContext().firestore(DATABASE_ID);
  await assertFails(unauthDb.collection("user_directory").where("discoverable", "==", true).get());

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore(DATABASE_ID);
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore(DATABASE_ID);

  // Alice creates her own directory entry (no raw email/phone)
  await assertSucceeds(
    aliceDb.collection("user_directory").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice VM",
      username: "alice_vm",
      about: "Hey there! I am using VM Chat.",
      avatarColor: "linear-gradient(135deg,#14a37f,#2dc9a0)",
      photoUrl: "data:image/jpeg;base64,/9j/4AAQ",
      discoverable: true,
      emailHash: shaA,
      phoneHashes: [shaB],
      createdAt: created,
      updatedAt: created,
    })
  );

  // Verified admin backfills Bob's directory entry from /users
  const adminDb = testEnv
    .authenticatedContext("admin_vibah_001", {
      email: "vibahmatic@gmail.com",
      email_verified: true,
    })
    .firestore(DATABASE_ID);
  await assertSucceeds(
    adminDb.collection("user_directory").doc(BOB_UID).set({
      userId: BOB_UID,
      displayName: "Bob VM",
      username: "bob_vm",
      about: "Hey there! I am using VM Chat.",
      avatarColor: "linear-gradient(135deg,#2f7fe0,#18b6d9)",
      photoUrl: "https://lh3.googleusercontent.com/bob",
      discoverable: true,
      emailHash: shaB,
      phoneHashes: [],
      createdAt: created,
      updatedAt: created,
    })
  );

  // Alice queries discoverable users and sees both Alice and Bob
  const discovered = await assertSucceeds(
    aliceDb.collection("user_directory").where("discoverable", "==", true).limit(100).get()
  );
  if (discovered.size !== 2) {
    throw new Error(`Expected 2 discoverable users, got ${discovered.size}`);
  }

  // Raw PII fields (`email`, `phoneNumber`), bad photoUrl scheme, or non-discoverable bypass rejected
  await assertFails(
    aliceDb.collection("user_directory").doc(ALICE_UID).update({
      email: "leak@example.com",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    bobDb.collection("user_directory").doc(BOB_UID).update({
      photoUrl: "javascript:alert(1)",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(bobDb.collection("user_directory").doc(BOB_UID).update({
    userId: ALICE_UID,
    updatedAt: new Date(Date.now() - 1000),
  }));
  await assertFails(aliceDb.collection("user_directory").doc(BOB_UID).update({
    displayName: "Hijacked",
    updatedAt: new Date(Date.now() - 1000),
  }));

  // Non-discoverable document cannot be read or listed by another regular user
  await assertSucceeds(
    bobDb.collection("user_directory").doc(BOB_UID).update({
      discoverable: false,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(aliceDb.collection("user_directory").doc(BOB_UID).get());
  await assertFails(aliceDb.collection("user_directory").get());
});

test("Chats and Messages: member-scoped 1-on-1 & group creation, message send/list, and cross-user isolation", async () => {
  const created = new Date(Date.now() - 5000);
  const CAROL_UID = "carol_vm_789";
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore(DATABASE_ID);
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore(DATABASE_ID);
  const carolDb = testEnv.authenticatedContext(CAROL_UID).firestore(DATABASE_ID);

  const dmId = `dm_${ALICE_UID}_${BOB_UID}`;
  await assertSucceeds(
    aliceDb.collection("chats").doc(dmId).set({
      chatId: dmId,
      type: "direct",
      title: "Bob VM",
      description: "",
      avatarColor: "linear-gradient(135deg,#2f7fe0,#18b6d9)",
      createdBy: ALICE_UID,
      memberIds: [ALICE_UID, BOB_UID],
      adminIds: [ALICE_UID, BOB_UID],
      directPairKey: `${ALICE_UID}_${BOB_UID}`,
      lastSenderId: "",
      lastSenderName: "",
      lastMessageText: "",
      lastMessageType: "",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Both Alice and Bob can list their chats via memberIds array-contains; Carol cannot read/list
  const bobChats = await assertSucceeds(
    bobDb.collection("chats").where("memberIds", "array-contains", BOB_UID).limit(100).get()
  );
  if (bobChats.size !== 1) {
    throw new Error(`Expected Bob to see 1 chat, got ${bobChats.size}`);
  }
  await assertFails(carolDb.collection("chats").doc(dmId).get());
  await assertFails(carolDb.collection("chats").get());

  // Direct chat rejects 3rd member or injecting self into someone else's chat
  await assertFails(
    carolDb.collection("chats").doc("dm_bad").set({
      chatId: "dm_bad",
      type: "direct",
      title: "Bad",
      createdBy: ALICE_UID,
      memberIds: [ALICE_UID, BOB_UID],
      adminIds: [ALICE_UID],
      createdAt: created,
    })
  );
  await assertFails(
    aliceDb.collection("chats").doc("dm_three").set({
      chatId: "dm_three",
      type: "direct",
      title: "Three",
      createdBy: ALICE_UID,
      memberIds: [ALICE_UID, BOB_UID, CAROL_UID],
      adminIds: [ALICE_UID],
      createdAt: created,
    })
  );

  // Alice sends a message in DM; denormalized memberIds must match parent chat
  const msg1Id = "msg_101";
  await assertSucceeds(
    aliceDb.collection("chats").doc(dmId).collection("messages").doc(msg1Id).set({
      messageId: msg1Id,
      chatId: dmId,
      senderId: ALICE_UID,
      senderName: "Alice VM",
      memberIds: [ALICE_UID, BOB_UID],
      type: "text",
      body: JSON.stringify({ text: "Hello Bob from Phone 1!" }),
      mediaUrl: "",
      viewOnce: false,
      deletedForAll: false,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Update parent chat preview as sender Alice
  await assertSucceeds(
    aliceDb.collection("chats").doc(dmId).update({
      lastSenderId: ALICE_UID,
      lastSenderName: "Alice VM",
      lastMessageText: "Hello Bob from Phone 1!",
      lastMessageType: "text",
      lastMessageAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Bob lists messages via memberIds array-contains cleanly
  const msgs = await assertSucceeds(
    bobDb
      .collection("chats")
      .doc(dmId)
      .collection("messages")
      .where("memberIds", "array-contains", BOB_UID)
      .limit(100)
      .get()
  );
  if (msgs.size !== 1) {
    throw new Error(`Expected 1 message for Bob, got ${msgs.size}`);
  }

  // Negative checks: Carol cannot list, query Alice's messages, or read DM message doc; Alice cannot forge Carol in message memberIds; Bob cannot mark Alice's message deleted
  await assertFails(
    carolDb
      .collection("chats")
      .doc(dmId)
      .collection("messages")
      .get()
  );
  await assertFails(
    carolDb
      .collection("chats")
      .doc(dmId)
      .collection("messages")
      .where("memberIds", "array-contains", ALICE_UID)
      .get()
  );
  await assertFails(
    carolDb
      .collection("chats")
      .doc(dmId)
      .collection("messages")
      .doc(msg1Id)
      .get()
  );
  await assertFails(
    aliceDb.collection("chats").doc(dmId).collection("messages").doc("msg_forged").set({
      messageId: "msg_forged",
      chatId: dmId,
      senderId: ALICE_UID,
      senderName: "Alice VM",
      memberIds: [ALICE_UID, BOB_UID, CAROL_UID],
      type: "text",
      body: JSON.stringify({ text: "Spoofed members" }),
      createdAt: created,
    })
  );
  await assertFails(
    bobDb.collection("chats").doc(dmId).collection("messages").doc(msg1Id).update({
      deletedForAll: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Alice can mark her own message deleted for all
  await assertSucceeds(
    aliceDb.collection("chats").doc(dmId).collection("messages").doc(msg1Id).update({
      body: JSON.stringify({ text: "This message was deleted" }),
      deletedForAll: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("UserActivity & Admin Moderation: owners write their own activity; only verified admin can inspect activities and chats", async () => {
  const created = new Date(Date.now() - 5000);
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore(DATABASE_ID);
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore(DATABASE_ID);
  const adminDb = testEnv
    .authenticatedContext("admin_vibah_001", {
      email: "vibahmatic@gmail.com",
      email_verified: true,
    })
    .firestore(DATABASE_ID);

  // Alice writes her own activity telemetry
  await assertSucceeds(
    aliceDb.collection("user_activity").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice VM",
      isOnline: true,
      isTyping: true,
      activeChatId: `dm_${ALICE_UID}_${BOB_UID}`,
      activeTargetName: "Bob VM",
      typingPreview: "Hey Bob...",
      screen: "chat",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Regular users (Alice or Bob) CANNOT read or list user_activity (not even cross-user)
  await assertFails(bobDb.collection("user_activity").doc(ALICE_UID).get());
  await assertFails(bobDb.collection("user_activity").get());
  await assertFails(aliceDb.collection("user_activity").get());

  // Bob cannot spoof Alice's user_activity doc
  await assertFails(
    bobDb.collection("user_activity").doc(ALICE_UID).update({
      isTyping: false,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Verified admin CAN list and read user_activity & chats for safety/abuse moderation
  const activities = await assertSucceeds(adminDb.collection("user_activity").limit(100).get());
  if (activities.size !== 1) {
    throw new Error(`Expected admin to see 1 activity doc, got ${activities.size}`);
  }
  await assertSucceeds(adminDb.collection("chats").limit(100).get());
});

test("UserDirectory presence and Chat delivery/read receipts: owner presence & self-keyed receipts succeed, spoofing fails", async () => {
  const created = new Date(Date.now() - 5000);
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore(DATABASE_ID);
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore(DATABASE_ID);
  const carolDb = testEnv.authenticatedContext("carol_vm_789").firestore(DATABASE_ID);

  await assertSucceeds(
    aliceDb.collection("user_directory").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice VM",
      username: "alice_vm",
      discoverable: true,
      online: true,
      lastSeen: created,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Alice updates her online/lastSeen status; Bob cannot spoof Alice's presence or pass future lastSeen
  await assertSucceeds(
    aliceDb.collection("user_directory").doc(ALICE_UID).update({
      online: false,
      lastSeen: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    bobDb.collection("user_directory").doc(ALICE_UID).update({
      online: true,
      lastSeen: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    aliceDb.collection("user_directory").doc(ALICE_UID).update({
      online: true,
      lastSeen: new Date(Date.now() + 60000),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  const dmId = `dm_${ALICE_UID}_${BOB_UID}`;
  await assertSucceeds(
    aliceDb.collection("chats").doc(dmId).set({
      chatId: dmId,
      type: "direct",
      title: "Bob VM",
      createdBy: ALICE_UID,
      memberIds: [ALICE_UID, BOB_UID],
      adminIds: [ALICE_UID, BOB_UID],
      directPairKey: `${ALICE_UID}_${BOB_UID}`,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Bob marks deliveredAt and readAt for himself ONLY
  const now1 = new Date(Date.now() - 1000);
  await assertSucceeds(
    bobDb.collection("chats").doc(dmId).update({
      [`deliveredAt.${BOB_UID}`]: now1,
    })
  );
  await assertSucceeds(
    bobDb.collection("chats").doc(dmId).update({
      [`deliveredAt.${BOB_UID}`]: new Date(Date.now() - 500),
      [`readAt.${BOB_UID}`]: new Date(Date.now() - 500),
    })
  );

  // Bob CANNOT spoof Alice's readAt key; non-member Carol CANNOT update receipts
  await assertFails(
    bobDb.collection("chats").doc(dmId).update({
      [`readAt.${ALICE_UID}`]: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    carolDb.collection("chats").doc(dmId).update({
      [`readAt.carol_vm_789`]: new Date(Date.now() - 500),
    })
  );
});

test("ShopListings & Business Catalog: published products are visible to everyone; ownership & bounds enforced", async () => {
  const created = new Date(Date.now() - 5000);
  const unauthDb = testEnv.unauthenticatedContext().firestore(DATABASE_ID);
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore(DATABASE_ID);
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore(DATABASE_ID);

  // Unauthenticated reads/writes must fail
  await assertFails(
    unauthDb.collection("shop_listings").where("status", "in", ["active", "sold"]).get()
  );

  const listingId = "mk_alice_phone_01";
  await assertSucceeds(
    aliceDb.collection("shop_listings").doc(listingId).set({
      listingId,
      sellerUid: ALICE_UID,
      sellerName: "Alice Electronics",
      sellerAvatarColor: "#0d9d14",
      title: "Samsung Galaxy A55",
      description: "Clean UK used Samsung Galaxy A55 128GB in Kampala with original charger.",
      category: "Phones & Electronics",
      priceUgx: 850000,
      district: "Kampala",
      area: "Kampala Road",
      sellerPhone: "+256755000111",
      whatsappPhone: "+256755000111",
      photos: ["data:image/jpeg;base64,/9j/4AAQ"],
      status: "active",
      viewsCount: 0,
      savesCount: 0,
      inquiriesCount: 0,
      reportsCount: 0,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Another user (Bob) sees Alice's published shop product in the shared feed!
  const bobFeed = await assertSucceeds(
    bobDb.collection("shop_listings").where("status", "in", ["active", "sold"]).limit(150).get()
  );
  if (bobFeed.size !== 1) {
    throw new Error(`Expected Bob to see 1 shop listing from Alice, got ${bobFeed.size}`);
  }

  // Seller Alice can query her own listings (including if marked hidden/sold) and update details
  await assertSucceeds(
    aliceDb.collection("shop_listings").where("sellerUid", "==", ALICE_UID).limit(100).get()
  );
  await assertSucceeds(
    aliceDb.collection("shop_listings").doc(listingId).update({
      priceUgx: 820000,
      status: "sold",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Bob can increment view/inquiry counter, but CANNOT hijack Alice's listing title, price, or delete it
  await assertSucceeds(
    bobDb.collection("shop_listings").doc(listingId).update({
      viewsCount: 1,
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    bobDb.collection("shop_listings").doc(listingId).update({
      priceUgx: 100,
      title: "Hijacked",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(bobDb.collection("shop_listings").doc(listingId).delete());

  // Cannot create shop listing spoofing another sellerUid
  await assertFails(
    bobDb.collection("shop_listings").doc("mk_spoof_01").set({
      listingId: "mk_spoof_01",
      sellerUid: ALICE_UID,
      sellerName: "Spoof",
      title: "Spoof Product",
      description: "Trying to list under Alice UID",
      category: "Other",
      priceUgx: 5000,
      district: "Kampala",
      area: "Ntinda",
      sellerPhone: "+256700000000",
      photos: ["https://example.com/p.jpg"],
      status: "active",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Business storefronts and catalog products are visible to everyone
  await assertSucceeds(
    aliceDb.collection("business_profiles").doc(ALICE_UID).set({
      ownerUid: ALICE_UID,
      businessName: "Alice Tech Store",
      category: "Electronics",
      description: "Phones and accessories in Kampala",
      location: "Mabiriizi Complex",
      contactPhone: "+256755000111",
      automatedRepliesEnabled: false,
      quickReplies: ["Welcome to Alice Tech!"],
      avatarColor: "#0d9d14",
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertSucceeds(
    aliceDb.collection("business_products").doc("prod_01").set({
      productId: "prod_01",
      businessId: ALICE_UID,
      ownerUid: ALICE_UID,
      title: "Fast Charger 45W",
      description: "Original USB-C PD charger",
      category: "Accessories",
      priceUgx: 45000,
      inStock: true,
      badgeColor: "#0d9d14",
      createdAt: created,
      updatedAt: created,
    })
  );

  const bobBizList = await assertSucceeds(bobDb.collection("business_profiles").limit(100).get());
  const bobProdList = await assertSucceeds(bobDb.collection("business_products").limit(200).get());
  if (bobBizList.size !== 1 || bobProdList.size !== 1) {
    throw new Error(`Expected Bob to see Alice's storefront and product`);
  }
  await assertFails(bobDb.collection("business_products").doc("prod_01").delete());
});

test("chat messages support sender edits with editedAt and per-member reactions only", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: "alice@example.com", email_verified: true }).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, { email: "bob@example.com", email_verified: true }).firestore();
  const eveDb = testEnv.authenticatedContext(EVE_UID, { email: "eve@example.com", email_verified: true }).firestore();
  const created = new Date(Date.now() - 2000);
  const updated = new Date(Date.now() - 500);
  const chatId = "dm_react_edit_test";
  const msgId = "msg_react_edit_01";

  await assertSucceeds(
    aliceDb.collection("chats").doc(chatId).set({
      chatId,
      type: "direct",
      title: "",
      createdBy: ALICE_UID,
      memberIds: [ALICE_UID, BOB_UID],
      adminIds: [ALICE_UID],
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("chats").doc(chatId).collection("messages").doc(msgId).set({
      messageId: msgId,
      chatId,
      senderId: ALICE_UID,
      senderName: "Alice",
      memberIds: [ALICE_UID, BOB_UID],
      type: "text",
      body: JSON.stringify({ text: "Original message" }),
      createdAt: created,
      updatedAt: created,
    })
  );

  // Sender can edit their own message and set editedAt
  await assertSucceeds(
    aliceDb.collection("chats").doc(chatId).collection("messages").doc(msgId).update({
      body: JSON.stringify({ text: "Edited message", editedAtMs: updated.getTime() }),
      editedAt: updated,
      updatedAt: updated,
    })
  );

  // Non-sender cannot edit Alice's message body or editedAt
  await assertFails(
    bobDb.collection("chats").doc(chatId).collection("messages").doc(msgId).update({
      body: JSON.stringify({ text: "Tampered by Bob" }),
      editedAt: updated,
      updatedAt: updated,
    })
  );

  // Bob can add his own reaction key
  await assertSucceeds(
    bobDb.collection("chats").doc(chatId).collection("messages").doc(msgId).update({
      reactions: { [BOB_UID]: "❤️" },
      updatedAt: updated,
    })
  );

  // Alice can add her own reaction key while preserving Bob's
  await assertSucceeds(
    aliceDb.collection("chats").doc(chatId).collection("messages").doc(msgId).update({
      reactions: { [BOB_UID]: "❤️", [ALICE_UID]: "👍" },
      updatedAt: updated,
    })
  );

  // Bob cannot modify or delete Alice's reaction key
  await assertFails(
    bobDb.collection("chats").doc(chatId).collection("messages").doc(msgId).update({
      reactions: { [BOB_UID]: "🔥", [ALICE_UID]: "😂" },
      updatedAt: updated,
    })
  );

  // Non-member cannot add reactions
  await assertFails(
    eveDb.collection("chats").doc(chatId).collection("messages").doc(msgId).update({
      reactions: { [BOB_UID]: "❤️", [ALICE_UID]: "👍", [EVE_UID]: "👀" },
      updatedAt: updated,
    })
  );
});





