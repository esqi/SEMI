import { before, after, beforeEach, test } from "node:test";
import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";
import {
  assertFails,
  assertSucceeds,
  initializeTestEnvironment,
} from "@firebase/rules-unit-testing";
import {
  Bytes,
  Timestamp,
  collection,
  deleteDoc,
  doc,
  getDoc,
  getDocs,
  setDoc,
  updateDoc,
  writeBatch,
} from "firebase/firestore";

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const rules = fs.readFileSync(path.resolve(__dirname, "../firestore.rules"), "utf8");

let testEnv;

const futureTs = () => Timestamp.fromMillis(Date.now() + 7 * 24 * 60 * 60 * 1000);
const nowTs = () => Timestamp.fromMillis(Date.now());

async function seedHouseholds() {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await setDoc(doc(db, "households/hA"), {
      name: "Home A",
      currencyCode: "JPY",
      budgetCycleStartDay: 1,
      plan: "FREE",
      memberIds: ["ownerA", "memberA", "viewerA"],
      createdAt: nowTs(),
      updatedAt: nowTs(),
    });
    await setDoc(doc(db, "households/hA/members/ownerA"), { role: "OWNER", joinedAt: nowTs() });
    await setDoc(doc(db, "households/hA/members/memberA"), { role: "MEMBER", joinedAt: nowTs() });
    await setDoc(doc(db, "households/hA/members/viewerA"), { role: "VIEWER", joinedAt: nowTs() });
    await setDoc(doc(db, "households/hA/ingredients/milk"), { name: "Milk" });

    await setDoc(doc(db, "households/hB"), {
      name: "Home B",
      currencyCode: "USD",
      budgetCycleStartDay: 15,
      plan: "FREE",
      memberIds: ["ownerB"],
      createdAt: nowTs(),
      updatedAt: nowTs(),
    });
    await setDoc(doc(db, "households/hB/members/ownerB"), { role: "OWNER", joinedAt: nowTs() });
    await setDoc(doc(db, "households/hB/ingredients/eggs"), { name: "Eggs" });
  });
}

before(async () => {
  testEnv = await initializeTestEnvironment({
    projectId: "demo-semi-rules-test",
    firestore: {
      rules,
      host: "127.0.0.1",
      port: 8080,
    },
  });
});

after(async () => {
  await testEnv.cleanup();
});

beforeEach(async () => {
  await testEnv.clearFirestore();
  await seedHouseholds();
});

test("unauthenticated users cannot read or write users, households, or inviteLookup", async () => {
  const db = testEnv.unauthenticatedContext().firestore();
  await assertFails(getDoc(doc(db, "households/hA")));
  await assertFails(setDoc(doc(db, "households/hA/ingredients/x"), { name: "X" }));
  await assertFails(getDoc(doc(db, "users/ownerA")));
  await assertFails(getDoc(doc(db, "inviteLookup/ABC123")));
});

test("cross-household isolation blocks Home A users from Home B", async () => {
  const dbA = testEnv.authenticatedContext("ownerA").firestore();
  await assertSucceeds(getDoc(doc(dbA, "households/hA")));
  await assertFails(getDoc(doc(dbA, "households/hB")));
  await assertFails(getDoc(doc(dbA, "households/hB/ingredients/eggs")));
  await assertFails(setDoc(doc(dbA, "households/hB/ingredients/hack"), { name: "Hack" }));
});

test("role boundaries enforce VIEWER read-only, MEMBER kitchen rw, OWNER settings/invites", async () => {
  const viewerDb = testEnv.authenticatedContext("viewerA").firestore();
  const memberDb = testEnv.authenticatedContext("memberA").firestore();
  const ownerDb = testEnv.authenticatedContext("ownerA").firestore();

  // VIEWER can read, cannot write ingredients or shopping items
  await assertSucceeds(getDoc(doc(viewerDb, "households/hA/ingredients/milk")));
  await assertFails(setDoc(doc(viewerDb, "households/hA/ingredients/bread"), { name: "Bread" }));
  await assertFails(
    setDoc(doc(viewerDb, "households/hA/shoppingListItems/i1"), {
      label: "Bread",
      priority: "MUST_HAVE",
      checked: false,
    }),
  );

  // MEMBER can write kitchen docs, cannot update household settings or create invites
  await assertSucceeds(setDoc(doc(memberDb, "households/hA/ingredients/bread"), { name: "Bread" }));
  await assertFails(
    updateDoc(doc(memberDb, "households/hA"), {
      name: "Hijacked",
      updatedAt: nowTs(),
    }),
  );
  await assertFails(
    setDoc(doc(memberDb, "households/hA/invites/K7P9M2"), {
      code: "K7P9M2",
      role: "MEMBER",
      expiresAt: futureTs(),
      createdBy: "memberA",
      createdAt: nowTs(),
    }),
  );

  // OWNER can update settings and create invites
  await assertSucceeds(
    updateDoc(doc(ownerDb, "households/hA"), {
      name: "Renamed Home A",
      updatedAt: nowTs(),
    }),
  );
  await assertSucceeds(
    setDoc(doc(ownerDb, "households/hA/invites/K7P9M2"), {
      code: "K7P9M2",
      role: "MEMBER",
      expiresAt: futureTs(),
      createdBy: "ownerA",
      createdAt: nowTs(),
    }),
  );
});

