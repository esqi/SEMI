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
  arrayRemove,
  arrayUnion,
  collection,
  deleteDoc,
  doc,
  getDoc,
  getDocs,
  serverTimestamp,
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
  // Mismatched byteSize != data.size() denied
  await assertFails(
    setDoc(doc(memberDb, "households/hA/photoBlobs/p4"), {
      ...validDoc,
      byteSize: validBytes.length + 1,
    }),
  );
  await assertFails(
    setDoc(doc(memberDb, "households/hA/photoBlobs/p5"), {
      ...validDoc,
      byteSize: validBytes.length - 1,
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

test("ingredients allow optional canonicalIngredientId and form, rejecting invalid values", async () => {
  const memberDb = testEnv.authenticatedContext("memberA").firestore();

  // Valid create with all 12 IngredientForm values (spot-check several + full loop)
  const validForms = [
    "FRESH_WHOLE",
    "FRESH_CUT",
    "GROUND_MINCED",
    "DRIED",
    "POWDER",
    "PASTE_PUREE",
    "LIQUID",
    "FROZEN",
    "CANNED_JARRED",
    "COOKED_FRIED",
    "FERMENTED",
    "OTHER",
  ];
  for (const form of validForms) {
    await assertSucceeds(
      setDoc(doc(memberDb, `households/hA/ingredients/ing_${form.toLowerCase()}`), {
        name: `Garlic ${form}`,
        canonicalIngredientId: `garlic__${form.toLowerCase()}`,
        form,
      }),
    );
  }

  // Legacy omitted and explicit null pass
  await assertSucceeds(
    setDoc(doc(memberDb, "households/hA/ingredients/legacy_omitted"), {
      name: "Legacy Omitted",
    }),
  );
  await assertSucceeds(
    setDoc(doc(memberDb, "households/hA/ingredients/legacy_null"), {
      name: "Legacy Null",
      canonicalIngredientId: null,
      form: null,
    }),
  );

  // Valid update of legacy seeded ingredient
  await assertSucceeds(
    updateDoc(doc(memberDb, "households/hA/ingredients/milk"), {
      canonicalIngredientId: "cow_milk__liquid",
      form: "LIQUID",
    }),
  );
  await assertSucceeds(
    updateDoc(doc(memberDb, "households/hA/ingredients/milk"), {
      canonicalIngredientId: null,
      form: null,
    }),
  );

  // Invalid form rejected on create and update
  await assertFails(
    setDoc(doc(memberDb, "households/hA/ingredients/bad_form_1"), {
      name: "Bad Form",
      form: "RAW_WHOLE",
    }),
  );
  await assertFails(
    setDoc(doc(memberDb, "households/hA/ingredients/bad_form_2"), {
      name: "Bad Form Type",
      form: 42,
    }),
  );
  await assertFails(
    updateDoc(doc(memberDb, "households/hA/ingredients/milk"), {
      form: "INVALID_FORM",
    }),
  );

  // Invalid canonicalIngredientId rejected on create and update
  await assertFails(
    setDoc(doc(memberDb, "households/hA/ingredients/bad_cid_empty"), {
      name: "Empty CID",
      canonicalIngredientId: "",
    }),
  );
  await assertFails(
    setDoc(doc(memberDb, "households/hA/ingredients/bad_cid_long"), {
      name: "Long CID",
      canonicalIngredientId: "a".repeat(129),
    }),
  );
  await assertFails(
    setDoc(doc(memberDb, "households/hA/ingredients/bad_cid_multibyte"), {
      name: "Multibyte CID",
      // Note: Firestore emulator string.size() counts characters, not UTF-8 bytes.
      canonicalIngredientId: "あ".repeat(129),
    }),
  );
  await assertFails(
    setDoc(doc(memberDb, "households/hA/ingredients/bad_cid_type"), {
      name: "Type CID",
      canonicalIngredientId: 123,
    }),
  );
  await assertFails(
    updateDoc(doc(memberDb, "households/hA/ingredients/milk"), {
      canonicalIngredientId: "",
    }),
  );
});

test("ingredients allow optional non-negative int activeBatchCount and reject invalid values or viewer writes", async () => {
  const ownerDb = testEnv.authenticatedContext("ownerA").firestore();
  const memberDb = testEnv.authenticatedContext("memberA").firestore();
  const viewerDb = testEnv.authenticatedContext("viewerA").firestore();

  // Valid creates: 0, 3, null, omitted
  await assertSucceeds(
    setDoc(doc(memberDb, "households/hA/ingredients/abc_zero"), {
      name: "Oats",
      activeBatchCount: 0,
    }),
  );
  await assertSucceeds(
    setDoc(doc(ownerDb, "households/hA/ingredients/abc_three"), {
      name: "Rice",
      activeBatchCount: 3,
    }),
  );
  await assertSucceeds(
    setDoc(doc(memberDb, "households/hA/ingredients/abc_null"), {
      name: "Flour",
      activeBatchCount: null,
    }),
  );
  await assertSucceeds(
    setDoc(doc(memberDb, "households/hA/ingredients/abc_omitted"), {
      name: "Sugar",
    }),
  );

  // Valid updates
  await assertSucceeds(
    updateDoc(doc(memberDb, "households/hA/ingredients/milk"), {
      activeBatchCount: 0,
    }),
  );
  await assertSucceeds(
    updateDoc(doc(ownerDb, "households/hA/ingredients/milk"), {
      activeBatchCount: 3,
    }),
  );
  await assertSucceeds(
    updateDoc(doc(memberDb, "households/hA/ingredients/milk"), {
      activeBatchCount: null,
    }),
  );

  // Invalid creates: -1, 1.5, "2"
  await assertFails(
    setDoc(doc(memberDb, "households/hA/ingredients/abc_neg"), {
      name: "Bad Neg",
      activeBatchCount: -1,
    }),
  );
  await assertFails(
    setDoc(doc(memberDb, "households/hA/ingredients/abc_float"), {
      name: "Bad Float",
      activeBatchCount: 1.5,
    }),
  );
  await assertFails(
    setDoc(doc(memberDb, "households/hA/ingredients/abc_str"), {
      name: "Bad String",
      activeBatchCount: "2",
    }),
  );

  // Invalid updates: -1, 1.5, "2"
  await assertFails(
    updateDoc(doc(memberDb, "households/hA/ingredients/milk"), {
      activeBatchCount: -1,
    }),
  );
  await assertFails(
    updateDoc(doc(memberDb, "households/hA/ingredients/milk"), {
      activeBatchCount: 1.5,
    }),
  );
  await assertFails(
    updateDoc(doc(memberDb, "households/hA/ingredients/milk"), {
      activeBatchCount: "2",
    }),
  );

  // Viewer cannot create or update activeBatchCount
  await assertFails(
    setDoc(doc(viewerDb, "households/hA/ingredients/abc_viewer"), {
      name: "Viewer Item",
      activeBatchCount: 1,
    }),
  );
  await assertFails(
    updateDoc(doc(viewerDb, "households/hA/ingredients/milk"), {
      activeBatchCount: 2,
    }),
  );
});

test("shoppingListItems allow optional canonicalIngredientId and reject invalid values", async () => {
  const memberDb = testEnv.authenticatedContext("memberA").firestore();
  const baseItem = {
    label: "Garlic",
    priority: "MUST_HAVE",
    checked: false,
  };

  // Omitted, null, and valid canonicalIngredientId
  await assertSucceeds(setDoc(doc(memberDb, "households/hA/shoppingListItems/s1"), baseItem));
  await assertSucceeds(
    setDoc(doc(memberDb, "households/hA/shoppingListItems/s2"), {
      ...baseItem,
      canonicalIngredientId: null,
    }),
  );
  await assertSucceeds(
    setDoc(doc(memberDb, "households/hA/shoppingListItems/s3"), {
      ...baseItem,
      canonicalIngredientId: "garlic__fresh_whole",
    }),
  );

  // Valid update
  await assertSucceeds(
    updateDoc(doc(memberDb, "households/hA/shoppingListItems/s1"), {
      canonicalIngredientId: "garlic__fresh_whole",
    }),
  );

  // Invalid canonicalIngredientId values rejected
  await assertFails(
    setDoc(doc(memberDb, "households/hA/shoppingListItems/s_bad1"), {
      ...baseItem,
      canonicalIngredientId: "",
    }),
  );
  await assertFails(
    setDoc(doc(memberDb, "households/hA/shoppingListItems/s_bad2"), {
      ...baseItem,
      canonicalIngredientId: "a".repeat(129),
    }),
  );
  await assertFails(
    setDoc(doc(memberDb, "households/hA/shoppingListItems/s_bad3"), {
      ...baseItem,
      canonicalIngredientId: 999,
    }),
  );
  await assertFails(
    updateDoc(doc(memberDb, "households/hA/shoppingListItems/s3"), {
      canonicalIngredientId: "a".repeat(129),
    }),
  );
});

test("globalIngredients enforce auth, schema, immutability, append-only non-author aliases, and no delete", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const authorDb = testEnv.authenticatedContext("authorUser").firestore();
  const otherDb = testEnv.authenticatedContext("otherUser").firestore();

  const validGarlic = {
    canonicalName: "Garlic",
    baseConcept: "garlic",
    form: "FRESH_WHOLE",
    category: "VEGETABLES",
    defaultZone: "PANTRY",
    baseUnit: "GRAM",
    unitFamily: "MASS",
    aliases: ["Bawang Putih"],
    searchTokens: ["garlic", "bawang", "putih"],
    nutritionPer100Unit: { kcal: 149, carbsGrams: 33.1, proteinGrams: 6.4 },
    createdBy: "authorUser",
    createdAt: serverTimestamp(),
    updatedAt: serverTimestamp(),
  };

  // Unauthenticated read/create denied
  await assertFails(getDoc(doc(unauthDb, "globalIngredients/garlic__fresh_whole")));
  await assertFails(setDoc(doc(unauthDb, "globalIngredients/garlic__fresh_whole"), validGarlic));

  // Spoofed createdBy denied
  await assertFails(
    setDoc(doc(otherDb, "globalIngredients/garlic__fresh_whole"), validGarlic),
  );

  // Client-spoofed timestamps denied on create
  await assertFails(
    setDoc(doc(authorDb, "globalIngredients/garlic__future_updated"), {
      ...validGarlic,
      updatedAt: futureTs(),
    }),
  );
  await assertFails(
    setDoc(doc(authorDb, "globalIngredients/garlic__future_created"), {
      ...validGarlic,
      createdAt: futureTs(),
    }),
  );

  // Invalid canonicalId / baseConcept / form / list caps rejected on create
  await assertFails(
    setDoc(doc(authorDb, "globalIngredients/bad slug!"), validGarlic),
  );
  await assertFails(
    setDoc(doc(authorDb, "globalIngredients/" + "a".repeat(129)), validGarlic),
  );
  await assertFails(
    setDoc(doc(authorDb, "globalIngredients/garlic__bad"), {
      ...validGarlic,
      baseConcept: "Garlic Fresh",
    }),
  );
  await assertFails(
    setDoc(doc(authorDb, "globalIngredients/garlic__bad_form"), {
      ...validGarlic,
      form: "RAW",
    }),
  );
  await assertFails(
    setDoc(doc(authorDb, "globalIngredients/garlic__too_many_aliases"), {
      ...validGarlic,
      aliases: Array.from({ length: 31 }, (_, i) => `alias_${i}`),
    }),
  );
  await assertFails(
    setDoc(doc(authorDb, "globalIngredients/garlic__too_many_tokens"), {
      ...validGarlic,
      searchTokens: Array.from({ length: 61 }, (_, i) => `tok_${i}`),
    }),
  );
  await assertFails(
    setDoc(doc(authorDb, "globalIngredients/garlic__extra_field"), {
      ...validGarlic,
      isBuiltIn: true,
    }),
  );
  await assertFails(
    setDoc(doc(authorDb, "globalIngredients/garlic__bad_alias_type"), {
      ...validGarlic,
      aliases: [123],
    }),
  );
  await assertFails(
    setDoc(doc(authorDb, "globalIngredients/garlic__bad_alias_len"), {
      ...validGarlic,
      aliases: ["a".repeat(121)],
    }),
  );

  // Author create succeeds; authenticated read (get & list) succeeds
  await assertSucceeds(
    setDoc(doc(authorDb, "globalIngredients/garlic__fresh_whole"), validGarlic),
  );
  await assertSucceeds(getDoc(doc(otherDb, "globalIngredients/garlic__fresh_whole")));
  await assertSucceeds(getDocs(collection(otherDb, "globalIngredients")));

  // Author can update mutable metadata (canonicalName, category, defaultZone, nutrition, aliases, updatedAt)
  await assertSucceeds(
    updateDoc(doc(authorDb, "globalIngredients/garlic__fresh_whole"), {
      canonicalName: "Garlic (Whole Bulb)",
      defaultZone: "FRIDGE",
      updatedAt: serverTimestamp(),
    }),
  );

  // Client-spoofed future updatedAt denied on update (author and non-author)
  await assertFails(
    updateDoc(doc(authorDb, "globalIngredients/garlic__fresh_whole"), {
      canonicalName: "Pinned Garlic",
      updatedAt: futureTs(),
    }),
  );
  await assertFails(
    updateDoc(doc(otherDb, "globalIngredients/garlic__fresh_whole"), {
      aliases: ["Bawang Putih", "ニンニク"],
      searchTokens: ["garlic", "bawang", "putih", "ニンニク"],
      updatedAt: futureTs(),
    }),
  );

  // Author CANNOT modify immutable fields (form, baseConcept, baseUnit, unitFamily, createdBy, createdAt)
  await assertFails(
    updateDoc(doc(authorDb, "globalIngredients/garlic__fresh_whole"), {
      form: "POWDER",
      updatedAt: serverTimestamp(),
    }),
  );
  await assertFails(
    updateDoc(doc(authorDb, "globalIngredients/garlic__fresh_whole"), {
      baseConcept: "onion",
      updatedAt: serverTimestamp(),
    }),
  );
  await assertFails(
    updateDoc(doc(authorDb, "globalIngredients/garlic__fresh_whole"), {
      baseUnit: "PCS",
      updatedAt: serverTimestamp(),
    }),
  );
  await assertFails(
    updateDoc(doc(authorDb, "globalIngredients/garlic__fresh_whole"), {
      unitFamily: "COUNT",
      updatedAt: serverTimestamp(),
    }),
  );
  await assertFails(
    updateDoc(doc(authorDb, "globalIngredients/garlic__fresh_whole"), {
      createdBy: "otherUser",
      updatedAt: serverTimestamp(),
    }),
  );
  await assertFails(
    updateDoc(doc(authorDb, "globalIngredients/garlic__fresh_whole"), {
      createdAt: futureTs(),
      updatedAt: serverTimestamp(),
    }),
  );

  // Non-author append-only alias + searchTokens update allowed
  await assertSucceeds(
    updateDoc(doc(otherDb, "globalIngredients/garlic__fresh_whole"), {
      aliases: ["Bawang Putih", "ニンニク"],
      searchTokens: ["garlic", "bawang", "putih", "ニンニク"],
      updatedAt: serverTimestamp(),
    }),
  );

  // Non-author removing an alias denied
  await assertFails(
    updateDoc(doc(otherDb, "globalIngredients/garlic__fresh_whole"), {
      aliases: ["Bawang Putih"],
      updatedAt: serverTimestamp(),
    }),
  );

  // Non-author shrinking searchTokens denied
  await assertFails(
    updateDoc(doc(otherDb, "globalIngredients/garlic__fresh_whole"), {
      searchTokens: ["garlic", "bawang", "putih"],
      updatedAt: serverTimestamp(),
    }),
  );

  // Non-author appending invalid alias type/length denied
  await assertFails(
    updateDoc(doc(otherDb, "globalIngredients/garlic__fresh_whole"), {
      aliases: ["Bawang Putih", "ニンニク", 42],
      updatedAt: serverTimestamp(),
    }),
  );

  // Non-author changing canonicalName or category denied
  await assertFails(
    updateDoc(doc(otherDb, "globalIngredients/garlic__fresh_whole"), {
      canonicalName: "Hijacked Garlic",
      updatedAt: serverTimestamp(),
    }),
  );
  await assertFails(
    updateDoc(doc(otherDb, "globalIngredients/garlic__fresh_whole"), {
      category: "OTHER",
      updatedAt: serverTimestamp(),
    }),
  );

  // Non-author cannot remove duplicate alias (size must not decrease)
  await assertSucceeds(
    updateDoc(doc(authorDb, "globalIngredients/garlic__fresh_whole"), {
      aliases: ["Bawang Putih", "ニンニク", "ニンニク"],
      updatedAt: serverTimestamp(),
    }),
  );
  await assertFails(
    updateDoc(doc(otherDb, "globalIngredients/garlic__fresh_whole"), {
      aliases: ["Bawang Putih", "ニンニク"],
      updatedAt: serverTimestamp(),
    }),
  );

  // Hard delete denied even for author
  await assertFails(deleteDoc(doc(authorDb, "globalIngredients/garlic__fresh_whole")));
  await assertFails(deleteDoc(doc(otherDb, "globalIngredients/garlic__fresh_whole")));
});

test("recipeGroups and globalRecipes enforce auth, existsAfter batching, append-only aliases, author soft-delete, server timestamps, and no hard delete", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const authorDb = testEnv.authenticatedContext("authorUser").firestore();
  const otherDb = testEnv.authenticatedContext("otherUser").firestore();

  const validGroup = {
    canonicalTitle: "Nasi Goreng",
    aliases: ["Indonesian Fried Rice"],
    searchTokens: ["nasi", "goreng", "fried", "rice"],
    createdBy: "authorUser",
    createdAt: serverTimestamp(),
    updatedAt: serverTimestamp(),
  };

  const validRecipe = {
    groupId: "nasi_goreng",
    variantLabel: "Kampung",
    title: "Nasi Goreng Kampung",
    servings: 2,
    source: "USER",
    instructions: "Stir fry rice with garlic, chili, and kecap manis.",
    steps: ["Blend paste", "Stir fry rice"],
    ingredients: [
      {
        ingredientId: "",
        ingredientName: "Cooked Rice",
        quantity: 300,
        unit: "GRAM",
        isOptional: false,
        canonicalIngredientId: "cooked_rice__cooked_fried",
        form: "COOKED_FRIED",
      },
    ],
    prepMinutes: 10,
    cookMinutes: 15,
    createdBy: "authorUser",
    createdAt: serverTimestamp(),
    updatedAt: serverTimestamp(),
  };

  // Unauthenticated read/write denied on both collections
  await assertFails(getDoc(doc(unauthDb, "recipeGroups/nasi_goreng")));
  await assertFails(getDocs(collection(unauthDb, "recipeGroups")));
  await assertFails(setDoc(doc(unauthDb, "recipeGroups/nasi_goreng"), validGroup));
  await assertFails(getDoc(doc(unauthDb, "globalRecipes/r1")));
  await assertFails(getDocs(collection(unauthDb, "globalRecipes")));
  await assertFails(setDoc(doc(unauthDb, "globalRecipes/r1"), validRecipe));

  // Client-spoofed future timestamps denied on create for both collections
  await assertFails(
    setDoc(doc(authorDb, "recipeGroups/future_group"), {
      ...validGroup,
      updatedAt: futureTs(),
    }),
  );
  await assertFails(
    setDoc(doc(authorDb, "recipeGroups/future_group_c"), {
      ...validGroup,
      createdAt: futureTs(),
    }),
  );

  // Creating globalRecipes pointing to a non-existent groupId is rejected
  await assertFails(setDoc(doc(authorDb, "globalRecipes/orphan"), validRecipe));

  // Atomic WriteBatch creating recipeGroups/{groupId} + first globalRecipes/{recipeId} succeeds (existsAfter)
  const batch = writeBatch(authorDb);
  batch.set(doc(authorDb, "recipeGroups/nasi_goreng"), validGroup);
  batch.set(doc(authorDb, "globalRecipes/r1"), validRecipe);
  await assertSucceeds(batch.commit());

  // Authenticated read (get & list) succeeds for other users
  await assertSucceeds(getDoc(doc(otherDb, "recipeGroups/nasi_goreng")));
  await assertSucceeds(getDocs(collection(otherDb, "recipeGroups")));
  await assertSucceeds(getDoc(doc(otherDb, "globalRecipes/r1")));
  await assertSucceeds(getDocs(collection(otherDb, "globalRecipes")));

  // Client-spoofed future updatedAt rejected on create for globalRecipes (even with existing group)
  await assertFails(
    setDoc(doc(authorDb, "globalRecipes/r_future"), {
      ...validRecipe,
      updatedAt: futureTs(),
    }),
  );
  await assertFails(
    setDoc(doc(authorDb, "globalRecipes/r_future_c"), {
      ...validRecipe,
      createdAt: futureTs(),
    }),
  );

  // Schema / bounds checks on recipeGroups and globalRecipes
  await assertFails(
    setDoc(doc(authorDb, "recipeGroups/bad_aliases"), {
      ...validGroup,
      aliases: Array.from({ length: 31 }, (_, i) => `a_${i}`),
    }),
  );
  await assertFails(
    setDoc(doc(authorDb, "recipeGroups/bad_tokens"), {
      ...validGroup,
      searchTokens: Array.from({ length: 61 }, (_, i) => `t_${i}`),
    }),
  );
  await assertFails(
    setDoc(doc(authorDb, "recipeGroups/extra"), {
      ...validGroup,
      extraField: true,
    }),
  );
  await assertFails(
    setDoc(doc(authorDb, "globalRecipes/bad_servings"), {
      ...validRecipe,
      servings: 0,
    }),
  );
  await assertFails(
    setDoc(doc(authorDb, "globalRecipes/bad_source"), {
      ...validRecipe,
      source: "BLOG",
    }),
  );
  await assertFails(
    setDoc(doc(authorDb, "globalRecipes/bad_variant"), {
      ...validRecipe,
      variantLabel: "v".repeat(81),
    }),
  );
  await assertFails(
    setDoc(doc(authorDb, "globalRecipes/bad_steps"), {
      ...validRecipe,
      steps: Array.from({ length: 101 }, (_, i) => `step ${i}`),
    }),
  );
  await assertFails(
    setDoc(doc(authorDb, "globalRecipes/bad_ingredients"), {
      ...validRecipe,
      ingredients: Array.from({ length: 101 }, (_, i) => ({
        ingredientId: `ing_${i}`,
        ingredientName: `ing ${i}`,
        quantity: 1,
        unit: "GRAM",
        isOptional: false,
      })),
    }),
  );
  await assertFails(
    setDoc(doc(authorDb, "globalRecipes/bad_extra"), {
      ...validRecipe,
      extraField: "nope",
    }),
  );

  // Another user can create a variant recipe pointing to the existing groupId
  await assertSucceeds(
    setDoc(doc(otherDb, "globalRecipes/r2"), {
      ...validRecipe,
      variantLabel: "Seafood",
      title: "Nasi Goreng Seafood",
      createdBy: "otherUser",
    }),
  );

  // Spoofed createdBy denied on both collections
  await assertFails(
    setDoc(doc(otherDb, "recipeGroups/spoofed"), validGroup),
  );
  await assertFails(
    setDoc(doc(otherDb, "globalRecipes/r_spoofed"), validRecipe),
  );

  // Non-author append-only alias + searchTokens update on recipeGroups allowed
  await assertSucceeds(
    updateDoc(doc(otherDb, "recipeGroups/nasi_goreng"), {
      aliases: ["Indonesian Fried Rice", "ナシゴレン"],
      searchTokens: ["nasi", "goreng", "fried", "rice", "ナシゴレン"],
      updatedAt: serverTimestamp(),
    }),
  );

  // Non-author removing an alias, shrinking searchTokens, or editing canonicalTitle denied
  await assertFails(
    updateDoc(doc(otherDb, "recipeGroups/nasi_goreng"), {
      aliases: ["Indonesian Fried Rice"],
      updatedAt: serverTimestamp(),
    }),
  );
  await assertFails(
    updateDoc(doc(otherDb, "recipeGroups/nasi_goreng"), {
      searchTokens: ["nasi", "goreng", "fried", "rice"],
      updatedAt: serverTimestamp(),
    }),
  );
  await assertFails(
    updateDoc(doc(otherDb, "recipeGroups/nasi_goreng"), {
      canonicalTitle: "Hijacked Dish",
      updatedAt: serverTimestamp(),
    }),
  );

  // Client-spoofed future updatedAt rejected on update for both collections (author and non-author)
  await assertFails(
    updateDoc(doc(authorDb, "recipeGroups/nasi_goreng"), {
      canonicalTitle: "Nasi Goreng Classic",
      updatedAt: futureTs(),
    }),
  );
  await assertFails(
    updateDoc(doc(otherDb, "recipeGroups/nasi_goreng"), {
      aliases: ["Indonesian Fried Rice", "ナシゴレン", "Nasi Goreng Jawa"],
      updatedAt: futureTs(),
    }),
  );
  await assertFails(
    updateDoc(doc(authorDb, "globalRecipes/r1"), {
      title: "Pinned Recipe",
      updatedAt: futureTs(),
    }),
  );

  // Author can update canonicalTitle on recipeGroups, cannot mutate createdBy/createdAt
  await assertSucceeds(
    updateDoc(doc(authorDb, "recipeGroups/nasi_goreng"), {
      canonicalTitle: "Nasi Goreng (Indonesian Fried Rice)",
      updatedAt: serverTimestamp(),
    }),
  );
  await assertFails(
    updateDoc(doc(authorDb, "recipeGroups/nasi_goreng"), {
      createdBy: "otherUser",
      updatedAt: serverTimestamp(),
    }),
  );
  await assertFails(
    updateDoc(doc(authorDb, "recipeGroups/nasi_goreng"), {
      createdAt: futureTs(),
      updatedAt: serverTimestamp(),
    }),
  );

  // Author edit + regroup to missing group rejected + soft-delete (deletedAt) on globalRecipes allowed
  await assertSucceeds(
    updateDoc(doc(authorDb, "globalRecipes/r1"), {
      title: "Nasi Goreng Kampung (Spicy)",
      prepMinutes: 12,
      updatedAt: serverTimestamp(),
    }),
  );
  await assertFails(
    updateDoc(doc(authorDb, "globalRecipes/r1"), {
      groupId: "missing_group",
      updatedAt: serverTimestamp(),
    }),
  );
  await assertFails(
    updateDoc(doc(authorDb, "globalRecipes/r1"), {
      createdBy: "otherUser",
      updatedAt: serverTimestamp(),
    }),
  );
  await assertFails(
    updateDoc(doc(authorDb, "globalRecipes/r1"), {
      createdAt: futureTs(),
      updatedAt: serverTimestamp(),
    }),
  );

  // Non-author edit and soft-delete on globalRecipes denied
  await assertFails(
    updateDoc(doc(otherDb, "globalRecipes/r1"), {
      title: "Hijacked Recipe",
      updatedAt: serverTimestamp(),
    }),
  );
  await assertFails(
    updateDoc(doc(otherDb, "globalRecipes/r1"), {
      deletedAt: nowTs(),
      updatedAt: serverTimestamp(),
    }),
  );

  // Author soft-delete succeeds
  await assertSucceeds(
    updateDoc(doc(authorDb, "globalRecipes/r1"), {
      deletedAt: nowTs(),
      updatedAt: serverTimestamp(),
    }),
  );

  // Hard delete denied for both author and non-author on both collections
  await assertFails(deleteDoc(doc(authorDb, "recipeGroups/nasi_goreng")));
  await assertFails(deleteDoc(doc(otherDb, "recipeGroups/nasi_goreng")));
  await assertFails(deleteDoc(doc(authorDb, "globalRecipes/r1")));
  await assertFails(deleteDoc(doc(otherDb, "globalRecipes/r1")));
});

test("S-01: non-author append-only updates block multi-element and middle-element poisoning", async () => {
  const authorDb = testEnv.authenticatedContext("authorUser").firestore();
  const otherDb = testEnv.authenticatedContext("otherUser").firestore();

  await assertSucceeds(
    setDoc(doc(authorDb, "globalIngredients/onion__fresh_whole"), {
      canonicalName: "Onion",
      baseConcept: "onion",
      form: "FRESH_WHOLE",
      category: "VEGETABLES",
      defaultZone: "PANTRY",
      baseUnit: "GRAM",
      unitFamily: "MASS",
      aliases: ["Bawang Merah", "Shallot"],
      searchTokens: ["onion", "bawang", "merah", "shallot"],
      createdBy: "authorUser",
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    }),
  );

  // Multi-element alias append rejected
  await assertFails(
    updateDoc(doc(otherDb, "globalIngredients/onion__fresh_whole"), {
      aliases: ["Bawang Merah", "Shallot", "Tamanegi", "Red Onion"],
      updatedAt: serverTimestamp(),
    }),
  );

  // Middle-element poison in aliases rejected even with +1 size and valid first/last
  await assertFails(
    updateDoc(doc(otherDb, "globalIngredients/onion__fresh_whole"), {
      aliases: ["Bawang Merah", 999, "Shallot"],
      updatedAt: serverTimestamp(),
    }),
  );

  // Middle-element poison in searchTokens rejected
  await assertFails(
    updateDoc(doc(otherDb, "globalIngredients/onion__fresh_whole"), {
      searchTokens: ["onion", 999, "bawang", "merah", "shallot"],
      updatedAt: serverTimestamp(),
    }),
  );

  // Single-element poison appended at end rejected
  await assertFails(
    updateDoc(doc(otherDb, "globalIngredients/onion__fresh_whole"), {
      aliases: ["Bawang Merah", "Shallot", 123],
      updatedAt: serverTimestamp(),
    }),
  );

  // Valid single-alias append + multiple searchTokens accepted
  await assertSucceeds(
    updateDoc(doc(otherDb, "globalIngredients/onion__fresh_whole"), {
      aliases: ["Bawang Merah", "Shallot", "Tamanegi Red"],
      searchTokens: ["onion", "bawang", "merah", "shallot", "tamanegi", "red"],
      updatedAt: serverTimestamp(),
    }),
  );

  // Same checks on recipeGroups (including starting from empty aliases/searchTokens)
  await assertSucceeds(
    setDoc(doc(authorDb, "recipeGroups/empty_group"), {
      canonicalTitle: "Empty Dish",
      aliases: [],
      searchTokens: [],
      createdBy: "authorUser",
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    }),
  );
  await assertSucceeds(
    updateDoc(doc(otherDb, "recipeGroups/empty_group"), {
      aliases: ["First Alias"],
      searchTokens: ["first", "alias"],
      updatedAt: serverTimestamp(),
    }),
  );
  await assertSucceeds(
    updateDoc(doc(otherDb, "recipeGroups/empty_group"), {
      aliases: ["First Alias", "Second Alias"],
      searchTokens: ["first", "alias", "second"],
      updatedAt: serverTimestamp(),
    }),
  );
  // Multi-element append on recipeGroups rejected
  await assertFails(
    updateDoc(doc(otherDb, "recipeGroups/empty_group"), {
      aliases: ["First Alias", "Second Alias", "Third", "Fourth"],
      updatedAt: serverTimestamp(),
    }),
  );
  // Middle-element poison in recipeGroups aliases & searchTokens rejected
  await assertFails(
    updateDoc(doc(otherDb, "recipeGroups/empty_group"), {
      aliases: ["First Alias", 42, "Second Alias"],
      updatedAt: serverTimestamp(),
    }),
  );
  await assertFails(
    updateDoc(doc(otherDb, "recipeGroups/empty_group"), {
      searchTokens: ["first", 42, "alias", "second"],
      updatedAt: serverTimestamp(),
    }),
  );
});

test("M-01: array element validation on recipes, globalRecipes, and purchases", async () => {
  const authorDb = testEnv.authenticatedContext("authorUser").firestore();
  const memberDb = testEnv.authenticatedContext("memberA").firestore();

  await assertSucceeds(
    setDoc(doc(authorDb, "recipeGroups/soto_ayam"), {
      canonicalTitle: "Soto Ayam",
      aliases: ["Chicken Soup"],
      searchTokens: ["soto", "ayam"],
      createdBy: "authorUser",
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    }),
  );

  const baseGlobalRecipe = {
    groupId: "soto_ayam",
    title: "Soto Ayam Lamongan",
    servings: 4,
    ingredients: [
      {
        ingredientId: "",
        ingredientName: "Chicken",
        quantity: 500,
        unit: "GRAM",
        isOptional: false,
        canonicalIngredientId: "chicken__fresh_cut",
        form: "FRESH_CUT",
      },
    ],
    createdBy: "authorUser",
    createdAt: serverTimestamp(),
    updatedAt: serverTimestamp(),
  };

  // Empty steps list allowed
  await assertSucceeds(
    setDoc(doc(authorDb, "globalRecipes/gr_empty_steps"), {
      ...baseGlobalRecipe,
      steps: [],
    }),
  );
  // Non-string, empty, and >500-char steps rejected on globalRecipes
  await assertFails(
    setDoc(doc(authorDb, "globalRecipes/gr_non_str_step"), {
      ...baseGlobalRecipe,
      steps: [123],
    }),
  );
  await assertFails(
    setDoc(doc(authorDb, "globalRecipes/gr_empty_step"), {
      ...baseGlobalRecipe,
      steps: [""],
    }),
  );
  await assertFails(
    setDoc(doc(authorDb, "globalRecipes/gr_long_step"), {
      ...baseGlobalRecipe,
      steps: ["s".repeat(501)],
    }),
  );
  // Invalid ingredient entry rejected on globalRecipes
  await assertFails(
    setDoc(doc(authorDb, "globalRecipes/gr_bad_ing_type"), {
      ...baseGlobalRecipe,
      ingredients: ["not a map"],
    }),
  );
  await assertFails(
    setDoc(doc(authorDb, "globalRecipes/gr_bad_ing_extra"), {
      ...baseGlobalRecipe,
      ingredients: [{ ingredientId: "x", unexpected: true }],
    }),
  );
  await assertFails(
    setDoc(doc(authorDb, "globalRecipes/gr_bad_ing_form"), {
      ...baseGlobalRecipe,
      ingredients: [{ ingredientId: "x", form: "RAW_MEAT" }],
    }),
  );

  // Pre-setting deletedAt on globalRecipes create rejected; null accepted
  await assertFails(
    setDoc(doc(authorDb, "globalRecipes/gr_predeleted"), {
      ...baseGlobalRecipe,
      deletedAt: nowTs(),
    }),
  );
  await assertSucceeds(
    setDoc(doc(authorDb, "globalRecipes/gr_null_deleted"), {
      ...baseGlobalRecipe,
      deletedAt: null,
    }),
  );

  // Invalid steps rejected on household recipes
  await assertFails(
    setDoc(doc(memberDb, "households/hA/recipes/r_bad_step"), {
      title: "Home Soup",
      servings: 2,
      steps: ["Valid", 42],
      ingredients: [{ ingredientId: "milk", quantity: 100, unit: "ML", isOptional: false }],
    }),
  );

  // Invalid receiptPhotoIds rejected on purchases; valid strings accepted
  const basePurchase = {
    purchasedAt: nowTs(),
    totalMinor: 500,
    lineItems: [],
    createdBy: "memberA",
  };
  await assertSucceeds(
    setDoc(doc(memberDb, "households/hA/purchases/p_good_photos"), {
      ...basePurchase,
      receiptPhotoIds: ["photo_abc123", "photo_def456"],
    }),
  );
  await assertFails(
    setDoc(doc(memberDb, "households/hA/purchases/p_non_str_photo"), {
      ...basePurchase,
      receiptPhotoIds: [12345],
    }),
  );
  await assertFails(
    setDoc(doc(memberDb, "households/hA/purchases/p_empty_photo"), {
      ...basePurchase,
      receiptPhotoIds: [""],
    }),
  );
  await assertFails(
    setDoc(doc(memberDb, "households/hA/purchases/p_long_photo"), {
      ...basePurchase,
      receiptPhotoIds: ["p".repeat(129)],
    }),
  );
});

test("M-02: createdBy pinned to request.auth.uid on purchases and financeTransactions create", async () => {
  const memberDb = testEnv.authenticatedContext("memberA").firestore();

  const basePurchase = {
    purchasedAt: nowTs(),
    totalMinor: 1200,
    lineItems: [],
  };
  // Forged createdBy rejected
  await assertFails(
    setDoc(doc(memberDb, "households/hA/purchases/p_forged"), {
      ...basePurchase,
      createdBy: "ownerA",
    }),
  );
  // Matching uid, omitted, and null accepted
  await assertSucceeds(
    setDoc(doc(memberDb, "households/hA/purchases/p_own"), {
      ...basePurchase,
      createdBy: "memberA",
    }),
  );
  await assertSucceeds(setDoc(doc(memberDb, "households/hA/purchases/p_omitted"), basePurchase));
  await assertSucceeds(
    setDoc(doc(memberDb, "households/hA/purchases/p_null"), {
      ...basePurchase,
      createdBy: null,
    }),
  );
  // Updating createdBy denied
  await assertFails(
    updateDoc(doc(memberDb, "households/hA/purchases/p_own"), {
      createdBy: "ownerA",
    }),
  );

  const baseTx = {
    type: "EXPENSE",
    amountMinor: 500,
    currencyCode: "JPY",
    category: "GROCERIES",
    occurredAt: nowTs(),
  };
  // Forged createdBy rejected
  await assertFails(
    setDoc(doc(memberDb, "households/hA/financeTransactions/tx_forged"), {
      ...baseTx,
      createdBy: "ownerA",
    }),
  );
  // Matching uid accepted
  await assertSucceeds(
    setDoc(doc(memberDb, "households/hA/financeTransactions/tx_own"), {
      ...baseTx,
      createdBy: "memberA",
    }),
  );
  // Updating createdBy denied
  await assertFails(
    updateDoc(doc(memberDb, "households/hA/financeTransactions/tx_own"), {
      createdBy: "ownerA",
    }),
  );
});

test("M-04: finite numeric bounds reject NaN, Infinity, and extreme values", async () => {
  const memberDb = testEnv.authenticatedContext("memberA").firestore();
  const baseEvent = {
    ingredientId: "milk",
    type: "ADJUST",
    createdBy: "memberA",
    createdAt: nowTs(),
  };

  for (const badDelta of [Number.NaN, Number.POSITIVE_INFINITY, Number.NEGATIVE_INFINITY, 1_000_000_001, -1_000_000_001]) {
    await assertFails(
      setDoc(doc(memberDb, "households/hA/stockEvents/bad_" + Math.random().toString(36).slice(2)), {
        ...baseEvent,
        deltaQty: badDelta,
      }),
    );
  }
  await assertSucceeds(
    setDoc(doc(memberDb, "households/hA/stockEvents/ok_bound"), {
      ...baseEvent,
      deltaQty: -500,
    }),
  );

  // cachedTotalQty on ingredients
  await assertFails(
    setDoc(doc(memberDb, "households/hA/ingredients/nan_qty"), {
      name: "Bad",
      cachedTotalQty: Number.NaN,
    }),
  );
  await assertFails(
    setDoc(doc(memberDb, "households/hA/ingredients/huge_qty"), {
      name: "Bad",
      cachedTotalQty: 1_000_000_001,
    }),
  );

  // remainingQty on stockBatches
  await assertFails(
    setDoc(doc(memberDb, "households/hA/stockBatches/inf_batch"), {
      ingredientId: "milk",
      zone: "FRIDGE",
      remainingQty: Number.POSITIVE_INFINITY,
    }),
  );

  // deficitQty on shoppingListItems
  await assertFails(
    setDoc(doc(memberDb, "households/hA/shoppingListItems/nan_deficit"), {
      label: "Milk",
      deficitQty: Number.NaN,
      priority: "MUST_HAVE",
      checked: false,
    }),
  );

  // servings / prepMinutes / cookMinutes on household recipes
  const baseRecipe = {
    title: "Pasta",
    servings: 2,
    ingredients: [{ ingredientId: "milk", quantity: 100, unit: "ML", isOptional: false }],
  };
  await assertFails(
    setDoc(doc(memberDb, "households/hA/recipes/r_servings_over"), { ...baseRecipe, servings: 101 }),
  );
  await assertFails(
    setDoc(doc(memberDb, "households/hA/recipes/r_prep_over"), { ...baseRecipe, prepMinutes: 1441 }),
  );
  await assertFails(
    setDoc(doc(memberDb, "households/hA/recipes/r_cook_over"), { ...baseRecipe, cookMinutes: 1441 }),
  );
  await assertSucceeds(
    setDoc(doc(memberDb, "households/hA/recipes/r_max_valid"), {
      ...baseRecipe,
      servings: 100,
      prepMinutes: 1440,
      cookMinutes: 1440,
    }),
  );
});

test("recipeGroups rejects oversized and invalid-character document IDs on create", async () => {
  const authorDb = testEnv.authenticatedContext("authorUser").firestore();
  const validGroup = {
    canonicalTitle: "Ramen",
    aliases: ["Ramen"],
    searchTokens: ["ramen"],
    createdBy: "authorUser",
    createdAt: serverTimestamp(),
    updatedAt: serverTimestamp(),
  };

  await assertFails(setDoc(doc(authorDb, "recipeGroups/" + "g".repeat(129)), validGroup));
  await assertFails(setDoc(doc(authorDb, "recipeGroups/bad slug!"), validGroup));
  await assertFails(setDoc(doc(authorDb, "recipeGroups/ramen.v1"), validGroup));
  await assertSucceeds(setDoc(doc(authorDb, "recipeGroups/" + "g".repeat(128)), validGroup));
});

test("household creation blocks plan PRO spoof and self-leave requires deleting own member doc", async () => {
  const aliceDb = testEnv.authenticatedContext("alice").firestore();

  // PRO plan spoof denied
  await assertFails(
    setDoc(doc(aliceDb, "households/hNewPro"), {
      name: "Alice Home",
      currencyCode: "USD",
      budgetCycleStartDay: 1,
      plan: "PRO",
      memberIds: ["alice"],
    }),
  );
  // Extra memberIds on create denied
  await assertFails(
    setDoc(doc(aliceDb, "households/hNewMulti"), {
      name: "Alice Home",
      currencyCode: "USD",
      budgetCycleStartDay: 1,
      plan: "FREE",
      memberIds: ["alice", "bob"],
    }),
  );
  // Valid FREE household + OWNER member batch succeeds
  const createBatch = writeBatch(aliceDb);
  createBatch.set(doc(aliceDb, "households/hNewFree"), {
    name: "Alice Home",
    currencyCode: "USD",
    budgetCycleStartDay: 1,
    plan: "FREE",
    memberIds: ["alice"],
    createdAt: serverTimestamp(),
    updatedAt: serverTimestamp(),
  });
  createBatch.set(doc(aliceDb, "households/hNewFree/members/alice"), {
    role: "OWNER",
    joinedAt: serverTimestamp(),
    updatedAt: serverTimestamp(),
  });
  await assertSucceeds(createBatch.commit());

  // Non-owner cannot remove themselves from memberIds without deleting members/{uid}
  const memberDb = testEnv.authenticatedContext("memberA").firestore();
  await assertFails(
    updateDoc(doc(memberDb, "households/hA"), {
      memberIds: arrayRemove("memberA"),
      updatedAt: serverTimestamp(),
    }),
  );

  // OWNER cannot self-leave via member doc delete + household update
  const ownerDb = testEnv.authenticatedContext("ownerA").firestore();
  const ownerLeave = writeBatch(ownerDb);
  ownerLeave.delete(doc(ownerDb, "households/hA/members/ownerA"));
  ownerLeave.update(doc(ownerDb, "households/hA"), {
    memberIds: arrayRemove("ownerA"),
    updatedAt: serverTimestamp(),
  });
  await assertFails(ownerLeave.commit());

  // Non-owner atomic self-leave succeeds
  const leaveBatch = writeBatch(memberDb);
  leaveBatch.delete(doc(memberDb, "households/hA/members/memberA"));
  leaveBatch.update(doc(memberDb, "households/hA"), {
    memberIds: arrayRemove("memberA"),
    updatedAt: serverTimestamp(),
  });
  await assertSucceeds(leaveBatch.commit());
});

test("invite redemption batch flow allows valid invite, rejects expired invite and OWNER escalation", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await setDoc(doc(db, "households/hA/invites/VALID1"), {
      code: "VALID1",
      role: "MEMBER",
      expiresAt: futureTs(),
      createdBy: "ownerA",
      createdAt: nowTs(),
    });
    await setDoc(doc(db, "households/hA/invites/EXPIR1"), {
      code: "EXPIR1",
      role: "MEMBER",
      expiresAt: Timestamp.fromMillis(Date.now() - 60_000),
      createdBy: "ownerA",
      createdAt: nowTs(),
    });
  });

  const joinerDb = testEnv.authenticatedContext("joiner").firestore();

  // Expired invite denied
  const expiredBatch = writeBatch(joinerDb);
  expiredBatch.set(doc(joinerDb, "households/hA/members/joiner"), {
    role: "MEMBER",
    inviteCode: "EXPIR1",
    joinedAt: serverTimestamp(),
    updatedAt: serverTimestamp(),
  });
  expiredBatch.update(doc(joinerDb, "households/hA"), {
    memberIds: arrayUnion("joiner"),
    updatedAt: serverTimestamp(),
  });
  await assertFails(expiredBatch.commit());

  // OWNER role escalation via valid invite denied
  const escalateBatch = writeBatch(joinerDb);
  escalateBatch.set(doc(joinerDb, "households/hA/members/joiner"), {
    role: "OWNER",
    inviteCode: "VALID1",
    joinedAt: serverTimestamp(),
    updatedAt: serverTimestamp(),
  });
  escalateBatch.update(doc(joinerDb, "households/hA"), {
    memberIds: arrayUnion("joiner"),
    updatedAt: serverTimestamp(),
  });
  await assertFails(escalateBatch.commit());

  // Valid invite batch succeeds
  const validBatch = writeBatch(joinerDb);
  validBatch.set(doc(joinerDb, "households/hA/members/joiner"), {
    role: "MEMBER",
    inviteCode: "VALID1",
    joinedAt: serverTimestamp(),
    updatedAt: serverTimestamp(),
  });
  validBatch.update(doc(joinerDb, "households/hA"), {
    memberIds: arrayUnion("joiner"),
    updatedAt: serverTimestamp(),
  });
  await assertSucceeds(validBatch.commit());
});

