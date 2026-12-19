package com.example.data.review

import com.example.data.local.ChapterReviewEntity
import org.json.JSONArray
import org.json.JSONObject

data class SyllabusChapter(
    val id: String,
    val name: String,
    val classLevel: String, // "11th" or "12th"
    val subject: String     // "Physics", "Chemistry", "Mathematics", "Biology"
) {
    val nameLower: String = name.lowercase()
    val subjectLower: String = subject.lowercase()
    val classLevelLower: String = classLevel.lowercase()
}

data class ParsedChapterReviewJson(
    val weakTopics: List<String>,
    val reviseTopics: List<String>,
    val practiceQuestionsCount: Int
)

data class ChapterCatalogOverrides(
    val customAndEditedChapters: Map<String, SyllabusChapter> = emptyMap(),
    val deletedChapterIds: Set<String> = emptySet()
)

object ChapterCatalog {

    val defaultSubjectOptions: List<String> = listOf("Physics", "Chemistry", "Mathematics", "Biology")

    val defaultClassOptions: List<String> = listOf("11th", "12th")

    fun resolveChapters(overrides: ChapterCatalogOverrides): List<SyllabusChapter> {
        val builtInIds = chapters.mapTo(HashSet(chapters.size * 2)) { it.id }
        val customAdded = overrides.customAndEditedChapters.values
            .filter { ch -> ch.id !in builtInIds && ch.id !in overrides.deletedChapterIds }
        val builtInResolved = chapters.mapNotNull { ch ->
            if (ch.id in overrides.deletedChapterIds) {
                null
            } else {
                overrides.customAndEditedChapters[ch.id] ?: ch
            }
        }
        return if (customAdded.isEmpty()) builtInResolved else customAdded + builtInResolved
    }