test("inviteLookup allows atomic OWNER create + authenticated get, denies list and standalone create", async () => {
  const ownerDb = testEnv.authenticatedContext("ownerA").firestore();
  const memberDb = testEnv.authenticatedContext("memberA").firestore();
  const outsiderDb = testEnv.authenticatedContext("outsider").firestore();

  const lookupPayload = {
    code: "K7P9M2",
    householdId: "hA",
    expiresAt: futureTs(),
    createdBy: "ownerA",
    createdAt: nowTs(),
  };

  // MEMBER cannot create inviteLookup; standalone OWNER create without invite doc also denied (getAfter)
  await assertFails(setDoc(doc(memberDb, "inviteLookup/K7P9M2"), lookupPayload));
  await assertFails(setDoc(doc(ownerDb, "inviteLookup/K7P9M2"), lookupPayload));

  // Atomic batch creating invite + inviteLookup succeeds for OWNER
  const batch = writeBatch(ownerDb);
  batch.set(doc(ownerDb, "households/hA/invites/K7P9M2"), {
    code: "K7P9M2",
    role: "MEMBER",
    expiresAt: futureTs(),
    createdBy: "ownerA",
    createdAt: nowTs(),
  });
  batch.set(doc(ownerDb, "inviteLookup/K7P9M2"), lookupPayload);
  await assertSucceeds(batch.commit());

  // Single-doc get allowed for authenticated user; list denied
  await assertSucceeds(getDoc(doc(outsiderDb, "inviteLookup/K7P9M2")));
  await assertFails(getDocs(collection(outsiderDb, "inviteLookup")));

  await assertFails(deleteDoc(doc(memberDb, "inviteLookup/K7P9M2")));
  await assertSucceeds(deleteDoc(doc(ownerDb, "inviteLookup/K7P9M2")));
});

test("photoBlobs enforce native bytes, MIME types, 160 KB cap, and immutability", async () => {
  const memberDb = testEnv.authenticatedContext("memberA").firestore();
  const validBytes = new Uint8Array(1024).fill(0xab);
  const oversizedBytes = new Uint8Array(163841).fill(0xab);

  const validDoc = {
    ownerEntityType: "BATCH_BARCODE",
    ownerEntityId: "b1",
    mimeType: "image/jpeg",
    data: Bytes.fromUint8Array(validBytes),
    byteSize: validBytes.length,
    createdBy: "memberA",
    createdAt: nowTs(),
  };

  await assertSucceeds(setDoc(doc(memberDb, "households/hA/photoBlobs/p1"), validDoc));
  // Immutable: update denied
  await assertFails(updateDoc(doc(memberDb, "households/hA/photoBlobs/p1"), { mimeType: "image/webp" }));
  // Invalid MIME denied
  await assertFails(
    setDoc(doc(memberDb, "households/hA/photoBlobs/p2"), { ...validDoc, mimeType: "image/png" }),
  );
  // Oversized bytes denied
  await assertFails(
    setDoc(doc(memberDb, "households/hA/photoBlobs/p3"), {
      ...validDoc,
      data: Bytes.fromUint8Array(oversizedBytes),
      byteSize: oversizedBytes.length,
    }),
  );
});

test("preparedMeals allow FRIDGE/FREEZER and reject PANTRY", async () => {
  const memberDb = testEnv.authenticatedContext("memberA").firestore();
  const baseMeal = {
    title: "Curry",
    servingsInitial: 4,
    servingsRemaining: 2,
    foodCategory: "SOUP_STEW",
    cookedAt: nowTs(),
    recommendedEatBy: "2026-12-29",
    costPerServingMinor: 350,
    status: "AVAILABLE",
    createdAt: nowTs(),
    updatedAt: nowTs(),
  };

  await assertSucceeds(setDoc(doc(memberDb, "households/hA/preparedMeals/m1"), { ...baseMeal, zone: "FRIDGE" }));
  await assertSucceeds(setDoc(doc(memberDb, "households/hA/preparedMeals/m2"), { ...baseMeal, zone: "FREEZER" }));
  await assertFails(setDoc(doc(memberDb, "households/hA/preparedMeals/m3"), { ...baseMeal, zone: "PANTRY" }));
});

test("stockEvents are append-only (update and delete denied)", async () => {
  const memberDb = testEnv.authenticatedContext("memberA").firestore();
  const eventRef = doc(memberDb, "households/hA/stockEvents/e1");
  await assertSucceeds(
    setDoc(eventRef, {
      ingredientId: "milk",
      type: "ADJUST",
      deltaQty: -100,
      unit: "ML",
      createdBy: "memberA",
      createdAt: nowTs(),
    }),
  );
  await assertFails(updateDoc(eventRef, { deltaQty: 0 }));
  await assertFails(deleteDoc(eventRef));
});

