package app.mosalsalat.core

import kotlin.math.ln

/**
 * Finds series by what they are about ("طبيب في دمشق القديمة", "a doctor in old Damascus"): the
 * words of the query are looked up in the stories, titles, countries and genres. Words are
 * reduced to a rough stem (الطبيبة -> طبيب), rare words count for more than common ones, and
 * common English words are looked up by their Arabic meaning, since the stories are in Arabic.
 */
internal class StorySearch(private val series: List<Series>) {
    /** stem -> positions in [series], ascending. */
    private val postings: Map<String, IntArray>

    init {
        val lists = HashMap<String, IntList>()
        val seen = HashSet<String>()
        series.forEachIndexed { i, s ->
            seen.clear()
            fun add(text: String) { for (w in ArabicText.normalize(text).split(' ')) stem(w)?.let { seen += it } }
            s.overview?.let(::add)
            add(s.title)
            s.titleEn?.let(::add)
            s.countries.forEach { COUNTRY_WORDS[it]?.let(::add) }
            s.genres.forEach { GENRE_WORDS[it]?.let(::add) }
            for (w in seen) lists.getOrPut(w) { IntList() }.add(i)
        }
        postings = lists.mapValues { it.value.toArray() }
    }

    /** Series whose story fits [query], best first. Empty for queries with fewer than two telling words. */
    fun search(query: String, filter: Filter, limit: Int): List<Series> {
        val words = ArabicText.normalize(query).split(' ').mapNotNull(::meanings).distinct()
        if (words.size < 2) return emptyList()
        val scores = HashMap<Int, Double>()
        val matched = HashMap<Int, Int>()
        var total = 0.0
        for (alternatives in words) {
            val found = alternatives.mapNotNull { postings[it] }
            // Positions with any of the word's meanings, each once.
            val hits = HashSet<Int>()
            found.forEach { a -> a.forEach { hits += it } }
            val weight = ln((series.size + 1.0) / (hits.size + 1.0)) + 0.3
            total += weight
            for (i in hits) {
                scores[i] = (scores[i] ?: 0.0) + weight
                matched[i] = (matched[i] ?: 0) + 1
            }
        }
        val need = if (words.size <= 3) 2 else words.size / 2 + 1
        return scores.entries.asSequence()
            .filter { (i, s) -> matched.getValue(i) >= need && s >= total * 0.5 && filter.matches(series[i]) }
            .sortedWith(compareByDescending<Map.Entry<Int, Double>> { it.value }.thenByDescending { series[it.key].views })
            .take(limit)
            .map { series[it.key] }
            .toList()
    }

    /** The stems a query word may appear as, or null for words that say nothing (in, the, series...). */
    private fun meanings(word: String): Set<String>? {
        if (word in STOP) return null
        val own = stem(word) ?: return null
        if (own in STOP) return null
        val arabic = ENGLISH[word] ?: ENGLISH[word.removeSuffix("s")] ?: SAME_MEANING[own]
        return if (arabic == null) setOf(own) else arabic.split(' ').mapNotNullTo(linkedSetOf(own), ::stem)
    }

    private class IntList {
        private var a = IntArray(4)
        private var n = 0
        fun add(v: Int) {
            if (n == a.size) a = a.copyOf(n * 2)
            a[n++] = v
        }
        fun toArray(): IntArray = a.copyOf(n)
    }

