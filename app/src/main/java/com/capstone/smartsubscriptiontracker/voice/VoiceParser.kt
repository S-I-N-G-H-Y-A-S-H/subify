package com.capstone.smartsubscriptiontracker.voice

import android.util.Log
import com.capstone.smartsubscriptiontracker.BuildConfig
import com.capstone.smartsubscriptiontracker.data.BillingCycle
import com.capstone.smartsubscriptiontracker.data.Catalogue
import com.capstone.smartsubscriptiontracker.data.IntervalUnit
import com.capstone.smartsubscriptiontracker.data.Subscription
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** What the user wants done to one subscription, understood from speech. */
enum class VoiceAction { ADD, UPDATE_PRICE, UPDATE_CYCLE, UPDATE_STATUS, UPDATE_RENEWAL, DELETE }

data class VoiceItem(
    val action: VoiceAction,
    val name: String,
    val serviceId: String = "",       // catalogue id (add) or Firestore doc id (update)
    val price: Double? = null,
    val currency: String? = null,     // "INR" | "USD"
    val cycle: BillingCycle? = null,
    val customInterval: Int? = null,
    val customUnit: IntervalUnit? = null,
    val status: String? = null,       // "ACTIVE" | "INACTIVE"
    val renewalDate: LocalDate? = null
)

/** Sends the transcript to Gemini and gets back structured subscription commands. */
object VoiceParser {

    private const val TAG = "VoiceParser"
    private const val MODEL = "gemini-3.5-flash-lite"

    /**
     * [existing] is only passed for update-with-voice: the model needs the user's
     * subscriptions (with their Firestore doc ids) to know what to change.
     */
    suspend fun parse(
        transcript: String,
        catalogue: Catalogue,
        existing: List<Subscription> = emptyList()
    ): List<VoiceItem> = withContext(Dispatchers.IO) {
        val key = BuildConfig.GEMINI_API_KEY
        check(key.isNotBlank()) { "GEMINI_API_KEY is missing. Add it to local.properties." }

        val today = LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE)
        val catalogueLines = catalogue.services.joinToString("\n") { "${it.id} | ${it.name}" }
        val existingLines = if (existing.isEmpty()) "" else
            "The user's current subscriptions (id | name | price | cycle | next renewal):\n" +
                    existing.joinToString("\n") { s ->
                        val renewal = s.nextRenewalDate.toDate().toInstant()
                            .atZone(ZoneId.systemDefault()).toLocalDate()
                        "${s.id} | ${s.serviceName} | ${s.price} ${s.currency} | ${s.billingCycle} | $renewal"
                    }

