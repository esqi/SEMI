package id.aktiadi.semi.core.model

val IngredientForm.displayLabel: String
    get() = when (this) {
        IngredientForm.FRESH_WHOLE -> "Fresh Whole"
        IngredientForm.FRESH_CUT -> "Fresh Cut / Fillet"
        IngredientForm.GROUND_MINCED -> "Ground / Minced"
        IngredientForm.DRIED -> "Dried"
        IngredientForm.POWDER -> "Powder"
        IngredientForm.PASTE_PUREE -> "Paste / Puree"
        IngredientForm.LIQUID -> "Liquid / Sauce"
        IngredientForm.FROZEN -> "Frozen"
        IngredientForm.CANNED_JARRED -> "Canned / Jarred"
        IngredientForm.COOKED_FRIED -> "Cooked / Fried"
        IngredientForm.FERMENTED -> "Fermented"
        IngredientForm.OTHER -> "Other"
    }

data class CanonicalMatch(
    val canonical: CanonicalIngredient,
    val score: Int,
    val formMatches: Boolean,
)

private data class FormRule(
    val form: IngredientForm,
    val keywords: List<String>,
)

object CanonicalIngredientCatalog {
    const val MAX_ALIASES = 30
    const val MAX_SEARCH_TOKENS = 60
    const val MAX_SLUG_LENGTH = 120

    private val whitespaceRegex = Regex("""\s+""")
    private val nonSlugRegex = Regex("""[^a-z0-9]+""")
    private val asciiTokenRegex = Regex("""[a-z0-9]+""")
    private val punctuationRegex = Regex("""[.,;:!?()\[\]{}'"`´/\\|+&~*^%$#@<>=-]+""")

    private fun isCjkOrKanaChar(ch: Char): Boolean =
        ch in '\u3040'..'\u309F' ||
            ch in '\u30A0'..'\u30FF' ||
            ch in '\u4E00'..'\u9FFF' ||
            ch in '\u3400'..'\u4DBF' ||
            ch == 'ー'

    private fun extractCjkRuns(text: String): List<String> {
        val runs = mutableListOf<String>()
        val current = StringBuilder()
        for (ch in text) {
            if (isCjkOrKanaChar(ch)) {
                current.append(ch)
            } else if (current.isNotEmpty()) {
                runs.add(current.toString())
                current.clear()
            }
        }
        if (current.isNotEmpty()) runs.add(current.toString())
        return runs
    }

    private val diacriticFoldMap: Map<Char, Char> = mapOf(
        'á' to 'a', 'à' to 'a', 'â' to 'a', 'ä' to 'a', 'ã' to 'a', 'å' to 'a',
        'é' to 'e', 'è' to 'e', 'ê' to 'e', 'ë' to 'e',
        'í' to 'i', 'ì' to 'i', 'î' to 'i', 'ï' to 'i',
        'ó' to 'o', 'ò' to 'o', 'ô' to 'o', 'ö' to 'o', 'õ' to 'o',
        'ú' to 'u', 'ù' to 'u', 'û' to 'u', 'ü' to 'u',
        'ñ' to 'n', 'ç' to 'c',
    )

    private val formRules: List<FormRule> = listOf(
        // Specific compound / override checks must precede broad keywords.
        FormRule(
            IngredientForm.DRIED,
            listOf("tepung roti", "tepung panir", "breadcrumbs", "パン粉"),
        ),
        FormRule(
            IngredientForm.PASTE_PUREE,
            listOf("cabai giling", "cabe giling", "saus sambal", "paste", "puree", "purée", "sambal ulek", "ペースト", "ピューレ"),
        ),
        FormRule(
            IngredientForm.LIQUID,
            listOf("minyak goreng", "minyak", "saus", "cuka beras", "cuka", "kaldu dashi", "sauce", "kecap", "oil", "milk", "susu", "santan", "broth", "stock", "juice", "jus", "vinegar", "syrup", "sirup", "mirin", "sake", "汁", "油", "醤油", "酢"),
        ),
        FormRule(
            IngredientForm.FERMENTED,
            listOf("fermented", "tempe", "tempeh", "miso", "gochujang", "kimchi", "natto", "yogurt", "yoghurt", "tape", "tauco", "fermentasi", "shrimp paste", "terasi", "belacan", "味噌", "納豆", "キムチ", "ヨーグルト"),
        ),
        // POWDER must precede DRIED and GROUND_MINCED so "garlic powder" / "ground coffee" -> POWDER.
        FormRule(
            IngredientForm.POWDER,
            listOf("ground coffee", "powder", "powdered", "bubuk", "tepung", "flour", "starch", "パウダー", "粉", "粉末"),
        ),
        FormRule(
            IngredientForm.GROUND_MINCED,
            listOf("ground", "minced", "cincang", "giling", "keema", "ひき肉", "挽肉", "ミンチ", "みじん切り"),
        ),
        FormRule(
            IngredientForm.COOKED_FRIED,
            listOf("fried", "roasted", "baked", "cooked", "goreng", "panggang", "bakar", "matang", "揚げ", "焼き", "炒め", "茹で"),
        ),
        FormRule(
            IngredientForm.FROZEN,
            listOf("frozen", "beku", "冷凍"),
        ),
        FormRule(
            IngredientForm.CANNED_JARRED,
            listOf("canned", "tinned", "jarred", "kaleng", "condensed", "kental manis", "evaporated", "缶詰", "缶", "瓶詰"),
        ),
        FormRule(
            IngredientForm.DRIED,
            listOf("dried", "dry", "kering", "beras", "ebi", "flaked", "flakes", "干し", "乾燥", "ドライ"),
        ),
        FormRule(
            IngredientForm.FRESH_CUT,
            listOf(
                "fillet", "breast", "dada", "thigh", "paha", "wing", "sayap", "loin", "belly",
                "slice", "sliced", "diced", "chopped", "strip", "strips", "steak", "cutlet",
                "むね", "もも", "ささみ", "ロース", "バラ", "切り身",
            ),
        ),
    )

    private data class CompiledFormRule(
        val form: IngredientForm,
        val asciiPatterns: List<Regex>,
        val cjkKeywords: List<String>,
    )

    private val compiledFormRules: List<CompiledFormRule> = formRules.map { rule ->
        val ascii = mutableListOf<Regex>()
        val cjk = mutableListOf<String>()
        for (kw in rule.keywords) {
            if (kw.all { it.code < 128 }) {
                ascii.add(Regex("\\b${Regex.escape(kw)}\\b", RegexOption.IGNORE_CASE))
            } else {
                cjk.add(kw)
            }
        }
        CompiledFormRule(rule.form, ascii, cjk)
    }

    fun normalizeText(raw: String): String {
        val lower = raw.trim().lowercase()
        val folded = buildString(lower.length) {
            for (ch in lower) {
                append(diacriticFoldMap[ch] ?: ch)
            }
        }
        return folded
            .replace(punctuationRegex, " ")
            .replace(whitespaceRegex, " ")
            .trim()
    }

    fun slugifyConcept(raw: String): String {
        val normalized = normalizeText(raw)
        if (normalized.isEmpty()) return "item"
        val asciiSlug = normalized
            .replace(nonSlugRegex, "_")
            .trim('_')
            .take(80)
            .trim('_')
        if (asciiSlug.isNotEmpty() && asciiSlug.length >= normalized.count { it.code < 128 && it.isLetterOrDigit() }) {
            // Only use pure ASCII slug when input is predominantly ASCII (avoids "みょうが" + "ごぼう" colliding).
            val hasNonAscii = normalized.any { it.code >= 128 }
            if (!hasNonAscii) return asciiSlug
        }
        return "u_${fnv1a64Hex(normalized)}"
    }