    companion object {
        private val PREFIXES = listOf("وال", "بال", "كال", "فال", "لل", "ال")
        private val SUFFIXES = listOf("يات", "ات", "ين", "ون", "يه", "ها", "هم", "ه", "ي")

        /** A rough stem of one normalized word; null when it is too short to mean anything. */
        fun stem(word: String): String? {
            if (word.length < 2) return null
            if (!ArabicText.isArabic(word[0])) {
                if (word.length < 3) return null
                return if (word.length > 3 && word.endsWith("s") && !word.endsWith("ss")) word.dropLast(1) else word
            }
            var w = word
            PREFIXES.firstOrNull { w.startsWith(it) && w.length - it.length >= 2 }?.let { w = w.substring(it.length) }
            SUFFIXES.firstOrNull { w.endsWith(it) && w.length - it.length >= 3 }?.let { w = w.substring(0, w.length - it.length) }
            return w.takeIf { it.length >= 2 }
        }

        /** Words that say nothing about a story, normalized. */
        private val STOP = (
            "في من عن على علي الى الي مع او ثم هو هي هم ان انه كان كانت التي الذي الذين هذا هذه ذلك بين بعد قبل عند كل بعض ما لا لم لن قد " +
                "حول مسلسل المسلسل قصه قصص يحكي تحكي يتحدث تتحدث عنه فيه الى حيث لكن اريد ابحث " +
                "a an the in on of at to for and or with from by is are was who that which where about his her their he she they it " +
                "series show story tv drama find want looking some one its into"
            ).split(' ').toSet()

        /** English words -> their Arabic meanings (any of them counts as a match). */
        private val ENGLISH: Map<String, String> = mapOf(
            "doctor" to "طبيب دكتور", "physician" to "طبيب", "nurse" to "ممرضه", "hospital" to "مستشفى", "patient" to "مريض",
            "lawyer" to "محامي محام", "judge" to "قاضي", "teacher" to "مدرس معلم استاذ", "student" to "طالب طلاب", "school" to "مدرسه",
            "university" to "جامعه", "police" to "شرطه بوليس", "officer" to "ضابط", "detective" to "محقق تحقيق", "investigation" to "تحقيق",
            "crime" to "جريمه جرائم", "murder" to "قتل جريمه", "killer" to "قاتل", "killed" to "قتل مقتل", "thief" to "لص سارق", "prison" to "سجن",
            "journalist" to "صحفي صحافي", "writer" to "كاتب", "singer" to "مطرب مغني", "actor" to "ممثل", "artist" to "فنان", "engineer" to "مهندس",
            "businessman" to "رجل اعمال", "business" to "اعمال شركه", "company" to "شركه", "worker" to "عامل عمال", "farmer" to "فلاح مزارع",
            "driver" to "سائق سواق", "soldier" to "جندي جنود", "army" to "جيش", "war" to "حرب", "battle" to "معركه", "revolution" to "ثوره",
            "occupation" to "احتلال", "resistance" to "مقاومه", "french" to "فرنسي", "british" to "انجليزي بريطاني", "ottoman" to "عثماني",
            "spy" to "جاسوس مخابرات", "intelligence" to "مخابرات", "terrorism" to "ارهاب", "king" to "ملك", "queen" to "ملكه", "prince" to "امير",
            "princess" to "اميره", "sultan" to "سلطان", "caliph" to "خليفه", "leader" to "زعيم قائد", "president" to "رئيس", "politician" to "سياسي",
            "love" to "حب", "romance" to "حب رومانسي", "romantic" to "رومانسي حب", "marriage" to "زواج", "married" to "متزوج زواج", "wedding" to "زفاف زواج",
            "divorce" to "طلاق", "divorced" to "مطلقه طلاق", "wife" to "زوجه", "husband" to "زوج", "betrayal" to "خيانه", "affair" to "خيانه",
            "family" to "عائله اسره", "father" to "اب والد ابيه", "mother" to "ام والدته", "brother" to "اخ شقيق اخوه", "sister" to "اخت شقيقه",
            "son" to "ابن ابنه", "daughter" to "ابنه بنت", "children" to "اطفال ابناء اولاد", "child" to "طفل", "orphan" to "يتيم", "twins" to "توام",
            "widow" to "ارمله", "woman" to "امراه سيده", "women" to "نساء سيدات", "man" to "رجل", "girl" to "فتاه بنت", "boy" to "فتى شاب", "young" to "شاب شابه",
            "friend" to "صديق اصدقاء", "friends" to "اصدقاء", "neighbour" to "جار جيران", "neighbor" to "جار جيران", "neighbourhood" to "حي حاره",
            "neighborhood" to "حي حاره", "alley" to "حاره", "street" to "شارع", "village" to "قريه ضيعه", "city" to "مدينه", "desert" to "صحراء باديه",
            "sea" to "بحر", "house" to "بيت منزل", "palace" to "قصر", "island" to "جزيره", "farm" to "مزرعه", "hotel" to "فندق", "cafe" to "مقهى",
            "tribe" to "قبيله", "tribal" to "قبيله", "bedouin" to "بدوي باديه", "revenge" to "انتقام ثار", "vendetta" to "ثار", "money" to "مال اموال",
            "rich" to "ثري غني", "poor" to "فقير", "inheritance" to "ميراث ورثه", "treasure" to "كنز", "gold" to "ذهب", "drugs" to "مخدرات", "drug" to "مخدرات",
            "gang" to "عصابه", "mafia" to "مافيا عصابه", "smuggling" to "تهريب", "corruption" to "فساد", "kidnapped" to "خطف اختطاف", "kidnapping" to "خطف اختطاف",
            "secret" to "سر اسرار", "mystery" to "غموض غامض", "mysterious" to "غامض", "ghost" to "شبح اشباح", "jinn" to "جن", "magic" to "سحر", "horror" to "رعب",
            "death" to "موت وفاه", "dead" to "ميت موت", "accident" to "حادث", "disease" to "مرض", "illness" to "مرض", "cancer" to "سرطان", "memory" to "ذاكره",
            "old" to "قديم", "ancient" to "قديم", "history" to "تاريخ", "historical" to "تاريخي", "past" to "ماضي", "future" to "مستقبل", "life" to "حياه",
            "comedy" to "كوميدي كوميديا", "funny" to "كوميدي طريفه", "social" to "اجتماعي", "religious" to "ديني", "islam" to "اسلام", "islamic" to "اسلامي",
            "prophet" to "نبي رسول", "travel" to "سفر", "travels" to "سفر", "immigration" to "هجره", "refugee" to "لاجئ لاجئين", "exile" to "منفى",
            "football" to "كره قدم", "sport" to "رياضه", "ramadan" to "رمضان", "cooking" to "طبخ", "chef" to "طباخ شيف", "restaurant" to "مطعم",
            "damascus" to "دمشق شام", "aleppo" to "حلب", "syria" to "سوريا سوري", "syrian" to "سوري", "cairo" to "قاهره", "alexandria" to "اسكندريه",
            "egypt" to "مصر مصري", "egyptian" to "مصري", "jordan" to "اردن اردني", "jordanian" to "اردني", "amman" to "عمان", "lebanon" to "لبنان لبناني",
            "lebanese" to "لبناني", "beirut" to "بيروت", "iraq" to "عراق عراقي", "iraqi" to "عراقي", "baghdad" to "بغداد", "palestine" to "فلسطين فلسطيني",
            "palestinian" to "فلسطيني", "jerusalem" to "قدس", "kuwait" to "كويت كويتي", "kuwaiti" to "كويتي", "gulf" to "خليج خليجي", "saudi" to "سعودي",
            "turkish" to "تركي", "turkey" to "تركيا", "morocco" to "مغرب مغربي", "tunisia" to "تونس", "algeria" to "جزائر", "andalusia" to "اندلس",
            "upper" to "صعيد", "arab" to "عرب عربي", "poet" to "شاعر", "poetry" to "شعر", "robot" to "الي روبوت", "space" to "فضاء", "animals" to "حيوانات",
            "monster" to "وحش وحوش", "monsters" to "وحوش وحش", "hero" to "بطل", "adventure" to "مغامره مغامرات", "adventures" to "مغامرات",
        )

        /** Arabic words said more than one way (by stem). */
        private val SAME_MEANING: Map<String, String> = buildMap {
            for (group in listOf(
                "طبيب دكتور", "شرطه بوليس", "مدرس معلم استاذ", "عائله اسره", "حاره حي", "قريه ضيعه", "منزل بيت", "فلاح مزارع", "محامي محام",
                "زواج زفاف", "لص سارق حرامي", "ثري غني", "ثار انتقام", "شاعر شعر", "صحفي صحافي", "دمشق شام", "باديه صحراء بدوي", "مريض مرض",
                "محقق تحقيق", "طالب طلاب", "طفل اطفال", "صديق اصدقاء", "سر اسرار", "جريمه جرائم",
            )) for (w in group.split(' ')) stem(w)?.let { put(it, group) }
        }

        private val COUNTRY_WORDS = mapOf(
            "SY" to "سوريا سوري", "EG" to "مصر مصري", "JO" to "الاردن اردني", "LB" to "لبنان لبناني", "SA" to "السعوديه سعودي خليجي",
            "KW" to "الكويت كويتي خليجي", "AE" to "الامارات اماراتي خليجي", "QA" to "قطر قطري خليجي", "BH" to "البحرين بحريني خليجي",
            "OM" to "عماني خليجي", "IQ" to "العراق عراقي", "PS" to "فلسطين فلسطيني", "MA" to "المغرب مغربي", "TN" to "تونس تونسي",
            "DZ" to "الجزائر جزائري", "TR" to "تركيا تركي", "YE" to "اليمن يمني", "SD" to "السودان سوداني", "LY" to "ليبيا ليبي",
        )
        private val GENRE_WORDS = mapOf(
            "comedy" to "كوميدي كوميديا", "crime" to "جريمه", "history" to "تاريخي تاريخ", "bedouin" to "بدوي باديه", "shami" to "شام دمشق حاره",
            "saidi" to "صعيد صعيدي", "romance" to "رومانسي حب", "religious" to "ديني", "action" to "اكشن", "mystery" to "غموض", "horror" to "رعب",
            "fantasy" to "خيال سحر", "social" to "اجتماعي", "family" to "عائلي", "war" to "حرب", "kids" to "اطفال",
        )
    }
}