test("F8: stockEvents delete is denied standalone and allowed only atomically with household delete by OWNER", async () => {
  const memberDb = testEnv.authenticatedContext("memberA").firestore();
  const ownerDb = testEnv.authenticatedContext("ownerA").firestore();
  const eventRef = doc(memberDb, "households/hA/stockEvents/eDelete1");
  const ownerEventRef = doc(ownerDb, "households/hA/stockEvents/eDelete1");

  await assertSucceeds(
    setDoc(eventRef, {
      ingredientId: "milk",
      type: "ADJUST",
      deltaQty: -50,
      unit: "ML",
      createdBy: "memberA",
      createdAt: nowTs(),
    }),
  );

  // Normal update and standalone delete by OWNER denied while household exists
  await assertFails(updateDoc(ownerEventRef, { deltaQty: 0 }));
  await assertFails(deleteDoc(ownerEventRef));

  // OWNER deleting stockEvent + updating household (not deleting it) denied
  const ownerUpdateBatch = writeBatch(ownerDb);
  ownerUpdateBatch.delete(ownerEventRef);
  ownerUpdateBatch.update(doc(ownerDb, "households/hA"), { updatedAt: serverTimestamp() });
  await assertFails(ownerUpdateBatch.commit());

  // MEMBER attempting atomic stockEvent + household delete denied
  const memberDeleteBatch = writeBatch(memberDb);
  memberDeleteBatch.delete(eventRef);
  memberDeleteBatch.delete(doc(memberDb, "households/hA"));
  await assertFails(memberDeleteBatch.commit());

  // OWNER atomic delete of stockEvents + members + household doc succeeds
  const ownerDeleteBatch = writeBatch(ownerDb);
  ownerDeleteBatch.delete(ownerEventRef);
  ownerDeleteBatch.delete(doc(ownerDb, "households/hA/members/memberA"));
  ownerDeleteBatch.delete(doc(ownerDb, "households/hA/members/viewerA"));
  ownerDeleteBatch.delete(doc(ownerDb, "households/hA/members/ownerA"));
  ownerDeleteBatch.delete(doc(ownerDb, "households/hA"));
  await assertSucceeds(ownerDeleteBatch.commit());
});