    private fun fnv1a64Hex(input: String): String {
        var hash = -0x340d631b7bdddcdbL // 14695981039346656037UL as signed Long
        val prime = 0x100000001b3L
        for (b in input.encodeToByteArray()) {
            hash = hash xor (b.toLong() and 0xffL)
            hash *= prime
        }
        return hash.toULong().toString(16).padStart(16, '0')
    }

    fun buildCanonicalSlug(baseConcept: String, form: IngredientForm): CanonicalIngredientId {
        val concept = slugifyConcept(baseConcept)
        val suffix = "__${form.name.lowercase()}"
        val maxConceptLen = (MAX_SLUG_LENGTH - suffix.length).coerceAtLeast(1)
        return CanonicalIngredientId("${concept.take(maxConceptLen).trim('_')}$suffix")
    }

    fun tokenize(vararg texts: String): List<String> {
        val tokens = LinkedHashSet<String>()
        for (text in texts) {
            val normalized = normalizeText(text)
            if (normalized.isEmpty()) continue
            if (normalized.encodeToByteArray().size <= 64) {
                tokens.add(normalized)
            }
            for (m in asciiTokenRegex.findAll(normalized)) {
                val tok = m.value
                if (tok.isNotEmpty() && tok.encodeToByteArray().size <= 64) {
                    tokens.add(tok)
                }
            }
            for (run in extractCjkRuns(normalized)) {
                if (run.encodeToByteArray().size <= 64) {
                    tokens.add(run)
                }
                if (run.length in 3..12) {
                    // Add 2-char prefixes/bigrams to make Japanese substring search reliable on Spark.
                    for (i in 0..run.length - 2) {
                        val sub = run.substring(i, i + 2)
                        if (sub.encodeToByteArray().size <= 64) {
                            tokens.add(sub)
                        }
                    }
                }
            }
            if (tokens.size >= MAX_SEARCH_TOKENS) break
        }
        return tokens.take(MAX_SEARCH_TOKENS)
    }

    fun detectFormFromName(name: String): IngredientForm? {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return null
        val normalized = normalizeText(trimmed)
        for (rule in compiledFormRules) {
            if (rule.asciiPatterns.any { it.containsMatchIn(normalized) }) {
                return rule.form
            }
            if (rule.cjkKeywords.any { trimmed.contains(it) }) {
                return rule.form
            }
        }
        return null
    }

    private fun seed(
        concept: String,
        form: IngredientForm,
        name: String,
        category: IngredientCategory,
        zone: StorageZone,
        unit: UnitType,
        vararg aliases: String,
    ): CanonicalIngredient {
        val allAliases = (listOf(name) + aliases.toList())
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinctBy { normalizeText(it) }
        return CanonicalIngredient(
            id = buildCanonicalSlug(concept, form),
            canonicalName = name,
            baseConcept = concept,
            form = form,
            category = category,
            defaultZone = zone,
            baseUnit = unit,
            aliases = allAliases,
            searchTokens = tokenize(*allAliases.toTypedArray()),
            isBuiltIn = true,
        )
    }