    val chapters: List<SyllabusChapter> = listOf(
        // Class 11 Physics
        SyllabusChapter("11_phy_units", "Units and Measurements", "11th", "Physics"),
        SyllabusChapter("11_phy_motion_line", "Motion in a Straight Line", "11th", "Physics"),
        SyllabusChapter("11_phy_motion_plane", "Motion in a Plane", "11th", "Physics"),
        SyllabusChapter("11_phy_laws_motion", "Laws of Motion", "11th", "Physics"),
        SyllabusChapter("11_phy_work_energy", "Work, Energy and Power", "11th", "Physics"),
        SyllabusChapter("11_phy_rotational", "System of Particles and Rotational Motion", "11th", "Physics"),
        SyllabusChapter("11_phy_gravitation", "Gravitation", "11th", "Physics"),
        SyllabusChapter("11_phy_solids", "Mechanical Properties of Solids", "11th", "Physics"),
        SyllabusChapter("11_phy_fluids", "Mechanical Properties of Fluids", "11th", "Physics"),
        SyllabusChapter("11_phy_thermal", "Thermal Properties of Matter", "11th", "Physics"),
        SyllabusChapter("11_phy_thermo", "Thermodynamics", "11th", "Physics"),
        SyllabusChapter("11_phy_ktg", "Kinetic Theory", "11th", "Physics"),
        SyllabusChapter("11_phy_oscillations", "Oscillations", "11th", "Physics"),
        SyllabusChapter("11_phy_waves", "Waves", "11th", "Physics"),

        // Class 12 Physics
        SyllabusChapter("12_phy_charges", "Electric Charges and Fields", "12th", "Physics"),
        SyllabusChapter("12_phy_potential", "Electrostatic Potential and Capacitance", "12th", "Physics"),
        SyllabusChapter("12_phy_current", "Current Electricity", "12th", "Physics"),
        SyllabusChapter("12_phy_moving_charges", "Moving Charges and Magnetism", "12th", "Physics"),
        SyllabusChapter("12_phy_magnetism", "Magnetism and Matter", "12th", "Physics"),
        SyllabusChapter("12_phy_emi", "Electromagnetic Induction", "12th", "Physics"),
        SyllabusChapter("12_phy_ac", "Alternating Current", "12th", "Physics"),
        SyllabusChapter("12_phy_em_waves", "Electromagnetic Waves", "12th", "Physics"),
        SyllabusChapter("12_phy_ray_optics", "Ray Optics and Optical Instruments", "12th", "Physics"),
        SyllabusChapter("12_phy_wave_optics", "Wave Optics", "12th", "Physics"),
        SyllabusChapter("12_phy_dual_nature", "Dual Nature of Radiation and Matter", "12th", "Physics"),
        SyllabusChapter("12_phy_atoms", "Atoms", "12th", "Physics"),
        SyllabusChapter("12_phy_nuclei", "Nuclei", "12th", "Physics"),
        SyllabusChapter("12_phy_semiconductors", "Semiconductor Electronics", "12th", "Physics"),

        // Class 11 Chemistry
        SyllabusChapter("11_chem_basic", "Some Basic Concepts of Chemistry", "11th", "Chemistry"),
        SyllabusChapter("11_chem_atom", "Structure of Atom", "11th", "Chemistry"),
        SyllabusChapter("11_chem_periodicity", "Classification of Elements and Periodicity", "11th", "Chemistry"),
        SyllabusChapter("11_chem_bonding", "Chemical Bonding and Molecular Structure", "11th", "Chemistry"),
        SyllabusChapter("11_chem_thermo", "Thermodynamics", "11th", "Chemistry"),
        SyllabusChapter("11_chem_equilibrium", "Equilibrium", "11th", "Chemistry"),
        SyllabusChapter("11_chem_redox", "Redox Reactions", "11th", "Chemistry"),
        SyllabusChapter("11_chem_goc", "Organic Chemistry: Basic Principles and Techniques", "11th", "Chemistry"),
        SyllabusChapter("11_chem_hydrocarbons", "Hydrocarbons", "11th", "Chemistry"),

        // Class 12 Chemistry
        SyllabusChapter("12_chem_solutions", "Solutions", "12th", "Chemistry"),
        SyllabusChapter("12_chem_electrochem", "Electrochemistry", "12th", "Chemistry"),
        SyllabusChapter("12_chem_kinetics", "Chemical Kinetics", "12th", "Chemistry"),
        SyllabusChapter("12_chem_d_f_block", "The d- and f-Block Elements", "12th", "Chemistry"),
        SyllabusChapter("12_chem_coord", "Coordination Compounds", "12th", "Chemistry"),
        SyllabusChapter("12_chem_haloalkanes", "Haloalkanes and Haloarenes", "12th", "Chemistry"),
        SyllabusChapter("12_chem_alcohols", "Alcohols, Phenols and Ethers", "12th", "Chemistry"),
        SyllabusChapter("12_chem_aldehydes", "Aldehydes, Ketones and Carboxylic Acids", "12th", "Chemistry"),
        SyllabusChapter("12_chem_amines", "Amines", "12th", "Chemistry"),
        SyllabusChapter("12_chem_biomolecules", "Biomolecules", "12th", "Chemistry"),

        // Class 11 Mathematics
        SyllabusChapter("11_math_sets", "Sets", "11th", "Mathematics"),
        SyllabusChapter("11_math_relations", "Relations and Functions", "11th", "Mathematics"),
        SyllabusChapter("11_math_trig", "Trigonometric Functions", "11th", "Mathematics"),
        SyllabusChapter("11_math_complex", "Complex Numbers and Quadratic Equations", "11th", "Mathematics"),
        SyllabusChapter("11_math_inequalities", "Linear Inequalities", "11th", "Mathematics"),
        SyllabusChapter("11_math_permutations", "Permutations and Combinations", "11th", "Mathematics"),
        SyllabusChapter("11_math_binomial", "Binomial Theorem", "11th", "Mathematics"),
        SyllabusChapter("11_math_sequences", "Sequences and Series", "11th", "Mathematics"),
        SyllabusChapter("11_math_lines", "Straight Lines", "11th", "Mathematics"),
        SyllabusChapter("11_math_conics", "Conic Sections", "11th", "Mathematics"),
        SyllabusChapter("11_math_3d", "Introduction to Three Dimensional Geometry", "11th", "Mathematics"),
        SyllabusChapter("11_math_limits", "Limits and Derivatives", "11th", "Mathematics"),
        SyllabusChapter("11_math_statistics", "Statistics", "11th", "Mathematics"),
        SyllabusChapter("11_math_probability", "Probability", "11th", "Mathematics"),

        // Class 12 Mathematics
        SyllabusChapter("12_math_relations", "Relations and Functions", "12th", "Mathematics"),
        SyllabusChapter("12_math_inv_trig", "Inverse Trigonometric Functions", "12th", "Mathematics"),
        SyllabusChapter("12_math_matrices", "Matrices", "12th", "Mathematics"),
        SyllabusChapter("12_math_determinants", "Determinants", "12th", "Mathematics"),
        SyllabusChapter("12_math_continuity", "Continuity and Differentiability", "12th", "Mathematics"),
        SyllabusChapter("12_math_aod", "Application of Derivatives", "12th", "Mathematics"),
        SyllabusChapter("12_math_integrals", "Integrals", "12th", "Mathematics"),
        SyllabusChapter("12_math_aoi", "Application of Integrals", "12th", "Mathematics"),
        SyllabusChapter("12_math_diff_eq", "Differential Equations", "12th", "Mathematics"),
        SyllabusChapter("12_math_vectors", "Vector Algebra", "12th", "Mathematics"),
        SyllabusChapter("12_math_3d", "Three Dimensional Geometry", "12th", "Mathematics"),
        SyllabusChapter("12_math_lpp", "Linear Programming", "12th", "Mathematics"),
        SyllabusChapter("12_math_probability", "Probability", "12th", "Mathematics"),

        // Class 11 Biology
        SyllabusChapter("11_bio_living_world", "The Living World", "11th", "Biology"),
        SyllabusChapter("11_bio_classification", "Biological Classification", "11th", "Biology"),
        SyllabusChapter("11_bio_plant_kingdom", "Plant Kingdom", "11th", "Biology"),
        SyllabusChapter("11_bio_animal_kingdom", "Animal Kingdom", "11th", "Biology"),
        SyllabusChapter("11_bio_morphology", "Morphology of Flowering Plants", "11th", "Biology"),
        SyllabusChapter("11_bio_anatomy", "Anatomy of Flowering Plants", "11th", "Biology"),
        SyllabusChapter("11_bio_structural", "Structural Organisation in Animals", "11th", "Biology"),
        SyllabusChapter("11_bio_cell", "Cell: The Unit of Life", "11th", "Biology"),
        SyllabusChapter("11_bio_biomolecules", "Biomolecules", "11th", "Biology"),
        SyllabusChapter("11_bio_cell_cycle", "Cell Cycle and Cell Division", "11th", "Biology"),
        SyllabusChapter("11_bio_photosynthesis", "Photosynthesis in Higher Plants", "11th", "Biology"),
        SyllabusChapter("11_bio_respiration", "Respiration in Plants", "11th", "Biology"),
        SyllabusChapter("11_bio_plant_growth", "Plant Growth and Development", "11th", "Biology"),
        SyllabusChapter("11_bio_breathing", "Breathing and Exchange of Gases", "11th", "Biology"),
        SyllabusChapter("11_bio_circulation", "Body Fluids and Circulation", "11th", "Biology"),
        SyllabusChapter("11_bio_excretion", "Excretory Products and their Elimination", "11th", "Biology"),
        SyllabusChapter("11_bio_locomotion", "Locomotion and Movement", "11th", "Biology"),
        SyllabusChapter("11_bio_neural", "Neural Control and Coordination", "11th", "Biology"),
        SyllabusChapter("11_bio_endocrine", "Chemical Coordination and Integration", "11th", "Biology"),

        // Class 12 Biology
        SyllabusChapter("12_bio_repro_plants", "Sexual Reproduction in Flowering Plants", "12th", "Biology"),
        SyllabusChapter("12_bio_human_repro", "Human Reproduction", "12th", "Biology"),
        SyllabusChapter("12_bio_repro_health", "Reproductive Health", "12th", "Biology"),
        SyllabusChapter("12_bio_inheritance", "Principles of Inheritance and Variation", "12th", "Biology"),
        SyllabusChapter("12_bio_molecular", "Molecular Basis of Inheritance", "12th", "Biology"),
        SyllabusChapter("12_bio_evolution", "Evolution", "12th", "Biology"),
        SyllabusChapter("12_bio_health_disease", "Human Health and Disease", "12th", "Biology"),
        SyllabusChapter("12_bio_microbes", "Microbes in Human Welfare", "12th", "Biology"),
        SyllabusChapter("12_bio_biotech_principles", "Biotechnology: Principles and Processes", "12th", "Biology"),
        SyllabusChapter("12_bio_biotech_apps", "Biotechnology and its Applications", "12th", "Biology"),
        SyllabusChapter("12_bio_organisms", "Organisms and Populations", "12th", "Biology"),
        SyllabusChapter("12_bio_ecosystem", "Ecosystem", "12th", "Biology"),
        SyllabusChapter("12_bio_biodiversity", "Biodiversity and Conservation", "12th", "Biology")
    )