test("F7: co-OWNER self-leave requires surviving OWNER witness while sole-OWNER stays protected", async () => {
  const aliceDb = testEnv.authenticatedContext("alice").firestore();
  // Create with non-null coOwnerWitnessId denied
  await assertFails(
    setDoc(doc(aliceDb, "households/hWitnessOnCreate"), {
      name: "Bad Home",
      currencyCode: "USD",
      budgetCycleStartDay: 1,
      plan: "FREE",
      memberIds: ["alice"],
      coOwnerWitnessId: "bob",
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    }),
  );

  // Non-owner cannot set coOwnerWitnessId
  const memberDb = testEnv.authenticatedContext("memberA").firestore();
  await assertFails(
    updateDoc(doc(memberDb, "households/hA"), {
      coOwnerWitnessId: "ownerA",
      updatedAt: serverTimestamp(),
    }),
  );

  // Sole OWNER on hA cannot self-leave pointing to self, MEMBER, or non-existent UID
  const ownerADb = testEnv.authenticatedContext("ownerA").firestore();
  for (const badWitness of ["ownerA", "memberA", "viewerA", "nonExistent"]) {
    const badLeave = writeBatch(ownerADb);
    badLeave.delete(doc(ownerADb, "households/hA/members/ownerA"));
    badLeave.update(doc(ownerADb, "households/hA"), {
      memberIds: arrayRemove("ownerA"),
      coOwnerWitnessId: badWitness,
      updatedAt: serverTimestamp(),
    });
    await assertFails(badLeave.commit());
  }

  // Sole OWNER cannot drop self from memberIds without deleting members/{uid}
  await assertFails(
    updateDoc(doc(ownerADb, "households/hA"), {
      memberIds: arrayRemove("ownerA"),
      updatedAt: serverTimestamp(),
    }),
  );

  // Seed a 3-owner household to verify co-owner leave, witness attack defenses,
  // repeated leave reusing coOwnerWitnessId, and final sole-owner protection.
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await setDoc(doc(db, "households/hCo"), {
      name: "Co-Owned Home",
      currencyCode: "JPY",
      budgetCycleStartDay: 1,
      plan: "FREE",
      memberIds: ["o1", "o2", "o3"],
      createdAt: nowTs(),
      updatedAt: nowTs(),
    });
    await setDoc(doc(db, "households/hCo/members/o1"), { role: "OWNER", joinedAt: nowTs() });
    await setDoc(doc(db, "households/hCo/members/o2"), { role: "OWNER", joinedAt: nowTs() });
    await setDoc(doc(db, "households/hCo/members/o3"), { role: "OWNER", joinedAt: nowTs() });
  });

  const o1Db = testEnv.authenticatedContext("o1").firestore();
  const o2Db = testEnv.authenticatedContext("o2").firestore();
  const o3Db = testEnv.authenticatedContext("o3").firestore();

  // Co-OWNER cannot leave without coOwnerWitnessId
  const noWitnessLeave = writeBatch(o1Db);
  noWitnessLeave.delete(doc(o1Db, "households/hCo/members/o1"));
  noWitnessLeave.update(doc(o1Db, "households/hCo"), {
    memberIds: arrayRemove("o1"),
    updatedAt: serverTimestamp(),
  });
  await assertFails(noWitnessLeave.commit());

  // Co-OWNER cannot leave while demoting the named witness OWNER in the same batch
  const demoteWitnessLeave = writeBatch(o1Db);
  demoteWitnessLeave.delete(doc(o1Db, "households/hCo/members/o1"));
  demoteWitnessLeave.update(doc(o1Db, "households/hCo/members/o3"), {
    role: "MEMBER",
    updatedAt: serverTimestamp(),
  });
  demoteWitnessLeave.update(doc(o1Db, "households/hCo"), {
    memberIds: arrayRemove("o1"),
    coOwnerWitnessId: "o3",
    updatedAt: serverTimestamp(),
  });
  await assertFails(demoteWitnessLeave.commit());

  // Co-OWNER cannot leave while deleting the named witness OWNER in the same batch
  const deleteWitnessLeave = writeBatch(o1Db);
  deleteWitnessLeave.delete(doc(o1Db, "households/hCo/members/o1"));
  deleteWitnessLeave.delete(doc(o1Db, "households/hCo/members/o3"));
  deleteWitnessLeave.update(doc(o1Db, "households/hCo"), {
    memberIds: ["o2"],
    coOwnerWitnessId: "o3",
    updatedAt: serverTimestamp(),
  });
  await assertFails(deleteWitnessLeave.commit());

  // Co-OWNER atomic self-leave WITH surviving witness OWNER succeeds (o1 leaves, witness o3)
  const o1Leave = writeBatch(o1Db);
  o1Leave.delete(doc(o1Db, "households/hCo/members/o1"));
  o1Leave.update(doc(o1Db, "households/hCo"), {
    memberIds: arrayRemove("o1"),
    coOwnerWitnessId: "o3",
    updatedAt: serverTimestamp(),
  });
  await assertSucceeds(o1Leave.commit());

  // Second co-OWNER leaves reusing the same coOwnerWitnessId ("o3") succeeds
  const o2Leave = writeBatch(o2Db);
  o2Leave.delete(doc(o2Db, "households/hCo/members/o2"));
  o2Leave.update(doc(o2Db, "households/hCo"), {
    memberIds: arrayRemove("o2"),
    coOwnerWitnessId: "o3",
    updatedAt: serverTimestamp(),
  });
  await assertSucceeds(o2Leave.commit());

  // Last remaining OWNER (o3) cannot self-leave (stale coOwnerWitnessId points to self)
  const o3Leave = writeBatch(o3Db);
  o3Leave.delete(doc(o3Db, "households/hCo/members/o3"));
  o3Leave.update(doc(o3Db, "households/hCo"), {
    memberIds: arrayRemove("o3"),
    coOwnerWitnessId: "o3",
    updatedAt: serverTimestamp(),
  });
  await assertFails(o3Leave.commit());

  // Last remaining OWNER (o3) also cannot delete member doc alone while household survives
  await assertFails(deleteDoc(doc(o3Db, "households/hCo/members/o3")));
});