    val BUILT_IN_INGREDIENTS: List<CanonicalIngredient> = buildList {
        // --- Aromatics & Alliums (form-separated) ---
        add(seed("garlic", IngredientForm.FRESH_WHOLE, "Garlic", IngredientCategory.VEGETABLES, StorageZone.PANTRY, UnitType.GRAM, "Bawang putih", "にんにく", "ニンニク", "Fresh garlic"))
        add(seed("garlic", IngredientForm.GROUND_MINCED, "Minced Garlic", IngredientCategory.SEASONING_SAUCE, StorageZone.FRIDGE, UnitType.GRAM, "Bawang putih cincang", "Garlic paste minced", "おろしにんにく", "刻みにんにく"))
        add(seed("garlic", IngredientForm.POWDER, "Garlic Powder", IngredientCategory.SEASONING_SAUCE, StorageZone.PANTRY, UnitType.GRAM, "Bawang putih bubuk", "Bubuk bawang putih", "ガーリックパウダー", "にんにくパウダー"))
        add(seed("garlic", IngredientForm.COOKED_FRIED, "Fried Garlic", IngredientCategory.SEASONING_SAUCE, StorageZone.PANTRY, UnitType.GRAM, "Bawang putih goreng", "Crispy garlic", "フライドガーリック"))
        add(seed("shallot", IngredientForm.FRESH_WHOLE, "Shallot", IngredientCategory.VEGETABLES, StorageZone.PANTRY, UnitType.GRAM, "Bawang merah", "エシャロット", "シャロット"))
        add(seed("shallot", IngredientForm.COOKED_FRIED, "Fried Shallot", IngredientCategory.SEASONING_SAUCE, StorageZone.PANTRY, UnitType.GRAM, "Bawang goreng", "Crispy fried shallot", "フライドオニオン"))
        add(seed("onion", IngredientForm.FRESH_WHOLE, "Onion", IngredientCategory.VEGETABLES, StorageZone.PANTRY, UnitType.GRAM, "Bawang bombay", "Yellow onion", "玉ねぎ", "たまねぎ"))
        add(seed("onion", IngredientForm.POWDER, "Onion Powder", IngredientCategory.SEASONING_SAUCE, StorageZone.PANTRY, UnitType.GRAM, "Bawang bombay bubuk", "オニオンパウダー"))
        add(seed("red_onion", IngredientForm.FRESH_WHOLE, "Red Onion", IngredientCategory.VEGETABLES, StorageZone.PANTRY, UnitType.GRAM, "Bawang bombay merah", "紫玉ねぎ"))
        add(seed("scallion", IngredientForm.FRESH_WHOLE, "Scallion", IngredientCategory.VEGETABLES, StorageZone.FRIDGE, UnitType.GRAM, "Green onion", "Spring onion", "Daun bawang", "長ねぎ", "青ねぎ", "ねぎ"))
        add(seed("leek", IngredientForm.FRESH_WHOLE, "Leek", IngredientCategory.VEGETABLES, StorageZone.FRIDGE, UnitType.GRAM, "Daun bawang prei", "ポロねぎ", "リーキ"))
        add(seed("ginger", IngredientForm.FRESH_WHOLE, "Ginger", IngredientCategory.VEGETABLES, StorageZone.FRIDGE, UnitType.GRAM, "Jahe", "生姜", "しょうが"))
        add(seed("ginger", IngredientForm.POWDER, "Ginger Powder", IngredientCategory.SEASONING_SAUCE, StorageZone.PANTRY, UnitType.GRAM, "Jahe bubuk", "ジンジャーパウダー"))
        add(seed("galangal", IngredientForm.FRESH_WHOLE, "Galangal", IngredientCategory.VEGETABLES, StorageZone.FRIDGE, UnitType.GRAM, "Lengkuas", "Laos", "ガランガル"))
        add(seed("lemongrass", IngredientForm.FRESH_WHOLE, "Lemongrass", IngredientCategory.VEGETABLES, StorageZone.FRIDGE, UnitType.PIECE, "Sereh", "Serai", "レモングラス"))
        add(seed("turmeric", IngredientForm.FRESH_WHOLE, "Turmeric", IngredientCategory.VEGETABLES, StorageZone.FRIDGE, UnitType.GRAM, "Kunyit", "ウコン"))
        add(seed("turmeric", IngredientForm.POWDER, "Turmeric Powder", IngredientCategory.SEASONING_SAUCE, StorageZone.PANTRY, UnitType.GRAM, "Kunyit bubuk", "ターメリックパウダー", "ウコンパウダー"))
        add(seed("kaffir_lime_leaf", IngredientForm.FRESH_WHOLE, "Kaffir Lime Leaf", IngredientCategory.VEGETABLES, StorageZone.FRIDGE, UnitType.PIECE, "Daun jeruk", "Daun jeruk purut", "こぶみかんの葉"))
        add(seed("bay_leaf", IngredientForm.DRIED, "Bay Leaf", IngredientCategory.SEASONING_SAUCE, StorageZone.PANTRY, UnitType.PIECE, "Daun salam", "ローリエ"))
        add(seed("candlenut", IngredientForm.DRIED, "Candlenut", IngredientCategory.SEASONING_SAUCE, StorageZone.PANTRY, UnitType.GRAM, "Kemiri", "キャンドルナッツ"))

        // --- Chilies (form-separated) ---
        add(seed("chili_red", IngredientForm.FRESH_WHOLE, "Red Chili", IngredientCategory.VEGETABLES, StorageZone.FRIDGE, UnitType.GRAM, "Cabai merah", "Cabe merah", "赤唐辛子"))
        add(seed("chili_red", IngredientForm.DRIED, "Dried Red Chili", IngredientCategory.SEASONING_SAUCE, StorageZone.PANTRY, UnitType.GRAM, "Cabai merah kering", "Cabe kering", "乾燥唐辛子", "鷹の爪"))
        add(seed("chili_red", IngredientForm.POWDER, "Chili Powder", IngredientCategory.SEASONING_SAUCE, StorageZone.PANTRY, UnitType.GRAM, "Cabai bubuk", "Cabe bubuk", "チリパウダー", "一味唐辛子"))
        add(seed("chili_red", IngredientForm.PASTE_PUREE, "Chili Paste", IngredientCategory.SEASONING_SAUCE, StorageZone.FRIDGE, UnitType.GRAM, "Sambal ulek", "Sambal", "Cabai giling", "豆板醤"))
        add(seed("birds_eye_chili", IngredientForm.FRESH_WHOLE, "Bird's Eye Chili", IngredientCategory.VEGETABLES, StorageZone.FRIDGE, UnitType.GRAM, "Cabai rawit", "Cabe rawit", "タイ唐辛子"))

        // --- Vegetables ---
        add(seed("tomato", IngredientForm.FRESH_WHOLE, "Tomato", IngredientCategory.VEGETABLES, StorageZone.FRIDGE, UnitType.GRAM, "Tomat", "トマト"))
        add(seed("tomato", IngredientForm.PASTE_PUREE, "Tomato Paste", IngredientCategory.SEASONING_SAUCE, StorageZone.FRIDGE, UnitType.GRAM, "Pasta tomat", "トマトペースト"))
        add(seed("tomato", IngredientForm.CANNED_JARRED, "Canned Tomato", IngredientCategory.VEGETABLES, StorageZone.PANTRY, UnitType.GRAM, "Tomat kaleng", "トマト缶", "カットトマト"))
        add(seed("cherry_tomato", IngredientForm.FRESH_WHOLE, "Cherry Tomato", IngredientCategory.VEGETABLES, StorageZone.FRIDGE, UnitType.GRAM, "Tomat ceri", "ミニトマト"))
        add(seed("potato", IngredientForm.FRESH_WHOLE, "Potato", IngredientCategory.VEGETABLES, StorageZone.PANTRY, UnitType.GRAM, "Kentang", "じゃがいも", "ジャガイモ"))
        add(seed("sweet_potato", IngredientForm.FRESH_WHOLE, "Sweet Potato", IngredientCategory.VEGETABLES, StorageZone.PANTRY, UnitType.GRAM, "Ubi jalar", "Ubi", "さつまいも", "サツマイモ"))
        add(seed("carrot", IngredientForm.FRESH_WHOLE, "Carrot", IngredientCategory.VEGETABLES, StorageZone.FRIDGE, UnitType.GRAM, "Wortel", "人参", "にんじん"))
        add(seed("cabbage", IngredientForm.FRESH_WHOLE, "Cabbage", IngredientCategory.VEGETABLES, StorageZone.FRIDGE, UnitType.GRAM, "Kol", "Kubis", "キャベツ"))
        add(seed("napa_cabbage", IngredientForm.FRESH_WHOLE, "Napa Cabbage", IngredientCategory.VEGETABLES, StorageZone.FRIDGE, UnitType.GRAM, "Sawi putih", "白菜", "はくさい"))
        add(seed("bok_choy", IngredientForm.FRESH_WHOLE, "Bok Choy", IngredientCategory.VEGETABLES, StorageZone.FRIDGE, UnitType.GRAM, "Pakcoy", "Sawi sendok", "チンゲン菜", "青梗菜"))
        add(seed("water_spinach", IngredientForm.FRESH_WHOLE, "Water Spinach", IngredientCategory.VEGETABLES, StorageZone.FRIDGE, UnitType.GRAM, "Kangkung", "空芯菜"))
        add(seed("spinach", IngredientForm.FRESH_WHOLE, "Spinach", IngredientCategory.VEGETABLES, StorageZone.FRIDGE, UnitType.GRAM, "Bayam", "ほうれん草", "ホウレンソウ"))
        add(seed("choy_sum", IngredientForm.FRESH_WHOLE, "Choy Sum", IngredientCategory.VEGETABLES, StorageZone.FRIDGE, UnitType.GRAM, "Sawi hijau", "Caisim", "小松菜"))
        add(seed("lettuce", IngredientForm.FRESH_WHOLE, "Lettuce", IngredientCategory.VEGETABLES, StorageZone.FRIDGE, UnitType.GRAM, "Selada", "レタス"))
        add(seed("broccoli", IngredientForm.FRESH_WHOLE, "Broccoli", IngredientCategory.VEGETABLES, StorageZone.FRIDGE, UnitType.GRAM, "Brokoli", "ブロッコリー"))
        add(seed("broccoli", IngredientForm.FROZEN, "Frozen Broccoli", IngredientCategory.FROZEN_READY, StorageZone.FREEZER, UnitType.GRAM, "Brokoli beku", "冷凍ブロッコリー"))
        add(seed("cauliflower", IngredientForm.FRESH_WHOLE, "Cauliflower", IngredientCategory.VEGETABLES, StorageZone.FRIDGE, UnitType.GRAM, "Kembang kol", "カリフラワー"))
        add(seed("cucumber", IngredientForm.FRESH_WHOLE, "Cucumber", IngredientCategory.VEGETABLES, StorageZone.FRIDGE, UnitType.GRAM, "Timun", "Mentimun", "きゅうり", "キュウリ"))
        add(seed("eggplant", IngredientForm.FRESH_WHOLE, "Eggplant", IngredientCategory.VEGETABLES, StorageZone.FRIDGE, UnitType.GRAM, "Terong", "Terung", "なす", "ナス"))
        add(seed("bell_pepper", IngredientForm.FRESH_WHOLE, "Bell Pepper", IngredientCategory.VEGETABLES, StorageZone.FRIDGE, UnitType.PIECE, "Paprika", "パプリカ", "ピーマン"))
        add(seed("bean_sprout", IngredientForm.FRESH_WHOLE, "Bean Sprout", IngredientCategory.VEGETABLES, StorageZone.FRIDGE, UnitType.GRAM, "Tauge", "Toge", "もやし", "モヤシ"))
        add(seed("green_bean", IngredientForm.FRESH_WHOLE, "Green Bean", IngredientCategory.VEGETABLES, StorageZone.FRIDGE, UnitType.GRAM, "Buncis", "いんげん"))
        add(seed("long_bean", IngredientForm.FRESH_WHOLE, "Yardlong Bean", IngredientCategory.VEGETABLES, StorageZone.FRIDGE, UnitType.GRAM, "Kacang panjang", "ささげ"))
        add(seed("corn", IngredientForm.FRESH_WHOLE, "Corn", IngredientCategory.VEGETABLES, StorageZone.FRIDGE, UnitType.PIECE, "Jagung", "Jagung manis", "とうもろこし"))
        add(seed("corn", IngredientForm.CANNED_JARRED, "Canned Corn", IngredientCategory.VEGETABLES, StorageZone.PANTRY, UnitType.GRAM, "Jagung kaleng", "コーン缶"))
        add(seed("corn", IngredientForm.FROZEN, "Frozen Corn", IngredientCategory.FROZEN_READY, StorageZone.FREEZER, UnitType.GRAM, "Jagung beku", "冷凍コーン"))
        add(seed("daikon", IngredientForm.FRESH_WHOLE, "Daikon Radish", IngredientCategory.VEGETABLES, StorageZone.FRIDGE, UnitType.GRAM, "Lobak putih", "Lobak", "大根", "だいこん"))
        add(seed("pumpkin", IngredientForm.FRESH_WHOLE, "Pumpkin", IngredientCategory.VEGETABLES, StorageZone.PANTRY, UnitType.GRAM, "Labu kuning", "Kabocha", "かぼちゃ", "カボチャ"))
        add(seed("zucchini", IngredientForm.FRESH_WHOLE, "Zucchini", IngredientCategory.VEGETABLES, StorageZone.FRIDGE, UnitType.PIECE, "Zukini", "ズッキーニ"))
        add(seed("celery", IngredientForm.FRESH_WHOLE, "Celery", IngredientCategory.VEGETABLES, StorageZone.FRIDGE, UnitType.GRAM, "Seledri", "セロリ"))
        add(seed("mushroom_shiitake", IngredientForm.FRESH_WHOLE, "Shiitake Mushroom", IngredientCategory.VEGETABLES, StorageZone.FRIDGE, UnitType.GRAM, "Jamur shiitake", "椎茸", "しいたけ"))
        add(seed("mushroom_shiitake", IngredientForm.DRIED, "Dried Shiitake", IngredientCategory.VEGETABLES, StorageZone.PANTRY, UnitType.GRAM, "Jamur shiitake kering", "干し椎茸"))
        add(seed("mushroom_oyster", IngredientForm.FRESH_WHOLE, "Oyster Mushroom", IngredientCategory.VEGETABLES, StorageZone.FRIDGE, UnitType.GRAM, "Jamur tiram", "平茸"))
        add(seed("mushroom_enoki", IngredientForm.FRESH_WHOLE, "Enoki Mushroom", IngredientCategory.VEGETABLES, StorageZone.FRIDGE, UnitType.GRAM, "Jamur enoki", "えのき", "エノキ"))
        add(seed("mushroom_button", IngredientForm.FRESH_WHOLE, "Button Mushroom", IngredientCategory.VEGETABLES, StorageZone.FRIDGE, UnitType.GRAM, "Jamur kancing", "マッシュルーム"))
        add(seed("cilantro", IngredientForm.FRESH_WHOLE, "Cilantro", IngredientCategory.VEGETABLES, StorageZone.FRIDGE, UnitType.GRAM, "Daun ketumbar", "Coriander leaves", "パクチー"))
        add(seed("basil", IngredientForm.FRESH_WHOLE, "Sweet Basil", IngredientCategory.VEGETABLES, StorageZone.FRIDGE, UnitType.GRAM, "Kemangi", "Daun kemangi", "バジル"))
        add(seed("avocado", IngredientForm.FRESH_WHOLE, "Avocado", IngredientCategory.FRUITS, StorageZone.PANTRY, UnitType.PIECE, "Alpukat", "アボカド"))
        add(seed("lemon", IngredientForm.FRESH_WHOLE, "Lemon", IngredientCategory.FRUITS, StorageZone.FRIDGE, UnitType.PIECE, "レモン"))
        add(seed("lime", IngredientForm.FRESH_WHOLE, "Lime", IngredientCategory.FRUITS, StorageZone.FRIDGE, UnitType.PIECE, "Jeruk nipis", "Jeruk limau", "ライム"))
        add(seed("edamame", IngredientForm.FROZEN, "Frozen Edamame", IngredientCategory.FROZEN_READY, StorageZone.FREEZER, UnitType.GRAM, "Edamame beku", "冷凍枝豆", "枝豆"))
        add(seed("peas", IngredientForm.FROZEN, "Frozen Peas", IngredientCategory.FROZEN_READY, StorageZone.FREEZER, UnitType.GRAM, "Kacang polong beku", "冷凍グリーンピース"))
        add(seed("wakame", IngredientForm.DRIED, "Dried Wakame", IngredientCategory.VEGETABLES, StorageZone.PANTRY, UnitType.GRAM, "Rumput laut kering", "乾燥わかめ", "わかめ"))

        // --- Fruits ---
        add(seed("banana", IngredientForm.FRESH_WHOLE, "Banana", IngredientCategory.FRUITS, StorageZone.PANTRY, UnitType.PIECE, "Pisang", "バナナ"))
        add(seed("apple", IngredientForm.FRESH_WHOLE, "Apple", IngredientCategory.FRUITS, StorageZone.FRIDGE, UnitType.PIECE, "Apel", "りんご", "リンゴ"))
        add(seed("orange", IngredientForm.FRESH_WHOLE, "Orange", IngredientCategory.FRUITS, StorageZone.FRIDGE, UnitType.PIECE, "Jeruk", "オレンジ", "みかん"))
        add(seed("mango", IngredientForm.FRESH_WHOLE, "Mango", IngredientCategory.FRUITS, StorageZone.FRIDGE, UnitType.PIECE, "Mangga", "マンゴー"))
        add(seed("papaya", IngredientForm.FRESH_WHOLE, "Papaya", IngredientCategory.FRUITS, StorageZone.FRIDGE, UnitType.PIECE, "Pepaya", "パパイヤ"))
        add(seed("watermelon", IngredientForm.FRESH_WHOLE, "Watermelon", IngredientCategory.FRUITS, StorageZone.FRIDGE, UnitType.GRAM, "Semangka", "すいか", "スイカ"))
        add(seed("strawberry", IngredientForm.FRESH_WHOLE, "Strawberry", IngredientCategory.FRUITS, StorageZone.FRIDGE, UnitType.GRAM, "Stroberi", "いちご", "イチゴ"))
        add(seed("blueberry", IngredientForm.FRESH_WHOLE, "Blueberry", IngredientCategory.FRUITS, StorageZone.FRIDGE, UnitType.GRAM, "Bluberi", "ブルーベリー"))
        add(seed("grape", IngredientForm.FRESH_WHOLE, "Grape", IngredientCategory.FRUITS, StorageZone.FRIDGE, UnitType.GRAM, "Anggur", "ぶどう", "ブドウ"))
        add(seed("pineapple", IngredientForm.FRESH_WHOLE, "Pineapple", IngredientCategory.FRUITS, StorageZone.FRIDGE, UnitType.GRAM, "Nanas", "パイナップル"))
        add(seed("melon", IngredientForm.FRESH_WHOLE, "Melon", IngredientCategory.FRUITS, StorageZone.FRIDGE, UnitType.GRAM, "メロン"))
        add(seed("pear", IngredientForm.FRESH_WHOLE, "Pear", IngredientCategory.FRUITS, StorageZone.FRIDGE, UnitType.PIECE, "Pir", "梨", "なし"))

        // --- Meat & Poultry (cut vs ground separated) ---
        add(seed("chicken_breast", IngredientForm.FRESH_CUT, "Chicken Breast", IngredientCategory.MEAT_POULTRY, StorageZone.FRIDGE, UnitType.GRAM, "Dada ayam", "Fillet dada ayam", "鶏むね肉", "むね肉"))
        add(seed("chicken_thigh", IngredientForm.FRESH_CUT, "Chicken Thigh", IngredientCategory.MEAT_POULTRY, StorageZone.FRIDGE, UnitType.GRAM, "Paha ayam", "鶏もも肉", "もも肉"))
        add(seed("chicken_wing", IngredientForm.FRESH_CUT, "Chicken Wing", IngredientCategory.MEAT_POULTRY, StorageZone.FRIDGE, UnitType.GRAM, "Sayap ayam", "手羽先", "手羽元"))
        add(seed("chicken", IngredientForm.GROUND_MINCED, "Ground Chicken", IngredientCategory.MEAT_POULTRY, StorageZone.FRIDGE, UnitType.GRAM, "Daging ayam cincang", "Ayam giling", "Ayam cincang", "鶏ひき肉"))
        add(seed("chicken", IngredientForm.FRESH_WHOLE, "Whole Chicken", IngredientCategory.MEAT_POULTRY, StorageZone.FRIDGE, UnitType.GRAM, "Ayam utuh", "丸鶏"))
        add(seed("beef", IngredientForm.FRESH_CUT, "Beef", IngredientCategory.MEAT_POULTRY, StorageZone.FRIDGE, UnitType.GRAM, "Daging sapi", "Sliced beef", "Beef slice", "牛肉", "牛薄切り肉"))
        add(seed("beef", IngredientForm.GROUND_MINCED, "Ground Beef", IngredientCategory.MEAT_POULTRY, StorageZone.FRIDGE, UnitType.GRAM, "Daging sapi cincang", "Sapi giling", "牛ひき肉"))
        add(seed("pork_belly", IngredientForm.FRESH_CUT, "Pork Belly", IngredientCategory.MEAT_POULTRY, StorageZone.FRIDGE, UnitType.GRAM, "Samcan", "Daging babi perut", "豚バラ", "豚バラ肉"))
        add(seed("pork", IngredientForm.FRESH_CUT, "Pork Loin", IngredientCategory.MEAT_POULTRY, StorageZone.FRIDGE, UnitType.GRAM, "Daging babi", "豚ロース", "豚肉"))
        add(seed("pork", IngredientForm.GROUND_MINCED, "Ground Pork", IngredientCategory.MEAT_POULTRY, StorageZone.FRIDGE, UnitType.GRAM, "Daging babi cincang", "Babi giling", "豚ひき肉"))
        add(seed("sausage", IngredientForm.COOKED_FRIED, "Sausage", IngredientCategory.MEAT_POULTRY, StorageZone.FRIDGE, UnitType.PIECE, "Sosis", "ソーセージ", "ウインナー"))
        add(seed("bacon", IngredientForm.FRESH_CUT, "Bacon", IngredientCategory.MEAT_POULTRY, StorageZone.FRIDGE, UnitType.GRAM, "ベーコン"))

        // --- Seafood (fresh vs frozen vs dried vs canned separated) ---
        add(seed("salmon", IngredientForm.FRESH_CUT, "Salmon Fillet", IngredientCategory.SEAFOOD, StorageZone.FRIDGE, UnitType.GRAM, "Ikan salmon", "Salmon", "鮭", "サーモン", "塩鮭"))
        add(seed("tuna", IngredientForm.FRESH_CUT, "Fresh Tuna", IngredientCategory.SEAFOOD, StorageZone.FRIDGE, UnitType.GRAM, "Ikan tuna", "Tuna", "マグロ", "まぐろ"))
        add(seed("tuna", IngredientForm.CANNED_JARRED, "Canned Tuna", IngredientCategory.SEAFOOD, StorageZone.PANTRY, UnitType.GRAM, "Tuna kaleng", "ツナ缶", "シーチキン"))
        add(seed("mackerel", IngredientForm.FRESH_CUT, "Mackerel", IngredientCategory.SEAFOOD, StorageZone.FRIDGE, UnitType.GRAM, "Ikan kembung", "サバ", "さば"))
        add(seed("mackerel", IngredientForm.CANNED_JARRED, "Canned Mackerel", IngredientCategory.SEAFOOD, StorageZone.PANTRY, UnitType.GRAM, "Sarden kaleng", "サバ缶"))
        add(seed("shrimp", IngredientForm.FRESH_WHOLE, "Shrimp", IngredientCategory.SEAFOOD, StorageZone.FRIDGE, UnitType.GRAM, "Udang", "Prawn", "えび", "エビ"))
        add(seed("shrimp", IngredientForm.FROZEN, "Frozen Shrimp", IngredientCategory.SEAFOOD, StorageZone.FREEZER, UnitType.GRAM, "Udang beku", "冷凍えび"))
        add(seed("shrimp", IngredientForm.DRIED, "Dried Shrimp", IngredientCategory.SEASONING_SAUCE, StorageZone.PANTRY, UnitType.GRAM, "Ebi", "Udang kering", "干しえび"))
        add(seed("squid", IngredientForm.FRESH_CUT, "Squid", IngredientCategory.SEAFOOD, StorageZone.FRIDGE, UnitType.GRAM, "Cumi", "Cumi-cumi", "いか", "イカ"))
        add(seed("anchovy", IngredientForm.DRIED, "Dried Anchovy", IngredientCategory.SEASONING_SAUCE, StorageZone.PANTRY, UnitType.GRAM, "Ikan teri", "Teri", "煮干し", "ちりめんじゃこ"))
        add(seed("bonito", IngredientForm.DRIED, "Bonito Flakes", IngredientCategory.SEASONING_SAUCE, StorageZone.PANTRY, UnitType.GRAM, "Katsuobushi", "鰹節", "かつお節"))

        // --- Dairy & Eggs (form-separated) ---
        add(seed("egg", IngredientForm.FRESH_WHOLE, "Chicken Egg", IngredientCategory.DAIRY_EGGS, StorageZone.FRIDGE, UnitType.PIECE, "Egg", "Eggs", "Telur", "Telur ayam", "卵", "たまご"))
        add(seed("milk", IngredientForm.LIQUID, "Fresh Milk", IngredientCategory.DAIRY_EGGS, StorageZone.FRIDGE, UnitType.MILLILITER, "Milk", "Susu", "Susu cair", "Susu segar", "牛乳"))
        add(seed("milk", IngredientForm.POWDER, "Milk Powder", IngredientCategory.DAIRY_EGGS, StorageZone.PANTRY, UnitType.GRAM, "Susu bubuk", "スキムミルク", "粉ミルク"))
        add(seed("condensed_milk", IngredientForm.CANNED_JARRED, "Condensed Milk", IngredientCategory.DAIRY_EGGS, StorageZone.PANTRY, UnitType.GRAM, "Susu kental manis", "SKM", "コンデンスミルク", "練乳"))
        add(seed("butter", IngredientForm.FRESH_CUT, "Butter", IngredientCategory.DAIRY_EGGS, StorageZone.FRIDGE, UnitType.GRAM, "Mentega", "バター"))
        add(seed("margarine", IngredientForm.FRESH_CUT, "Margarine", IngredientCategory.DAIRY_EGGS, StorageZone.FRIDGE, UnitType.GRAM, "Margarin", "マーガリン"))
        add(seed("cheddar_cheese", IngredientForm.FRESH_CUT, "Cheddar Cheese", IngredientCategory.DAIRY_EGGS, StorageZone.FRIDGE, UnitType.GRAM, "Keju cheddar", "Keju", "Cheese", "チーズ", "チェダーチーズ"))
        add(seed("mozzarella", IngredientForm.FRESH_CUT, "Mozzarella Cheese", IngredientCategory.DAIRY_EGGS, StorageZone.FRIDGE, UnitType.GRAM, "Keju mozzarella", "モッツァレラチーズ"))
        add(seed("yogurt", IngredientForm.FERMENTED, "Yogurt", IngredientCategory.DAIRY_EGGS, StorageZone.FRIDGE, UnitType.GRAM, "Yoghurt", "Plain yogurt", "ヨーグルト"))
        add(seed("heavy_cream", IngredientForm.LIQUID, "Heavy Cream", IngredientCategory.DAIRY_EGGS, StorageZone.FRIDGE, UnitType.MILLILITER, "Whipping cream", "Krim kental", "生クリーム"))

        // --- Tofu, Soy & Plant Protein (form-separated) ---
        add(seed("tofu", IngredientForm.FRESH_WHOLE, "Tofu", IngredientCategory.TOFU_SOY_PLANT, StorageZone.FRIDGE, UnitType.GRAM, "Tahu", "Tahu putih", "豆腐", "絹豆腐", "木綿豆腐"))
        add(seed("tofu", IngredientForm.COOKED_FRIED, "Fried Tofu", IngredientCategory.TOFU_SOY_PLANT, StorageZone.FRIDGE, UnitType.PIECE, "Tahu goreng", "Tahu pong", "油揚げ", "厚揚げ"))
        add(seed("tofu", IngredientForm.FROZEN, "Frozen Tofu", IngredientCategory.TOFU_SOY_PLANT, StorageZone.FREEZER, UnitType.GRAM, "Tahu beku", "冷凍豆腐"))
        add(seed("tempeh", IngredientForm.FERMENTED, "Tempeh", IngredientCategory.TOFU_SOY_PLANT, StorageZone.FRIDGE, UnitType.GRAM, "Tempe", "テンペ"))
        add(seed("natto", IngredientForm.FERMENTED, "Natto", IngredientCategory.TOFU_SOY_PLANT, StorageZone.FRIDGE, UnitType.PIECE, "納豆"))
        add(seed("coconut", IngredientForm.LIQUID, "Coconut Milk", IngredientCategory.TOFU_SOY_PLANT, StorageZone.PANTRY, UnitType.MILLILITER, "Santan", "Santan cair", "ココナッツミルク"))
        add(seed("coconut", IngredientForm.POWDER, "Coconut Milk Powder", IngredientCategory.SEASONING_SAUCE, StorageZone.PANTRY, UnitType.GRAM, "Santan bubuk", "ココナッツミルクパウダー"))
        add(seed("coconut", IngredientForm.FRESH_WHOLE, "Fresh Coconut", IngredientCategory.FRUITS, StorageZone.PANTRY, UnitType.GRAM, "Kelapa", "Kelapa parut", "ココナッツ"))
        add(seed("soy_milk", IngredientForm.LIQUID, "Soy Milk", IngredientCategory.BEVERAGES, StorageZone.FRIDGE, UnitType.MILLILITER, "Susu kedelai", "豆乳"))
        add(seed("peanut", IngredientForm.DRIED, "Peanut", IngredientCategory.SNACKS_BAKERY, StorageZone.PANTRY, UnitType.GRAM, "Kacang tanah", "ピーナッツ", "落花生"))

        // --- Grains, Noodles & Flours (dried vs cooked separated) ---
        add(seed("rice_white", IngredientForm.DRIED, "White Rice (Uncooked)", IngredientCategory.GRAINS_NOODLES, StorageZone.PANTRY, UnitType.GRAM, "Beras", "Beras putih", "Rice", "白米", "お米", "米"))
        add(seed("rice_white", IngredientForm.COOKED_FRIED, "Cooked White Rice", IngredientCategory.GRAINS_NOODLES, StorageZone.FRIDGE, UnitType.GRAM, "Nasi", "Nasi putih", "Cooked rice", "ご飯", "ごはん"))
        add(seed("rice_brown", IngredientForm.DRIED, "Brown Rice", IngredientCategory.GRAINS_NOODLES, StorageZone.PANTRY, UnitType.GRAM, "Beras merah", "玄米"))
        add(seed("noodle_egg", IngredientForm.DRIED, "Egg Noodle", IngredientCategory.GRAINS_NOODLES, StorageZone.PANTRY, UnitType.GRAM, "Mie telur", "Mi telur", "中華麺"))
        add(seed("instant_noodle", IngredientForm.DRIED, "Instant Noodle", IngredientCategory.GRAINS_NOODLES, StorageZone.PANTRY, UnitType.PIECE, "Mie instan", "Mi instan", "インスタントラーメン"))
        add(seed("rice_vermicelli", IngredientForm.DRIED, "Rice Vermicelli", IngredientCategory.GRAINS_NOODLES, StorageZone.PANTRY, UnitType.GRAM, "Bihun", "ビーフン"))
        add(seed("glass_noodle", IngredientForm.DRIED, "Glass Noodle", IngredientCategory.GRAINS_NOODLES, StorageZone.PANTRY, UnitType.GRAM, "Soun", "春雨"))
        add(seed("udon", IngredientForm.FRESH_CUT, "Udon Noodle", IngredientCategory.GRAINS_NOODLES, StorageZone.FRIDGE, UnitType.GRAM, "Udon", "うどん"))
        add(seed("soba", IngredientForm.DRIED, "Soba Noodle", IngredientCategory.GRAINS_NOODLES, StorageZone.PANTRY, UnitType.GRAM, "Soba", "そば", "蕎麦"))
        add(seed("pasta_spaghetti", IngredientForm.DRIED, "Spaghetti", IngredientCategory.GRAINS_NOODLES, StorageZone.PANTRY, UnitType.GRAM, "Pasta", "スパゲッティ", "パスタ"))
        add(seed("wheat_flour", IngredientForm.POWDER, "All-Purpose Flour", IngredientCategory.GRAINS_NOODLES, StorageZone.PANTRY, UnitType.GRAM, "Tepung terigu", "Terigu", "Wheat flour", "小麦粉", "薄力粉"))
        add(seed("rice_flour", IngredientForm.POWDER, "Rice Flour", IngredientCategory.GRAINS_NOODLES, StorageZone.PANTRY, UnitType.GRAM, "Tepung beras", "米粉"))
        add(seed("tapioca_flour", IngredientForm.POWDER, "Tapioca Starch", IngredientCategory.GRAINS_NOODLES, StorageZone.PANTRY, UnitType.GRAM, "Tepung tapioka", "Sagu", "タピオカ粉"))
        add(seed("cornstarch", IngredientForm.POWDER, "Cornstarch", IngredientCategory.GRAINS_NOODLES, StorageZone.PANTRY, UnitType.GRAM, "Tepung maizena", "Maizena", "片栗粉", "コーンスターチ"))
        add(seed("oats", IngredientForm.DRIED, "Rolled Oats", IngredientCategory.GRAINS_NOODLES, StorageZone.PANTRY, UnitType.GRAM, "Oatmeal", "Oats", "オートミール"))
        add(seed("breadcrumbs", IngredientForm.DRIED, "Breadcrumbs", IngredientCategory.GRAINS_NOODLES, StorageZone.PANTRY, UnitType.GRAM, "Tepung roti", "Tepung panir", "パン粉"))
        add(seed("bread", IngredientForm.COOKED_FRIED, "White Bread", IngredientCategory.SNACKS_BAKERY, StorageZone.PANTRY, UnitType.PIECE, "Roti tawar", "Bread", "食パン", "パン"))

        // --- Seasonings, Sauces, Oils & Spices ---
        add(seed("soy_sauce", IngredientForm.LIQUID, "Soy Sauce", IngredientCategory.SEASONING_SAUCE, StorageZone.PANTRY, UnitType.MILLILITER, "Kecap asin", "Shoyu", "醤油", "しょうゆ"))
        add(seed("sweet_soy_sauce", IngredientForm.LIQUID, "Sweet Soy Sauce", IngredientCategory.SEASONING_SAUCE, StorageZone.PANTRY, UnitType.MILLILITER, "Kecap manis", "ケチャップマニス"))
        add(seed("oyster_sauce", IngredientForm.LIQUID, "Oyster Sauce", IngredientCategory.SEASONING_SAUCE, StorageZone.FRIDGE, UnitType.MILLILITER, "Saus tiram", "オイスターソース"))
        add(seed("fish_sauce", IngredientForm.LIQUID, "Fish Sauce", IngredientCategory.SEASONING_SAUCE, StorageZone.PANTRY, UnitType.MILLILITER, "Kecap ikan", "Nam pla", "ナンプラー"))
        add(seed("sesame_oil", IngredientForm.LIQUID, "Sesame Oil", IngredientCategory.SEASONING_SAUCE, StorageZone.PANTRY, UnitType.MILLILITER, "Minyak wijen", "ごま油"))
        add(seed("cooking_oil", IngredientForm.LIQUID, "Cooking Oil", IngredientCategory.SEASONING_SAUCE, StorageZone.PANTRY, UnitType.MILLILITER, "Minyak goreng", "Vegetable oil", "サラダ油"))
        add(seed("olive_oil", IngredientForm.LIQUID, "Olive Oil", IngredientCategory.SEASONING_SAUCE, StorageZone.PANTRY, UnitType.MILLILITER, "Minyak zaitun", "オリーブオイル"))
        add(seed("rice_vinegar", IngredientForm.LIQUID, "Rice Vinegar", IngredientCategory.SEASONING_SAUCE, StorageZone.PANTRY, UnitType.MILLILITER, "Cuka beras", "米酢", "酢"))
        add(seed("vinegar", IngredientForm.LIQUID, "White Vinegar", IngredientCategory.SEASONING_SAUCE, StorageZone.PANTRY, UnitType.MILLILITER, "Cuka", "Cuka makan", "穀物酢"))
        add(seed("ketchup", IngredientForm.LIQUID, "Tomato Ketchup", IngredientCategory.SEASONING_SAUCE, StorageZone.FRIDGE, UnitType.GRAM, "Saus tomat", "Ketchup", "ケチャップ"))
        add(seed("chili_sauce", IngredientForm.LIQUID, "Chili Sauce", IngredientCategory.SEASONING_SAUCE, StorageZone.FRIDGE, UnitType.MILLILITER, "Saus sambal", "Saus cabai", "チリソース"))
        add(seed("mayonnaise", IngredientForm.PASTE_PUREE, "Mayonnaise", IngredientCategory.SEASONING_SAUCE, StorageZone.FRIDGE, UnitType.GRAM, "Mayones", "Mayo", "マヨネーズ"))
        add(seed("mirin", IngredientForm.LIQUID, "Mirin", IngredientCategory.SEASONING_SAUCE, StorageZone.PANTRY, UnitType.MILLILITER, "みりん"))
        add(seed("cooking_sake", IngredientForm.LIQUID, "Cooking Sake", IngredientCategory.SEASONING_SAUCE, StorageZone.PANTRY, UnitType.MILLILITER, "料理酒", "酒"))
        add(seed("miso", IngredientForm.FERMENTED, "Miso Paste", IngredientCategory.SEASONING_SAUCE, StorageZone.FRIDGE, UnitType.GRAM, "Pasta miso", "Miso", "味噌", "みそ"))
        add(seed("gochujang", IngredientForm.FERMENTED, "Gochujang", IngredientCategory.SEASONING_SAUCE, StorageZone.FRIDGE, UnitType.GRAM, "コチュジャン"))
        add(seed("shrimp_paste", IngredientForm.FERMENTED, "Shrimp Paste", IngredientCategory.SEASONING_SAUCE, StorageZone.PANTRY, UnitType.GRAM, "Terasi", "Belacan"))
        add(seed("tamarind", IngredientForm.PASTE_PUREE, "Tamarind Paste", IngredientCategory.SEASONING_SAUCE, StorageZone.PANTRY, UnitType.GRAM, "Asam jawa", "タマリンド"))
        add(seed("salt", IngredientForm.POWDER, "Salt", IngredientCategory.SEASONING_SAUCE, StorageZone.PANTRY, UnitType.GRAM, "Garam", "塩", "しお"))
        add(seed("sugar", IngredientForm.POWDER, "White Sugar", IngredientCategory.SEASONING_SAUCE, StorageZone.PANTRY, UnitType.GRAM, "Gula", "Gula pasir", "Sugar", "砂糖"))
        add(seed("palm_sugar", IngredientForm.DRIED, "Palm Sugar", IngredientCategory.SEASONING_SAUCE, StorageZone.PANTRY, UnitType.GRAM, "Gula merah", "Gula jawa", "Gula aren", "Brown sugar"))
        add(seed("honey", IngredientForm.LIQUID, "Honey", IngredientCategory.SEASONING_SAUCE, StorageZone.PANTRY, UnitType.GRAM, "Madu", "はちみつ", "蜂蜜"))
        add(seed("black_pepper", IngredientForm.POWDER, "Black Pepper Powder", IngredientCategory.SEASONING_SAUCE, StorageZone.PANTRY, UnitType.GRAM, "Lada hitam bubuk", "Merica hitam bubuk", "Black pepper", "黒こしょう"))
        add(seed("black_pepper", IngredientForm.DRIED, "Black Peppercorn", IngredientCategory.SEASONING_SAUCE, StorageZone.PANTRY, UnitType.GRAM, "Lada hitam butir", "ホール黒こしょう"))
        add(seed("white_pepper", IngredientForm.POWDER, "White Pepper Powder", IngredientCategory.SEASONING_SAUCE, StorageZone.PANTRY, UnitType.GRAM, "Lada putih bubuk", "Merica bubuk", "Merica", "白こしょう"))
        add(seed("coriander", IngredientForm.DRIED, "Coriander Seed", IngredientCategory.SEASONING_SAUCE, StorageZone.PANTRY, UnitType.GRAM, "Ketumbar", "Ketumbar butir", "コリアンダーシード"))
        add(seed("coriander", IngredientForm.POWDER, "Coriander Powder", IngredientCategory.SEASONING_SAUCE, StorageZone.PANTRY, UnitType.GRAM, "Ketumbar bubuk", "コリアンダーパウダー"))
        add(seed("cumin", IngredientForm.POWDER, "Cumin Powder", IngredientCategory.SEASONING_SAUCE, StorageZone.PANTRY, UnitType.GRAM, "Jinten bubuk", "Jintan bubuk", "クミンパウダー"))
        add(seed("cinnamon", IngredientForm.DRIED, "Cinnamon Stick", IngredientCategory.SEASONING_SAUCE, StorageZone.PANTRY, UnitType.GRAM, "Kayu manis", "シナモンスティック"))
        add(seed("cinnamon", IngredientForm.POWDER, "Cinnamon Powder", IngredientCategory.SEASONING_SAUCE, StorageZone.PANTRY, UnitType.GRAM, "Kayu manis bubuk", "シナモンパウダー"))
        add(seed("nutmeg", IngredientForm.POWDER, "Nutmeg Powder", IngredientCategory.SEASONING_SAUCE, StorageZone.PANTRY, UnitType.GRAM, "Pala bubuk", "ナツメグ"))
        add(seed("curry", IngredientForm.POWDER, "Curry Powder", IngredientCategory.SEASONING_SAUCE, StorageZone.PANTRY, UnitType.GRAM, "Bubuk kari", "カレー粉"))
        add(seed("chicken_bouillon", IngredientForm.POWDER, "Chicken Bouillon Powder", IngredientCategory.SEASONING_SAUCE, StorageZone.PANTRY, UnitType.GRAM, "Kaldu ayam bubuk", "Penyedap rasa ayam", "鶏がらスープの素"))
        add(seed("dashi", IngredientForm.POWDER, "Dashi Powder", IngredientCategory.SEASONING_SAUCE, StorageZone.PANTRY, UnitType.GRAM, "Hondashi", "Kaldu dashi", "だしの素", "ほんだし"))
        add(seed("sesame_seed", IngredientForm.DRIED, "Sesame Seed", IngredientCategory.SEASONING_SAUCE, StorageZone.PANTRY, UnitType.GRAM, "Wijen", "Biji wijen", "ごま", "白ごま"))
        add(seed("baking_powder", IngredientForm.POWDER, "Baking Powder", IngredientCategory.SEASONING_SAUCE, StorageZone.PANTRY, UnitType.GRAM, "ベーキングパウダー"))
        add(seed("baking_soda", IngredientForm.POWDER, "Baking Soda", IngredientCategory.SEASONING_SAUCE, StorageZone.PANTRY, UnitType.GRAM, "Soda kue", "重曹"))
        add(seed("cocoa", IngredientForm.POWDER, "Cocoa Powder", IngredientCategory.SNACKS_BAKERY, StorageZone.PANTRY, UnitType.GRAM, "Cokelat bubuk", "ココアパウダー"))
        add(seed("msg", IngredientForm.POWDER, "MSG", IngredientCategory.SEASONING_SAUCE, StorageZone.PANTRY, UnitType.GRAM, "Micin", "Vetsin", "味の素"))

        // --- Beverages ---
        add(seed("water", IngredientForm.LIQUID, "Drinking Water", IngredientCategory.BEVERAGES, StorageZone.PANTRY, UnitType.MILLILITER, "Air mineral", "Air putih", "水"))
        add(seed("tea", IngredientForm.DRIED, "Tea Leaves", IngredientCategory.BEVERAGES, StorageZone.PANTRY, UnitType.GRAM, "Teh", "Daun teh", "紅茶", "緑茶"))
        add(seed("coffee", IngredientForm.POWDER, "Ground Coffee", IngredientCategory.BEVERAGES, StorageZone.PANTRY, UnitType.GRAM, "Kopi bubuk", "Kopi", "コーヒー粉"))
        add(seed("orange_juice", IngredientForm.LIQUID, "Orange Juice", IngredientCategory.BEVERAGES, StorageZone.FRIDGE, UnitType.MILLILITER, "Jus jeruk", "オレンジジュース"))
        add(seed("kimchi", IngredientForm.FERMENTED, "Kimchi", IngredientCategory.VEGETABLES, StorageZone.FRIDGE, UnitType.GRAM, "キムチ"))
    }