    val sampleJson: String = """
{
  "chapter": "System of Particles and Rotational Motion",
  "weakTopics": [
    "Moment of Inertia of Composite Bodies",
    "Rolling Motion without Slipping",
    "Conservation of Angular Momentum"
  ],
  "whatToRevise": [
    "Parallel and Perpendicular Axis Theorems",
    "Torque and Angular Acceleration relation",
    "Rolling kinetic energy formula"
  ],
  "practiceQuestionsCount": 30
}
    """.trimIndent()

    val sampleChatGptPrompt: String = """
Create a downloadable .json file for my chapter review based on my test performance and mistakes. Use ONLY this exact JSON schema so ExamPulse can read it offline:

$sampleJson
    """.trimIndent()
}

object ChapterReviewJsonParser {

    fun parse(rawText: String): Result<ParsedChapterReviewJson> = runCatching {
        val cleaned = extractJsonObject(rawText)
        val obj = JSONObject(cleaned)

        val weakTopics = readStringList(
            obj,
            listOf("weakTopics", "weak_topics", "weakAreas", "weak_areas", "topicsToImprove")
        )
        val reviseTopics = readStringList(
            obj,
            listOf("whatToRevise", "what_to_revise", "reviseTopics", "revise_topics", "revisionTopics", "revision", "revise")
        )
        val practiceCount = readPracticeCount(obj)

        if (weakTopics.isEmpty() && reviseTopics.isEmpty() && practiceCount <= 0) {
            throw IllegalArgumentException(
                "JSON must contain weakTopics, whatToRevise, and practiceQuestionsCount."
            )
        }

        ParsedChapterReviewJson(
            weakTopics = weakTopics,
            reviseTopics = reviseTopics,
            practiceQuestionsCount = practiceCount.coerceAtLeast(0)
        )
    }