test("F4: deletingAt teardown marker freezes household, blocks new stockEvents, and enables chunked OWNER delete", async () => {
  const aliceDb = testEnv.authenticatedContext("alice").firestore();
  const memberDb = testEnv.authenticatedContext("memberA").firestore();
  const ownerDb = testEnv.authenticatedContext("ownerA").firestore();
  const joinerDb = testEnv.authenticatedContext("joiner").firestore();

  // Seed an unexpired invite and two stockEvents
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await setDoc(doc(db, "households/hA/invites/JOINF4"), {
      code: "JOINF4",
      role: "MEMBER",
      expiresAt: futureTs(),
      createdBy: "ownerA",
      createdAt: nowTs(),
    });
  });
  await assertSucceeds(
    setDoc(doc(memberDb, "households/hA/stockEvents/evChunk1"), {
      ingredientId: "milk",
      type: "ADJUST",
      deltaQty: -10,
      unit: "ML",
      createdBy: "memberA",
      createdAt: nowTs(),
    }),
  );
  await assertSucceeds(
    setDoc(doc(memberDb, "households/hA/stockEvents/evChunk2"), {
      ingredientId: "milk",
      type: "ADJUST",
      deltaQty: -20,
      unit: "ML",
      createdBy: "memberA",
      createdAt: nowTs(),
    }),
  );

  // Household create with non-null deletingAt is denied; explicit null is allowed
  await assertFails(
    setDoc(doc(aliceDb, "households/hBadDeleting"), {
      name: "Bad Teardown Home",
      currencyCode: "USD",
      budgetCycleStartDay: 1,
      plan: "FREE",
      memberIds: ["alice"],
      deletingAt: nowTs(),
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    }),
  );
  await assertSucceeds(
    setDoc(doc(aliceDb, "households/hNullDeleting"), {
      name: "Null Teardown Home",
      currencyCode: "USD",
      budgetCycleStartDay: 1,
      plan: "FREE",
      memberIds: ["alice"],
      deletingAt: null,
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    }),
  );

  // Non-owner (MEMBER) cannot set deletingAt
  await assertFails(
    updateDoc(doc(memberDb, "households/hA"), {
      deletingAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    }),
  );

  // Standalone stockEvents delete remains denied when deletingAt is absent or null
  await assertFails(deleteDoc(doc(ownerDb, "households/hA/stockEvents/evChunk1")));
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await setDoc(doc(db, "households/hNullDeleting/members/alice"), {
      role: "OWNER",
      joinedAt: nowTs(),
    });
    await setDoc(doc(db, "households/hNullDeleting/stockEvents/evNull1"), {
      ingredientId: "milk",
      type: "ADJUST",
      deltaQty: -5,
      createdBy: "alice",
      createdAt: nowTs(),
    });
  });
  await assertFails(deleteDoc(doc(aliceDb, "households/hNullDeleting/stockEvents/evNull1")));

  // OWNER cannot sneak deletingAt into a normal update or use client-supplied timestamps
  await assertFails(
    updateDoc(doc(ownerDb, "households/hA"), {
      name: "Renamed During Teardown",
      deletingAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    }),
  );
  await assertFails(
    updateDoc(doc(ownerDb, "households/hA"), {
      deletingAt: futureTs(),
      updatedAt: serverTimestamp(),
    }),
  );
  await assertFails(
    updateDoc(doc(ownerDb, "households/hA"), {
      deletingAt: serverTimestamp(),
      updatedAt: futureTs(),
    }),
  );
  await assertFails(
    updateDoc(doc(ownerDb, "households/hA"), {
      deletingAt: null,
      updatedAt: serverTimestamp(),
    }),
  );

  // OWNER sets deletingAt == request.time with updatedAt == request.time
  await assertSucceeds(
    updateDoc(doc(ownerDb, "households/hA"), {
      deletingAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    }),
  );

  // Once deletingAt != null, ALL household updates are denied (unset, mutate, rename, self-leave, invite join)
  await assertFails(
    updateDoc(doc(ownerDb, "households/hA"), {
      deletingAt: null,
      updatedAt: serverTimestamp(),
    }),
  );
  await assertFails(
    updateDoc(doc(ownerDb, "households/hA"), {
      deletingAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    }),
  );
  await assertFails(
    updateDoc(doc(ownerDb, "households/hA"), {
      name: "Post-Teardown Rename",
      updatedAt: serverTimestamp(),
    }),
  );
  const memberLeaveAfterDelete = writeBatch(memberDb);
  memberLeaveAfterDelete.delete(doc(memberDb, "households/hA/members/memberA"));
  memberLeaveAfterDelete.update(doc(memberDb, "households/hA"), {
    memberIds: arrayRemove("memberA"),
    updatedAt: serverTimestamp(),
  });
  await assertFails(memberLeaveAfterDelete.commit());

  const inviteJoinAfterDelete = writeBatch(joinerDb);
  inviteJoinAfterDelete.set(doc(joinerDb, "households/hA/members/joiner"), {
    role: "MEMBER",
    inviteCode: "JOINF4",
    joinedAt: serverTimestamp(),
    updatedAt: serverTimestamp(),
  });
  inviteJoinAfterDelete.update(doc(joinerDb, "households/hA"), {
    memberIds: arrayUnion("joiner"),
    updatedAt: serverTimestamp(),
  });
  await assertFails(inviteJoinAfterDelete.commit());

  // stockEvents create is denied once deletingAt != null (for both MEMBER and OWNER)
  await assertFails(
    setDoc(doc(memberDb, "households/hA/stockEvents/evBlockedMember"), {
      ingredientId: "milk",
      type: "ADJUST",
      deltaQty: -5,
      createdBy: "memberA",
      createdAt: nowTs(),
    }),
  );
  await assertFails(
    setDoc(doc(ownerDb, "households/hA/stockEvents/evBlockedOwner"), {
      ingredientId: "milk",
      type: "ADJUST",
      deltaQty: -5,
      createdBy: "ownerA",
      createdAt: nowTs(),
    }),
  );

  // Other subcollection writes are also frozen once deletingAt != null
  await assertFails(
    setDoc(doc(memberDb, "households/hA/ingredients/blockedIng"), {
      name: "Blocked Bread",
    }),
  );
  await assertFails(
    updateDoc(doc(memberDb, "households/hA/ingredients/milk"), {
      name: "Mutated Milk",
    }),
  );
  await assertFails(
    setDoc(doc(ownerDb, "households/hA/invites/BLKF4"), {
      code: "BLKF4",
      role: "MEMBER",
      expiresAt: futureTs(),
      createdBy: "ownerA",
      createdAt: nowTs(),
    }),
  );

  // MEMBER cannot delete stockEvents even when deletingAt != null
  await assertFails(deleteDoc(doc(memberDb, "households/hA/stockEvents/evChunk1")));

  // OWNER can still delete ingredients and stockEvents in separate batches while household doc exists
  await assertSucceeds(deleteDoc(doc(ownerDb, "households/hA/ingredients/milk")));
  const chunkBatch = writeBatch(ownerDb);
  chunkBatch.delete(doc(ownerDb, "households/hA/stockEvents/evChunk1"));
  chunkBatch.delete(doc(ownerDb, "households/hA/stockEvents/evChunk2"));
  await assertSucceeds(chunkBatch.commit());

  // OWNER then deletes members and the household doc in the final batch
  const finalBatch = writeBatch(ownerDb);
  finalBatch.delete(doc(ownerDb, "households/hA/members/memberA"));
  finalBatch.delete(doc(ownerDb, "households/hA/members/viewerA"));
  finalBatch.delete(doc(ownerDb, "households/hA/members/ownerA"));
  finalBatch.delete(doc(ownerDb, "households/hA"));
  await assertSucceeds(finalBatch.commit());
});
