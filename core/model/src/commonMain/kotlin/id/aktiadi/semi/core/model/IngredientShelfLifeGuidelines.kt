package id.aktiadi.semi.core.model

import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

val IngredientCategory.displayLabel: String
    get() = when (this) {
        IngredientCategory.VEGETABLES -> "Vegetables"
        IngredientCategory.FRUITS -> "Fruits"
        IngredientCategory.MEAT_POULTRY -> "Meat & Poultry"
        IngredientCategory.SEAFOOD -> "Seafood"
        IngredientCategory.DAIRY_EGGS -> "Dairy & Eggs"
        IngredientCategory.TOFU_SOY_PLANT -> "Tofu & Plant Protein"
        IngredientCategory.GRAINS_NOODLES -> "Grains & Noodles"
        IngredientCategory.SEASONING_SAUCE -> "Seasoning & Sauces"
        IngredientCategory.BEVERAGES -> "Beverages"
        IngredientCategory.FROZEN_READY -> "Frozen Foods"
        IngredientCategory.SNACKS_BAKERY -> "Bakery & Snacks"
        IngredientCategory.OTHER -> "Other"
    }

data class IngredientCategoryDefaults(
    val defaultZone: StorageZone,
    val trackingMode: TrackingMode,
    val baseUnit: UnitType,
)

/**
 * Pure reference table providing smart defaults, typical shelf-life offsets, and
 * lightweight EN / ID / JP keyword category suggestions for raw grocery ingredients.
 * (Distinct from [FoodSafetyGuidelines], which governs cooked leftovers.)
 */
object IngredientShelfLifeGuidelines {

    fun defaultsFor(category: IngredientCategory): IngredientCategoryDefaults = when (category) {
        IngredientCategory.VEGETABLES -> IngredientCategoryDefaults(StorageZone.FRIDGE, TrackingMode.EXACT, UnitType.GRAM)
        IngredientCategory.FRUITS -> IngredientCategoryDefaults(StorageZone.FRIDGE, TrackingMode.EXACT, UnitType.GRAM)
        IngredientCategory.MEAT_POULTRY -> IngredientCategoryDefaults(StorageZone.FRIDGE, TrackingMode.EXACT, UnitType.GRAM)
        IngredientCategory.SEAFOOD -> IngredientCategoryDefaults(StorageZone.FRIDGE, TrackingMode.EXACT, UnitType.GRAM)
        IngredientCategory.DAIRY_EGGS -> IngredientCategoryDefaults(StorageZone.FRIDGE, TrackingMode.EXACT, UnitType.MILLILITER)
        IngredientCategory.TOFU_SOY_PLANT -> IngredientCategoryDefaults(StorageZone.FRIDGE, TrackingMode.EXACT, UnitType.GRAM)
        IngredientCategory.GRAINS_NOODLES -> IngredientCategoryDefaults(StorageZone.PANTRY, TrackingMode.EXACT, UnitType.GRAM)
        IngredientCategory.SEASONING_SAUCE -> IngredientCategoryDefaults(StorageZone.PANTRY, TrackingMode.LEVEL, UnitType.MILLILITER)
        IngredientCategory.BEVERAGES -> IngredientCategoryDefaults(StorageZone.FRIDGE, TrackingMode.EXACT, UnitType.MILLILITER)
        IngredientCategory.FROZEN_READY -> IngredientCategoryDefaults(StorageZone.FREEZER, TrackingMode.EXACT, UnitType.GRAM)
        IngredientCategory.SNACKS_BAKERY -> IngredientCategoryDefaults(StorageZone.PANTRY, TrackingMode.EXACT, UnitType.GRAM)
        IngredientCategory.OTHER -> IngredientCategoryDefaults(StorageZone.PANTRY, TrackingMode.EXACT, UnitType.GRAM)
    }