        val prompt = buildString {
            appendLine("You turn what a user said (Hinglish or Indian English) into commands for a subscription tracker app.")
            appendLine("Today's date: $today.")
            appendLine()
            appendLine("The user said: \"$transcript\"")
            appendLine()
            appendLine("Services available (id | name):")
            appendLine(catalogueLines)
            if (existingLines.isNotBlank()) {
                appendLine()
                appendLine(existingLines)
            }
            appendLine()
            appendLine("Possible actions: ADD, UPDATE_PRICE, UPDATE_CYCLE, UPDATE_STATUS, UPDATE_RENEWAL, DELETE.")
            appendLine("- ADD: a new subscription.")
            appendLine("- UPDATE_PRICE: change the price.")
            appendLine("- UPDATE_CYCLE: change the billing period.")
            appendLine("- UPDATE_STATUS: set status ACTIVE or INACTIVE.")
            appendLine("- UPDATE_RENEWAL: change the next renewal date.")
            appendLine("- DELETE: remove the subscription.")
            appendLine()
            appendLine("Rules:")
            appendLine("- Keep the order the user spoke in. One entry per subscription.")
            appendLine("- Match spoken names to the service list (fuzzy matching, transliterations, nicknames: \"gpt\" -> chatgpt, \"prime\" -> amazon-prime). Put the matched id in serviceId; if nothing matches, leave serviceId \"\" and write the name as heard.")
            appendLine("- \"300 rs\", \"Rs 300\", \"300 rupaye\" all mean price 300 with currency INR. \"dollars\" -> USD.")
            appendLine("- IMPORTANT: if a price is spoken for that service, its ADD item MUST include price and currency (and cycle if said). Never leave price \"\" when the user clearly said a price.")
            appendLine("- Cycle words: month/mahina/monthly/per month k hisaab se -> MONTHLY; year/saal/yearly/saalana -> YEARLY; 3 mahine/three months -> QUARTERLY; every N days/weeks/months/years, har 15 din -> CUSTOM with customInterval N and customUnit.")
            appendLine("- If the user asks to change the billing period, return UPDATE_CYCLE (NEVER UPDATE_PRICE). If they ask to change the price, return UPDATE_PRICE.")
            appendLine("- \"X se Y kardo\" / \"X ko Y kar do\" (e.g. \"monthly se quarterly kardo\", \"mahine ko saalana kar do\") ALWAYS means UPDATE_CYCLE with cycle Y — a billing-period change, never a price change.")
            appendLine("- For update actions set serviceId to the id of the subscription the user meant, and use \"\" for every field they did not ask to change.")
            appendLine("- \"band karo/inactive/pause\" -> UPDATE_STATUS with status INACTIVE; \"activate/shuru\" -> ACTIVE; \"delete/hatao/remove\" -> DELETE.")
            appendLine("- If nothing in the speech relates to subscriptions, return an empty items array.")
            appendLine()
            appendLine("Field values: price and customInterval are plain numbers as text (\"300\", \"15\"). currency is INR or USD. cycle is MONTHLY, QUARTERLY, YEARLY or CUSTOM. customUnit is DAY, WEEK, MONTH or YEAR. status is ACTIVE or INACTIVE. renewalDate is yyyy-MM-dd.")
            appendLine("IMPORTANT: fill EVERY field of every item. Use \"\" for any field the user did not say. Never omit a field.")
            appendLine()
            appendLine("Examples (input -> items):")
            appendLine("- \"Netflix add karo 300 rs per month\" -> [{action:\"ADD\", name:\"Netflix\", serviceId:\"netflix\", price:\"300\", currency:\"INR\", cycle:\"MONTHLY\", customInterval:\"\", customUnit:\"\", status:\"\", renewalDate:\"\"}]")
            appendLine("- \"Netflix aur spotify add karo\" -> [{action:\"ADD\", name:\"Netflix\", serviceId:\"netflix\", price:\"\", currency:\"\", cycle:\"\", customInterval:\"\", customUnit:\"\", status:\"\", renewalDate:\"\"}, {action:\"ADD\", name:\"Spotify\", serviceId:\"spotify\", price:\"\", currency:\"\", cycle:\"\", customInterval:\"\", customUnit:\"\", status:\"\", renewalDate:\"\"}]")
            appendLine("- \"Netflix ka price 400 kardo\" -> [{action:\"UPDATE_PRICE\", name:\"Netflix\", serviceId:<their id>, price:\"400\", currency:\"INR\", cycle:\"\", customInterval:\"\", customUnit:\"\", status:\"\", renewalDate:\"\"}]")
            appendLine("- \"Netflix monthly se yearly kardo\" -> [{action:\"UPDATE_CYCLE\", name:\"Netflix\", serviceId:<their id>, price:\"\", currency:\"\", cycle:\"YEARLY\", customInterval:\"\", customUnit:\"\", status:\"\", renewalDate:\"\"}]")
            appendLine("- \"ChatGPT ka plan 3 mahine ka kardo\" -> [{action:\"UPDATE_CYCLE\", name:\"ChatGPT\", serviceId:<their id>, price:\"\", currency:\"\", cycle:\"QUARTERLY\", customInterval:\"\", customUnit:\"\", status:\"\", renewalDate:\"\"}]")
            appendLine("- \"Bitwarden ko quarterly kar do\" -> [{action:\"UPDATE_CYCLE\", name:\"Bitwarden\", serviceId:<their id>, price:\"\", currency:\"\", cycle:\"QUARTERLY\", customInterval:\"\", customUnit:\"\", status:\"\", renewalDate:\"\"}]")
            appendLine("- \"Prime ki billing saalana kardo\" -> [{action:\"UPDATE_CYCLE\", name:\"Amazon Prime\", serviceId:<their id>, price:\"\", currency:\"\", cycle:\"YEARLY\", customInterval:\"\", customUnit:\"\", status:\"\", renewalDate:\"\"}]")
            appendLine("- \"Spotify har 15 din me kata hai\" -> [{action:\"ADD\", name:\"Spotify\", serviceId:\"spotify\", price:\"\", currency:\"\", cycle:\"CUSTOM\", customInterval:\"15\", customUnit:\"DAY\", status:\"\", renewalDate:\"\"}]")
            appendLine("- \"Spotify band karo\" -> [{action:\"UPDATE_STATUS\", name:\"Spotify\", serviceId:<their id>, price:\"\", currency:\"\", cycle:\"\", customInterval:\"\", customUnit:\"\", status:\"INACTIVE\", renewalDate:\"\"}]")
            appendLine("- \"Spotify hatao\" -> [{action:\"DELETE\", name:\"Spotify\", serviceId:<their id>, price:\"\", currency:\"\", cycle:\"\", customInterval:\"\", customUnit:\"\", status:\"\", renewalDate:\"\"}]")
            appendLine("Return JSON only.")
        }