    private val builtInById: Map<CanonicalIngredientId, CanonicalIngredient> =
        BUILT_IN_INGREDIENTS.associateBy { it.id }

    fun mergeCatalog(overlay: List<CanonicalIngredient>): List<CanonicalIngredient> {
        if (overlay.isEmpty()) return BUILT_IN_INGREDIENTS
        val merged = LinkedHashMap<CanonicalIngredientId, CanonicalIngredient>(BUILT_IN_INGREDIENTS.size + overlay.size)
        for (item in BUILT_IN_INGREDIENTS) merged[item.id] = item
        for (remote in overlay) {
            val base = merged[remote.id]
            merged[remote.id] = if (base == null) {
                remote
            } else {
                val combinedAliases = (base.aliases + remote.aliases)
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .distinctBy { normalizeText(it) }
                    .take(MAX_ALIASES)
                val combinedTokens = (base.searchTokens + remote.searchTokens + tokenize(*combinedAliases.toTypedArray()))
                    .distinct()
                    .take(MAX_SEARCH_TOKENS)
                base.copy(
                    aliases = combinedAliases,
                    searchTokens = combinedTokens,
                    nutritionPer100Unit = remote.nutritionPer100Unit ?: base.nutritionPer100Unit,
                )
            }
        }
        return merged.values.toList()
    }