    /**
     * Suggested safe/quality shelf-life window in days from purchase/stocking date.
     * Returns `null` when storage in [zone] is inappropriate/ambiguous (e.g. raw meat,
     * seafood, dairy, or fresh tofu in PANTRY) or for [IngredientCategory.OTHER].
     */
    fun suggestedShelfLifeDays(category: IngredientCategory, zone: StorageZone): Int? = when (category) {
        IngredientCategory.VEGETABLES -> when (zone) {
            StorageZone.FRIDGE -> 7
            StorageZone.FREEZER -> 180
            StorageZone.PANTRY -> 5
        }
        IngredientCategory.FRUITS -> when (zone) {
            StorageZone.FRIDGE -> 7
            StorageZone.FREEZER -> 180
            StorageZone.PANTRY -> 4
        }
        IngredientCategory.MEAT_POULTRY -> when (zone) {
            StorageZone.FRIDGE -> 2
            StorageZone.FREEZER -> 90
            StorageZone.PANTRY -> null
        }
        IngredientCategory.SEAFOOD -> when (zone) {
            StorageZone.FRIDGE -> 2
            StorageZone.FREEZER -> 90
            StorageZone.PANTRY -> null
        }
        IngredientCategory.DAIRY_EGGS -> when (zone) {
            StorageZone.FRIDGE -> 10
            StorageZone.FREEZER -> 60
            StorageZone.PANTRY -> null
        }
        IngredientCategory.TOFU_SOY_PLANT -> when (zone) {
            StorageZone.FRIDGE -> 5
            StorageZone.FREEZER -> 90
            StorageZone.PANTRY -> null
        }
        IngredientCategory.GRAINS_NOODLES -> when (zone) {
            StorageZone.FRIDGE -> 7
            StorageZone.FREEZER -> 90
            StorageZone.PANTRY -> 180
        }
        IngredientCategory.SEASONING_SAUCE -> when (zone) {
            StorageZone.FRIDGE -> 180
            StorageZone.FREEZER -> null
            StorageZone.PANTRY -> 365
        }
        IngredientCategory.BEVERAGES -> when (zone) {
            StorageZone.FRIDGE -> 7
            StorageZone.FREEZER -> null
            StorageZone.PANTRY -> 180
        }
        IngredientCategory.FROZEN_READY -> when (zone) {
            StorageZone.FRIDGE -> 2
            StorageZone.FREEZER -> 90
            StorageZone.PANTRY -> null
        }
        IngredientCategory.SNACKS_BAKERY -> when (zone) {
            StorageZone.FRIDGE -> 7
            StorageZone.FREEZER -> 60
            StorageZone.PANTRY -> 14
        }
        IngredientCategory.OTHER -> null
    }

    fun suggestedExpiryDate(
        baseDate: LocalDate,
        category: IngredientCategory,
        zone: StorageZone,
    ): LocalDate? = suggestedShelfLifeDays(category, zone)?.let { days ->
        baseDate.plus(DatePeriod(days = days))
    }

    private data class CompiledRule(
        val category: IngredientCategory,
        val keyword: String,
        val asciiRegex: Regex?,
    )