        // Every field is required and a plain STRING, with enums only on action.
        // Smaller models tend to silently drop optional fields; forcing them to
        // emit everything (using "" for "not said") fixes that, and parseItems
        // turns "" back into null.
        fun field(name: String): JSONObject = JSONObject().put("type", "STRING")

        val itemSchema = JSONObject().apply {
            put("type", "OBJECT")
            put("properties", JSONObject().apply {
                put("action", field("action").put(
                    "enum", JSONArray(listOf("ADD", "UPDATE_PRICE", "UPDATE_CYCLE", "UPDATE_STATUS", "UPDATE_RENEWAL", "DELETE"))
                ))
                put("name", field("name"))
                put("serviceId", field("serviceId"))
                put("price", field("price"))
                put("currency", field("currency"))
                put("cycle", field("cycle"))
                put("customInterval", field("customInterval"))
                put("customUnit", field("customUnit"))
                put("status", field("status"))
                put("renewalDate", field("renewalDate"))
            })
            put("required", JSONArray(listOf(
                "action", "name", "serviceId", "price", "currency",
                "cycle", "customInterval", "customUnit", "status", "renewalDate"
            )))
        }

        val body = JSONObject().apply {
            put("contents", JSONArray().put(
                JSONObject().put("parts", JSONArray().put(JSONObject().put("text", prompt)))
            ))
            put("generationConfig", JSONObject()
                .put("temperature", 0.1)
                .put("responseMimeType", "application/json")
                .put("responseSchema", JSONObject().apply {
                    put("type", "OBJECT")
                    put("properties", JSONObject().put("items", JSONObject().apply {
                        put("type", "ARRAY")
                        put("items", itemSchema)
                    }))
                    put("required", JSONArray(listOf("items")))
                })
            )
        }