    fun decodeStringList(jsonArrayStr: String): List<String> = runCatching {
        val arr = JSONArray(jsonArrayStr)
        (0 until arr.length()).mapNotNull { i ->
            arr.optString(i).trim().takeIf { it.isNotBlank() }
        }
    }.getOrDefault(emptyList())

    fun encodeStringList(items: List<String>): String {
        val arr = JSONArray()
        items.forEach { arr.put(it) }
        return arr.toString()
    }

    fun toEntity(chapter: SyllabusChapter, parsed: ParsedChapterReviewJson, rawJson: String): ChapterReviewEntity {
        return ChapterReviewEntity(
            chapterId = chapter.id,
            chapterName = chapter.name,
            classLevel = chapter.classLevel,
            subject = chapter.subject,
            weakTopicsJson = encodeStringList(parsed.weakTopics),
            reviseTopicsJson = encodeStringList(parsed.reviseTopics),
            practiceQuestionsCount = parsed.practiceQuestionsCount,
            rawJson = rawJson,
            updatedAt = System.currentTimeMillis()
        )
    }

    private fun extractJsonObject(raw: String): String {
        val trimmed = raw.trim()
        val fenceMatch = Regex("```(?:json)?\\s*([\\s\\S]*?)```", RegexOption.IGNORE_CASE).find(trimmed)
        val unwrapped = fenceMatch?.groupValues?.get(1)?.trim() ?: trimmed
        val firstBrace = unwrapped.indexOf('{')
        val lastBrace = unwrapped.lastIndexOf('}')
        if (firstBrace == -1 || lastBrace <= firstBrace) {
            throw IllegalArgumentException("No valid JSON object found in file.")
        }
        return unwrapped.substring(firstBrace, lastBrace + 1)
    }