    fun findById(
        id: CanonicalIngredientId,
        overlay: List<CanonicalIngredient> = emptyList(),
    ): CanonicalIngredient? {
        val remote = overlay.firstOrNull { it.id == id }
        val builtIn = builtInById[id]
        return when {
            builtIn != null && remote != null -> mergeCatalog(listOf(remote)).firstOrNull { it.id == id }
            remote != null -> remote
            else -> builtIn
        }
    }

    private fun containsWholeAlias(haystack: String, needle: String): Boolean {
        if (needle.isEmpty() || haystack.isEmpty()) return false
        if (needle.any { it.code >= 128 }) {
            return needle.length >= 2 && haystack.contains(needle)
        }
        if (needle.length < 3) return false
        return Regex("""\b${Regex.escape(needle)}\b""").containsMatchIn(haystack)
    }

    fun findMatches(
        query: String,
        preferredForm: IngredientForm? = null,
        overlay: List<CanonicalIngredient> = emptyList(),
        catalogAlreadyMerged: Boolean = false,
        limit: Int = 5,
    ): List<CanonicalMatch> {
        val normalizedQuery = normalizeText(query)
        if (normalizedQuery.isEmpty()) return emptyList()
        if (normalizedQuery.length < 2 && normalizedQuery.all { it.code < 128 }) return emptyList()
        val queryTokens = tokenize(query).toSet()
        val activePreferred = preferredForm?.takeIf { it != IngredientForm.OTHER }
        val catalog = if (catalogAlreadyMerged) overlay else mergeCatalog(overlay)

        val matches = mutableListOf<CanonicalMatch>()
        for (item in catalog) {
            val normalizedAliases = item.aliases.map { normalizeText(it) } + normalizeText(item.canonicalName)
            val exactAliasMatch = normalizedAliases.any { it == normalizedQuery }
            val prefixAliasMatch = !exactAliasMatch && normalizedAliases.any { alias ->
                alias.startsWith(normalizedQuery) || containsWholeAlias(normalizedQuery, alias)
            }
            val tokenOverlap = if (!exactAliasMatch && !prefixAliasMatch) {
                val itemTokens = item.searchTokens.toSet()
                queryTokens.count { it in itemTokens }
            } else {
                0
            }

            val baseScore = when {
                exactAliasMatch -> 100
                prefixAliasMatch -> 80
                tokenOverlap > 0 && queryTokens.isNotEmpty() -> {
                    val ratio = tokenOverlap.toDouble() / queryTokens.size.toDouble()
                    if (ratio >= 0.5) 60 + (ratio * 20).toInt() else 0
                }
                else -> 0
            }
            if (baseScore == 0) continue

            val formMatches = activePreferred == null || item.form == activePreferred
            val adjustedScore = if (formMatches) baseScore else (baseScore - 25).coerceAtLeast(1)
            matches.add(CanonicalMatch(canonical = item, score = adjustedScore, formMatches = formMatches))
        }

        return matches
            .sortedWith(
                compareByDescending<CanonicalMatch> { it.score }
                    .thenByDescending { it.formMatches }
                    .thenBy { it.canonical.canonicalName.lowercase() },
            )
            .take(limit)
    }