        Log.d(TAG, "transcript: $transcript")
        val response = post(body.toString())
        Log.d(TAG, "gemini raw: ${response.take(800)}")
        rescueCycle(parseItems(responseText(response)), transcript)

    }

    private fun post(bodyText: String): String {
        val url = URL(
            "https://generativelanguage.googleapis.com/v1beta/models/$MODEL:generateContent"
        )
        val conn = url.openConnection() as HttpURLConnection
        return try {
            conn.requestMethod = "POST"
            conn.setRequestProperty("Content-Type", "application/json")
            conn.setRequestProperty("x-goog-api-key", BuildConfig.GEMINI_API_KEY)
            conn.connectTimeout = 15_000
            conn.readTimeout = 30_000
            conn.doOutput = true
            conn.outputStream.use { it.write(bodyText.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val text = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) throw IOException("Gemini API error $code: ${text.take(400)}")
            text
        } finally {
            conn.disconnect()
        }
    }

    private fun responseText(json: String): String {
        val candidates = JSONObject(json).getJSONArray("candidates")
        return candidates.getJSONObject(0)
            .getJSONObject("content").getJSONArray("parts")
            .getJSONObject(0).getString("text")
    }

    private fun parseItems(json: String): List<VoiceItem> {
        val itemsJson = JSONObject(json).optJSONArray("items") ?: return emptyList()
        val out = mutableListOf<VoiceItem>()
        for (i in 0 until itemsJson.length()) {
            val o = itemsJson.getJSONObject(i)
            val action = enumOrNull<VoiceAction>(o.optString("action")) ?: continue
            val name = o.optString("name").trim()
            if (name.isEmpty() && action != VoiceAction.DELETE) continue
            out.add(
                VoiceItem(
                    action = action,
                    name = name,
                    serviceId = o.optString("serviceId").trim(),
                    price = numeric(o, "price"),
                    currency = allowed(o, "currency", "INR", "USD"),
                    cycle = enumOrNull<BillingCycle>(o.optString("cycle")),
                    customInterval = numeric(o, "customInterval")?.toInt(),
                    customUnit = enumOrNull<IntervalUnit>(o.optString("customUnit")),
                    status = allowed(o, "status", "ACTIVE", "INACTIVE"),
                    renewalDate = runCatching { LocalDate.parse(o.optString("renewalDate")) }.getOrNull()
                )
            )
        }
        return out
    }

    /** "Rs 300", "₹300", "300" all become 300.0; "" becomes null. */
    private fun numeric(o: JSONObject, key: String): Double? =
        o.optString(key).filter { it.isDigit() || it == '.' }.toDoubleOrNull()

    private inline fun <reified T : Enum<T>> enumOrNull(raw: String): T? =
        runCatching { enumValueOf<T>(raw.trim().uppercase().replace(' ', '_')) }.getOrNull()

    private fun allowed(o: JSONObject, key: String, vararg options: String): String? =
        o.optString(key).trim().uppercase().takeIf { it in options }

    /**
     * Safety net: the model occasionally labels a billing-period change as
     * UPDATE_PRICE and leaves cycle empty. If the transcript clearly contains a
     * cycle word and no parsed item carries a cycle, fill it in from the words.
     */
    private fun rescueCycle(items: List<VoiceItem>, transcript: String): List<VoiceItem> {
        if (items.any { it.cycle != null }) return items
        val detected = detectCycle(transcript) ?: return items
        val (cycle, interval, unit) = detected
        return items.map {
            // Only touches update commands; ADD items are confirmed on the review sheet anyway.
            if (it.action == VoiceAction.ADD) it
            else it.copy(cycle = cycle, customInterval = interval, customUnit = unit)
        }
    }

    /** (cycle, interval, unit) from spoken words, or null if no cycle was said. */
    private fun detectCycle(transcript: String): Triple<BillingCycle, Int?, IntervalUnit?>? {
        val t = transcript.lowercase()
        // CUSTOM first: "har 15 din", "every 6 months"
        val custom = Regex("(?:har|every|each)\\s+(\\d{1,2})\\s+(din|day|days|hafte|week|weeks|mahine|mahina|month|months|saal|sal|year|years)").find(t)
        if (custom != null) {
            val n = custom.groupValues[1].toInt()
            val unitWord = custom.groupValues[2]
            val unit = when {
                unitWord.startsWith("din") || unitWord.startsWith("day") -> IntervalUnit.DAY
                unitWord.startsWith("hafte") || unitWord.startsWith("week") -> IntervalUnit.WEEK
                unitWord.startsWith("mah") || unitWord.startsWith("month") -> IntervalUnit.MONTH
                else -> IntervalUnit.YEAR
            }
            return Triple(BillingCycle.CUSTOM, n, unit)
        }
        // QUARTERLY before MONTHLY: "3 mahine" contains "mahine".
        return when {
            listOf("quarterly", "quarter", "3 mahine", "teen mahine", "three months", "3 month", "3 months", "trimasik")
                .any { t.contains(it) } -> Triple(BillingCycle.QUARTERLY, null, null)
            listOf("yearly", "saalana", "salana", "annual", "saal", "year", "barsa")
                .any { t.contains(it) } -> Triple(BillingCycle.YEARLY, null, null)
            listOf("monthly", "per month", "mahine", "mahina", "month")
                .any { t.contains(it) } -> Triple(BillingCycle.MONTHLY, null, null)
            else -> null
        }
    }
}