    // Precompiled rules ordered from most-specific modifiers/dishes to generic nouns so
    // food-safety-critical categories (fresh meat, seafood, veg, fruit, dairy) are never
    // shadowed by seasonings or ambiguous single-character kanji.
    private val COMPILED_RULES: List<CompiledRule> = buildRules(
        IngredientCategory.FROZEN_READY to listOf(
            "ice cream", "es krim", "frozen", "beku", "nugget", "gyoza", "edamame",
            "冷凍", "アイス", "餃子",
        ),
        IngredientCategory.TOFU_SOY_PLANT to listOf("油揚げ", "厚揚げ"),
        IngredientCategory.FRUITS to listOf("すいか", "スイカ"),
        IngredientCategory.VEGETABLES to listOf(
            "bell pepper", "green pepper", "red pepper", "yellow pepper", "jalapeno", "jalapeño",
            "sugar snap", "sweet potato", "green bean", "bean sprout",
            "水菜", "貝割れ", "かいわれ",
        ),
        IngredientCategory.SEAFOOD to listOf(
            "塩鮭", "塩サバ", "塩さば", "塩タラ", "塩だら",
            "salmon", "tuna", "shrimp", "prawn", "squid", "crab", "clam", "mussel", "mackerel",
            "sardine", "anchovy", "fish", "seafood", "ikan", "udang", "cumi", "kepiting", "kerang", "teri",
            "魚", "鮭", "サーモン", "まぐろ", "えび", "海老", "ほたて", "あさり", "しじみ", "たこ", "さば",
        ),
        // Evaluate DAIRY_EGGS before MEAT_POULTRY so Japanese "牛乳" (milk) matches DAIRY_EGGS, not "牛" (beef).
        // Put coconut milk / condensed milk / milk powder ahead in SEASONING_SAUCE (below) via explicit check first.
        IngredientCategory.SEASONING_SAUCE to listOf(
            "garlic powder", "onion powder", "chili powder", "curry powder", "baking powder",
            "fish sauce", "condensed milk", "milk powder", "coconut milk", "santan", "bubuk",
        ),
        IngredientCategory.BEVERAGES to listOf(
            "green tea", "black tea", "orange juice", "apple juice", "soy milk", "susu kedelai",
            "ミネラルウォーター", "お茶", "緑茶", "紅茶", "コーヒー", "ジュース", "炭酸",
        ),
        IngredientCategory.MEAT_POULTRY to listOf(
            "塩豚", "塩鶏",
            "chicken", "beef", "pork", "lamb", "turkey", "duck", "bacon", "ham", "sausage", "steak", "meat",
            "ayam", "sapi", "babi", "kambing", "bebek", "sosis", "bakso", "daging",
            "鶏", "豚", "牛肉", "牛もも", "牛バラ", "肉", "ベーコン", "ハム", "ソーセージ",
        ),
        IngredientCategory.DAIRY_EGGS to listOf(
            "milk", "egg", "eggs", "cheese", "butter", "yogurt", "yoghurt", "cream", "kefir", "whey",
            "susu", "telur", "keju", "mentega", "margarin", "krim",
            "牛乳", "ミルク", "卵", "たまご", "チーズ", "バター", "ヨーグルト", "生クリーム",
        ),
        IngredientCategory.TOFU_SOY_PLANT to listOf(
            "tofu", "tahu", "tempe", "tempeh", "natto", "seitan", "tvp",
            "豆腐", "納豆",
        ),
        IngredientCategory.SEASONING_SAUCE to listOf(
            "soy sauce", "oyster sauce", "chili sauce", "tomato sauce", "teriyaki sauce",
            "sesame oil", "olive oil", "cooking oil", "vegetable oil",
            "kecap", "saus", "sambal", "terasi",
            "garam", "gula", "lada", "merica", "minyak", "kaldu", "cuka", "bumbu", "ketumbar", "kunyit",
            "salt", "sugar", "pepper", "oil", "vinegar", "sauce", "spice", "seasoning",
            "miso", "shoyu", "mirin", "dashi", "ketchup", "mayo", "mayonnaise", "mustard", "honey",
            "塩", "砂糖", "醤油", "味噌", "みそ", "酢", "みりん", "油", "こしょう", "胡椒", "ソース", "だし", "マヨネーズ",
        ),
        IngredientCategory.BEVERAGES to listOf(
            "coffee", "kopi", "tea", "teh", "juice", "jus", "soda", "sparkling", "cola", "water", "air mineral",
        ),
        IngredientCategory.SNACKS_BAKERY to listOf(
            "bread", "toast", "bagel", "croissant", "cake", "cookie", "biscuit", "cracker", "chips",
            "chocolate", "candy", "snack", "roti", "kue", "biskuit", "kerupuk", "keripik", "cokelat",
            "パン", "食パン", "ケーキ", "クッキー", "チョコ", "お菓子", "せんべい",
        ),
        IngredientCategory.GRAINS_NOODLES to listOf(
            "rice", "pasta", "spaghetti", "noodle", "ramen", "udon", "soba", "flour", "oat", "cereal",
            "quinoa", "barley", "wheat", "beras", "nasi", "mie", "bihun", "kwetiau", "tepung", "terigu",
            "米", "ご飯", "ごはん", "パスタ", "うどん", "そば", "ラーメン", "麺", "小麦粉", "オートミール",
        ),
        IngredientCategory.FRUITS to listOf(
            "apple", "banana", "orange", "lemon", "lime", "grape", "berry", "strawberry", "blueberry",
            "mango", "melon", "watermelon", "pineapple", "pear", "peach", "avocado", "kiwi", "papaya",
            "apel", "pisang", "jeruk", "anggur", "stroberi", "mangga", "semangka", "nanas", "pepaya", "alpukat",
            "りんご", "バナナ", "みかん", "オレンジ", "レモン", "ぶどう", "いちご", "もも", "梨", "キウイ", "アボカド",
        ),
        IngredientCategory.VEGETABLES to listOf(
            "spinach", "carrot", "onion", "garlic", "tomato", "potato", "broccoli", "cabbage", "lettuce",
            "cucumber", "eggplant", "mushroom", "corn", "celery", "radish", "ginger", "scallion", "leek",
            "chili", "chilli", "bayam", "kangkung", "wortel", "bawang", "tomat", "kentang", "brokoli",
            "kubis", "kol", "selada", "timun", "terong", "jamur", "jagung", "cabe", "cabai", "tauge",
            "buncis", "daun", "jahe",
            "野菜", "ほうれん草", "にんじん", "玉ねぎ", "にんにく", "トマト", "じゃがいも", "ブロッコリー",
            "キャベツ", "レタス", "きゅうり", "なす", "きのこ", "もやし", "ねぎ", "大根", "ピーマン",
        ),
    )

    private fun buildRules(vararg groups: Pair<IngredientCategory, List<String>>): List<CompiledRule> =
        groups.flatMap { (category, keywords) ->
            keywords.map { keyword ->
                val isAscii = keyword.all { it.code < 128 }
                val regex = if (isAscii) {
                    // Use word boundaries for ASCII tokens so "tea" != "steak" and "oat" != "goat".
                    Regex("(^|[^a-z0-9])${Regex.escape(keyword)}([^a-z0-9]|$)")
                } else {
                    null
                }
                CompiledRule(category, keyword, regex)
            }
        }

    fun suggestCategoryFromName(name: String): IngredientCategory? {
        val normalized = name.trim().lowercase().replace(Regex("\\s+"), " ")
        if (normalized.isEmpty()) return null
        return COMPILED_RULES.firstOrNull { rule ->
            val regex = rule.asciiRegex
            if (regex != null) regex.containsMatchIn(normalized) else normalized.contains(rule.keyword)
        }?.category
    }
}