    fun findBestAutoLink(
        name: String,
        category: IngredientCategory = IngredientCategory.OTHER,
        form: IngredientForm = IngredientForm.OTHER,
        overlay: List<CanonicalIngredient> = emptyList(),
    ): CanonicalIngredient? {
        val normalized = normalizeText(name)
        if (normalized.isEmpty()) return null
        val explicitForm = form.takeIf { it != IngredientForm.OTHER }
        val catalog = mergeCatalog(overlay)

        // Exact multilingual alias match wins over heuristic form detection (still respects explicit caller form).
        val exactHits = catalog.filter { item ->
            val allNorm = item.aliases.map { normalizeText(it) } + normalizeText(item.canonicalName)
            allNorm.any { it == normalized } && (explicitForm == null || item.form == explicitForm)
        }
        if (exactHits.isNotEmpty()) {
            return exactHits.firstOrNull { category == IngredientCategory.OTHER || it.category == category }
                ?: exactHits.first()
        }

        val detectedForm = explicitForm ?: detectFormFromName(name)
        val top = findMatches(
            query = name,
            preferredForm = detectedForm,
            overlay = catalog,
            catalogAlreadyMerged = true,
            limit = 3,
        )
        val best = top.firstOrNull { it.score >= 90 && it.formMatches } ?: return null
        if (category != IngredientCategory.OTHER && best.canonical.category != category) return null
        return best.canonical
    }
}