    private fun readStringList(obj: JSONObject, keys: List<String>): List<String> {
        for (key in keys) {
            val arr = obj.optJSONArray(key)
            if (arr != null) {
                val list = mutableListOf<String>()
                for (i in 0 until arr.length()) {
                    val elem = arr.opt(i)
                    when (elem) {
                        is String -> elem.trim().takeIf { it.isNotBlank() }?.let { list.add(it) }
                        is JSONObject -> {
                            val label = elem.optString("topic")
                                .ifBlank { elem.optString("name") }
                                .ifBlank { elem.optString("title") }
                                .trim()
                            if (label.isNotBlank()) list.add(label)
                        }
                    }
                }
                if (list.isNotEmpty()) return list
            }
            val single = obj.optString(key).trim()
            if (single.isNotBlank() && single != "null") {
                return single.split(",").map { it.trim() }.filter { it.isNotBlank() }
            }
        }
        return emptyList()
    }

    private fun readPracticeCount(obj: JSONObject): Int {
        val keys = listOf(
            "practiceQuestionsCount",
            "practice_questions_count",
            "questionsToPractice",
            "questions_to_practice",
            "practiceQuestions",
            "practice_questions",
            "recommendedQuestions",
            "recommended_questions"
        )
        for (key in keys) {
            if (!obj.has(key)) continue
            val value = obj.opt(key)
            when (value) {
                is Number -> return value.toInt()
                is String -> {
                    val num = Regex("\\d+").find(value)?.value?.toIntOrNull()
                    if (num != null) return num
                }
            }
        }
        return 0
    }
}

object ChapterCatalogOverridesCodec {

    fun encode(overrides: ChapterCatalogOverrides): String {
        val root = JSONObject()
        val chaptersArr = JSONArray()
        overrides.customAndEditedChapters.values.forEach { ch ->
            chaptersArr.put(
                JSONObject().apply {
                    put("id", ch.id)
                    put("name", ch.name)
                    put("classLevel", ch.classLevel)
                    put("subject", ch.subject)
                }
            )
        }
        val deletedArr = JSONArray()
        overrides.deletedChapterIds.forEach { deletedArr.put(it) }
        root.put("customAndEditedChapters", chaptersArr)
        root.put("deletedChapterIds", deletedArr)
        return root.toString()
    }

    fun encodeToJsonObject(overrides: ChapterCatalogOverrides): JSONObject {
        return JSONObject(encode(overrides))
    }

    fun decode(raw: String?): ChapterCatalogOverrides {
        if (raw.isNullOrBlank()) return ChapterCatalogOverrides()
        return runCatching {
            decodeFromJsonObject(JSONObject(raw))
        }.getOrDefault(ChapterCatalogOverrides())
    }

    fun decodeFromJsonObject(root: JSONObject?): ChapterCatalogOverrides {
        if (root == null) return ChapterCatalogOverrides()
        val chaptersMap = LinkedHashMap<String, SyllabusChapter>()
        val chaptersArr = root.optJSONArray("customAndEditedChapters")
        if (chaptersArr != null) {
            for (i in 0 until chaptersArr.length()) {
                val obj = chaptersArr.optJSONObject(i) ?: continue
                val id = obj.optString("id").trim()
                val name = obj.optString("name").trim()
                val classLevel = obj.optString("classLevel").trim().ifBlank { "11th" }
                val subject = obj.optString("subject").trim().ifBlank { "Physics" }
                if (id.isNotBlank() && name.isNotBlank()) {
                    chaptersMap[id] = SyllabusChapter(
                        id = id,
                        name = name,
                        classLevel = classLevel,
                        subject = subject
                    )
                }
            }
        }
        val deletedIds = LinkedHashSet<String>()
        val deletedArr = root.optJSONArray("deletedChapterIds")
        if (deletedArr != null) {
            for (i in 0 until deletedArr.length()) {
                val id = deletedArr.optString(i).trim()
                if (id.isNotBlank()) deletedIds.add(id)
            }
        }
        return ChapterCatalogOverrides(
            customAndEditedChapters = chaptersMap,
            deletedChapterIds = deletedIds
        )
    }
}