test("shoppingListConfig and shoppingListItems enforce bounds and 160-char/byte label cap", async () => {
  const memberDb = testEnv.authenticatedContext("memberA").firestore();

  await assertSucceeds(
    setDoc(doc(memberDb, "households/hA/shoppingListConfig/active"), {
      budgetCapMinor: 5000,
      priceMode: "LOWEST",
      groupBy: "STORE",
      updatedAt: nowTs(),
    }),
  );
  await assertFails(
    setDoc(doc(memberDb, "households/hA/shoppingListConfig/active"), {
      budgetCapMinor: -1,
      priceMode: "LOWEST",
    }),
  );

  await assertSucceeds(
    setDoc(doc(memberDb, "households/hA/shoppingListItems/i1"), {
      label: "Milk",
      category: "Fridge",
      deficitQty: 350,
      suggestedPackCount: 1,
      suggestedPackQty: 1,
      unit: "L",
      estCostMinor: 250,
      priority: "MUST_HAVE",
      checked: false,
      createdAt: nowTs(),
      updatedAt: nowTs(),
    }),
  );
  await assertFails(
    setDoc(doc(memberDb, "households/hA/shoppingListItems/i2"), {
      label: "Milk",
      suggestedPackCount: 0,
      priority: "MUST_HAVE",
      checked: false,
    }),
  );
  // Exceeds 160-character label cap
  await assertFails(
    setDoc(doc(memberDb, "households/hA/shoppingListItems/i3"), {
      label: "a".repeat(161),
      priority: "NICE_TO_HAVE",
      checked: false,
    }),
  );
});

test("users/{uid} and householdRefs allow owner delete and deny cross-user delete", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await setDoc(doc(db, "users/alice"), { displayName: "Alice", createdAt: nowTs() });
    await setDoc(doc(db, "users/alice/householdRefs/hA"), {
      householdId: "hA",
      name: "Home A",
      role: "MEMBER",
      currencyCode: "JPY",
      joinedAt: nowTs(),
    });
  });

  const bobDb = testEnv.authenticatedContext("bob").firestore();
  await assertFails(deleteDoc(doc(bobDb, "users/alice/householdRefs/hA")));
  await assertFails(deleteDoc(doc(bobDb, "users/alice")));

  const aliceDb = testEnv.authenticatedContext("alice").firestore();
  await assertSucceeds(deleteDoc(doc(aliceDb, "users/alice/householdRefs/hA")));
  await assertSucceeds(deleteDoc(doc(aliceDb, "users/alice")));
});

test("ingredients allow optional valid category, null, or omission, and reject invalid category values", async () => {
  const memberDb = testEnv.authenticatedContext("memberA").firestore();

  // Create with valid enum categories
  await assertSucceeds(
    setDoc(doc(memberDb, "households/hA/ingredients/spinach"), {
      name: "Spinach",
      category: "VEGETABLES",
    }),
  );
  await assertSucceeds(
    setDoc(doc(memberDb, "households/hA/ingredients/yogurt"), {
      name: "Yogurt",
      category: "DAIRY_EGGS",
    }),
  );
  await assertSucceeds(
    setDoc(doc(memberDb, "households/hA/ingredients/mystery"), {
      name: "Mystery Item",
      category: "OTHER",
    }),
  );

  // Create with omitted category or explicit null (legacy compatibility)
  await assertSucceeds(
    setDoc(doc(memberDb, "households/hA/ingredients/salt"), {
      name: "Salt",
    }),
  );
  await assertSucceeds(
    setDoc(doc(memberDb, "households/hA/ingredients/pepper"), {
      name: "Pepper",
      category: null,
    }),
  );

  // Update legacy ingredient (seeded without category) with valid category & back to null
  await assertSucceeds(
    updateDoc(doc(memberDb, "households/hA/ingredients/milk"), {
      category: "DAIRY_EGGS",
    }),
  );
  await assertSucceeds(
    updateDoc(doc(memberDb, "households/hA/ingredients/milk"), {
      category: null,
    }),
  );

  // Deny create with invalid category string or wrong type
  await assertFails(
    setDoc(doc(memberDb, "households/hA/ingredients/bad1"), {
      name: "Bad String",
      category: "UNKNOWN_CAT",
    }),
  );
  await assertFails(
    setDoc(doc(memberDb, "households/hA/ingredients/bad2"), {
      name: "Bad Type",
      category: 123,
    }),
  );

  // Deny update with invalid category string or wrong type
  await assertFails(
    updateDoc(doc(memberDb, "households/hA/ingredients/spinach"), {
      category: "UNKNOWN_CAT",
    }),
  );
  await assertFails(
    updateDoc(doc(memberDb, "households/hA/ingredients/spinach"), {
      category: 123,
    }),
  );
});
