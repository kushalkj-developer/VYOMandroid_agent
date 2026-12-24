package com.example.connectors

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

class WorkspaceHttpException(
    val statusCode: Int,
    override val message: String,
) : IOException(message)

/**
 * Direct REST client for all 9 Google Workspace connectors backed by the user's Google OAuth Bearer token.
 */
object GoogleWorkspaceApiClient {

    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()
    }

    // region 1. GMAIL
    suspend fun searchGmailMessages(
        accessToken: String,
        query: String = "",
        maxResults: Int = 5,
    ): String = withContext(Dispatchers.IO) {
        val urlBuilder = "https://gmail.googleapis.com/gmail/v1/users/me/messages".toHttpUrl().newBuilder()
            .addQueryParameter("maxResults", maxResults.coerceIn(1, 10).toString())
        val cleanedQuery = extractGmailSearchTerms(query)
        if (cleanedQuery.isNotBlank()) {
            urlBuilder.addQueryParameter("q", cleanedQuery)
        }
        val listObj = JSONObject(executeGet(urlBuilder.build().toString(), accessToken))
        val messages = listObj.optJSONArray("messages") ?: return@withContext "No matching emails found in Gmail."
        if (messages.length() == 0) return@withContext "No matching emails found in Gmail."

        val lines = mutableListOf<String>()
        val limit = minOf(messages.length(), maxResults)
        for (i in 0 until limit) {
            val id = messages.optJSONObject(i)?.optString("id").orEmpty()
            if (id.isBlank()) continue
            val detailUrl = "https://gmail.googleapis.com/gmail/v1/users/me/messages/$id" +
                "?format=metadata&metadataHeaders=Subject&metadataHeaders=From&metadataHeaders=Date"
            val detail = runCatching { JSONObject(executeGet(detailUrl, accessToken)) }.getOrNull() ?: continue
            val snippet = detail.optString("snippet").trim()
            val headers = detail.optJSONObject("payload")?.optJSONArray("headers")
            val subject = findHeader(headers, "Subject").ifBlank { "(No Subject)" }
            val from = findHeader(headers, "From").ifBlank { "Unknown sender" }
            val date = findHeader(headers, "Date")
            lines += "${i + 1}. From: $from | Subject: $subject | Date: $date | Preview: ${snippet.take(140)}"
        }
        if (lines.isEmpty()) "No readable emails found in Gmail." else "Gmail results:\n" + lines.joinToString("\n")
    }

    suspend fun sendGmailMessage(
        accessToken: String,
        to: String,
        subject: String,
        body: String,
    ): String = withContext(Dispatchers.IO) {
        val rawMime = buildString {
            appendLine("To: ${to.trim()}")
            appendLine("Subject: ${subject.trim().ifBlank { "Message from VYOM" }}")
            appendLine("MIME-Version: 1.0")
            appendLine("Content-Type: text/plain; charset=utf-8")
            appendLine()
            append(body)
        }
        val encoded = Base64.encodeToString(
            rawMime.toByteArray(Charsets.UTF_8),
            Base64.URL_SAFE or Base64.NO_WRAP,
        )
        val payload = JSONObject().put("raw", encoded).toString()
        val response = JSONObject(
            executePost("https://gmail.googleapis.com/gmail/v1/users/me/messages/send", accessToken, payload),
        )
        val sentId = response.optString("id")
        "Email sent successfully via Gmail (message id: ${sentId.ifBlank { "confirmed" }})."
    }

    suspend fun createGmailDraft(
        accessToken: String,
        to: String,
        subject: String,
        body: String,
    ): String = withContext(Dispatchers.IO) {
        val rawMime = buildString {
            if (to.isNotBlank()) appendLine("To: ${to.trim()}")
            appendLine("Subject: ${subject.trim().ifBlank { "Draft from VYOM" }}")
            appendLine("MIME-Version: 1.0")
            appendLine("Content-Type: text/plain; charset=utf-8")
            appendLine()
            append(body)
        }
        val encoded = Base64.encodeToString(
            rawMime.toByteArray(Charsets.UTF_8),
            Base64.URL_SAFE or Base64.NO_WRAP,
        )
        val payload = JSONObject()
            .put("message", JSONObject().put("raw", encoded))
            .toString()
        val response = JSONObject(
            executePost("https://gmail.googleapis.com/gmail/v1/users/me/drafts", accessToken, payload),
        )
        val draftId = response.optString("id")
        "Saved Gmail draft${if (to.isNotBlank()) " to ${to.trim()}" else ""} (draft id: ${draftId.ifBlank { "created" }})."
    }
    // endregion

    // region 2. GOOGLE CALENDAR
    suspend fun listUpcomingCalendarEvents(
        accessToken: String,
        query: String = "",
        maxResults: Int = 8,
    ): String = withContext(Dispatchers.IO) {
        val nowIso = isoNowUtc()
        val urlBuilder = "https://www.googleapis.com/calendar/v3/calendars/primary/events".toHttpUrl().newBuilder()
            .addQueryParameter("timeMin", nowIso)
            .addQueryParameter("singleEvents", "true")
            .addQueryParameter("orderBy", "startTime")
            .addQueryParameter("maxResults", maxResults.coerceIn(1, 12).toString())
        val q = extractCalendarSearchTerms(query)
        if (q.isNotBlank()) {
            urlBuilder.addQueryParameter("q", q)
        }
        val root = JSONObject(executeGet(urlBuilder.build().toString(), accessToken))
        val items = root.optJSONArray("items") ?: return@withContext "Your Google Calendar has no upcoming events."
        if (items.length() == 0) return@withContext "Your Google Calendar has no upcoming events."

        val lines = mutableListOf<String>()
        for (i in 0 until items.length()) {
            val ev = items.optJSONObject(i) ?: continue
            val summary = ev.optString("summary").ifBlank { "(Untitled Event)" }
            val startObj = ev.optJSONObject("start")
            val startStr = startObj?.optString("dateTime").orEmpty()
                .ifBlank { startObj?.optString("date").orEmpty() }
            val location = ev.optString("location").trim()
            val locSuffix = if (location.isNotBlank()) " @ $location" else ""
            lines += "${i + 1}. $summary — $startStr$locSuffix"
        }
        "Google Calendar upcoming events:\n" + lines.joinToString("\n")
    }

    suspend fun createCalendarEvent(
        accessToken: String,
        summary: String,
        startIso: String,
        endIso: String,
        description: String = "",
    ): String = withContext(Dispatchers.IO) {
        val payload = JSONObject().apply {
            put("summary", summary.trim().ifBlank { "VYOM Scheduled Event" })
            if (description.isNotBlank()) put("description", description)
            put("start", JSONObject().put("dateTime", startIso))
            put("end", JSONObject().put("dateTime", endIso))
        }.toString()
        val resp = JSONObject(
            executePost("https://www.googleapis.com/calendar/v3/calendars/primary/events", accessToken, payload),
        )
        "Created Google Calendar event \"${resp.optString("summary", summary)}\" starting $startIso."
    }

    suspend fun cancelOrUpdateCalendarEvent(
        accessToken: String,
        query: String,
        cancel: Boolean,
        newSummary: String = "",
    ): String = withContext(Dispatchers.IO) {
        val searchUrl = "https://www.googleapis.com/calendar/v3/calendars/primary/events".toHttpUrl().newBuilder()
            .addQueryParameter("timeMin", isoNowUtc())
            .addQueryParameter("singleEvents", "true")
            .addQueryParameter("orderBy", "startTime")
            .addQueryParameter("maxResults", "5")
            .apply {
                val terms = extractCalendarSearchTerms(query)
                if (terms.isNotBlank()) addQueryParameter("q", terms)
            }
            .build()
            .toString()
        val root = JSONObject(executeGet(searchUrl, accessToken))
        val items = root.optJSONArray("items")
        val target = items?.optJSONObject(0)
            ?: return@withContext "No matching upcoming Google Calendar event found to modify."
        val eventId = target.optString("id")
        val summary = target.optString("summary", "Event")
        if (cancel) {
            executeDelete(
                "https://www.googleapis.com/calendar/v3/calendars/primary/events/$eventId",
                accessToken,
            )
            "Cancelled Google Calendar event \"$summary\"."
        } else {
            val title = newSummary.ifBlank { summary }
            val payload = JSONObject().put("summary", title).toString()
            executePatch(
                "https://www.googleapis.com/calendar/v3/calendars/primary/events/$eventId",
                accessToken,
                payload,
            )
            "Updated Google Calendar event to \"$title\"."
        }
    }
    // endregion

    // region 3. GOOGLE DRIVE
    suspend fun searchDriveFiles(
        accessToken: String,
        query: String = "",
        mimeTypeFilter: String? = null,
        maxResults: Int = 8,
    ): String = withContext(Dispatchers.IO) {
        val items = fetchDriveFileObjects(accessToken, query, mimeTypeFilter, maxResults)
        if (items.isEmpty()) return@withContext "No matching files found in Google Drive."
        val lines = items.mapIndexed { idx, f ->
            val name = f.optString("name", "Untitled")
            val mime = friendlyMimeLabel(f.optString("mimeType"))
            val modified = f.optString("modifiedTime").take(10)
            "${idx + 1}. $name ($mime, modified $modified)"
        }
        "Google Drive files:\n" + lines.joinToString("\n")
    }

    private fun fetchDriveFileObjects(
        accessToken: String,
        query: String,
        mimeTypeFilter: String?,
        maxResults: Int,
    ): List<JSONObject> {
        val clauses = mutableListOf("trashed = false")
        if (!mimeTypeFilter.isNullOrBlank()) {
            clauses += "mimeType = '$mimeTypeFilter'"
        }
        val cleanTerms = extractWorkspaceFilenameHint(query)
        if (cleanTerms.isNotBlank()) {
            val escaped = cleanTerms.replace("'", "\\'")
            clauses += "name contains '$escaped'"
        }
        val url = "https://www.googleapis.com/drive/v3/files".toHttpUrl().newBuilder()
            .addQueryParameter("q", clauses.joinToString(" and "))
            .addQueryParameter("orderBy", "modifiedTime desc")
            .addQueryParameter("pageSize", maxResults.coerceIn(1, 15).toString())
            .addQueryParameter("fields", "files(id,name,mimeType,modifiedTime,webViewLink)")
            .build()
            .toString()
        val root = JSONObject(executeGet(url, accessToken))
        val arr = root.optJSONArray("files") ?: return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                arr.optJSONObject(i)?.let { add(it) }
            }
        }
    }
    // endregion

    // region 4. GOOGLE DOCS
    suspend fun readTopGoogleDoc(
        accessToken: String,
        query: String,
    ): String = withContext(Dispatchers.IO) {
        val docs = fetchDriveFileObjects(
            accessToken = accessToken,
            query = query,
            mimeTypeFilter = "application/vnd.google-apps.document",
            maxResults = 4,
        )
        if (docs.isEmpty()) {
            return@withContext "No matching Google Docs found in your Drive."
        }
        val target = docs.first()
        val docId = target.optString("id")
        val title = target.optString("name", "Google Doc")
        val docObj = JSONObject(
            executeGet("https://docs.googleapis.com/v1/documents/$docId", accessToken),
        )
        val bodyContent = docObj.optJSONObject("body")?.optJSONArray("content")
        val text = extractGoogleDocPlainText(bodyContent).take(2200)
        val others = docs.drop(1).joinToString(", ") { it.optString("name") }
        buildString {
            appendLine("Google Doc: \"$title\"")
            if (text.isBlank()) appendLine("(Document is empty)") else appendLine(text)
            if (others.isNotBlank()) appendLine("Other matching docs: $others")
        }.trim()
    }

    private fun extractGoogleDocPlainText(contentArr: JSONArray?): String {
        if (contentArr == null) return ""
        val sb = StringBuilder()
        for (i in 0 until contentArr.length()) {
            val elem = contentArr.optJSONObject(i) ?: continue
            val para = elem.optJSONObject("paragraph") ?: continue
            val elements = para.optJSONArray("elements") ?: continue
            for (j in 0 until elements.length()) {
                val textRun = elements.optJSONObject(j)?.optJSONObject("textRun") ?: continue
                sb.append(textRun.optString("content"))
            }
        }
        return sb.toString().trim()
    }

    suspend fun createOrAppendGoogleDoc(
        accessToken: String,
        titleHint: String,
        contentText: String,
        createNew: Boolean = false,
    ): String = withContext(Dispatchers.IO) {
        val docs = if (!createNew) {
            fetchDriveFileObjects(
                accessToken = accessToken,
                query = titleHint,
                mimeTypeFilter = "application/vnd.google-apps.document",
                maxResults = 3,
            )
        } else {
            emptyList()
        }
        val docId: String
        val docTitle: String
        if (docs.isNotEmpty() && !createNew) {
            docId = docs.first().optString("id")
            docTitle = docs.first().optString("name", "Google Doc")
        } else {
            val cleanTitle = titleHint.ifBlank { "VYOM Note" }.take(80)
            val created = JSONObject(
                executePost(
                    "https://docs.googleapis.com/v1/documents",
                    accessToken,
                    JSONObject().put("title", cleanTitle).toString(),
                ),
            )
            docId = created.optString("documentId")
            docTitle = created.optString("title", cleanTitle)
        }
        val toInsert = contentText.trim()
        if (toInsert.isNotEmpty()) {
            val batchPayload = JSONObject().put(
                "requests",
                JSONArray().put(
                    JSONObject().put(
                        "insertText",
                        JSONObject()
                            .put("text", "\n$toInsert\n")
                            .put("endOfSegmentLocation", JSONObject().put("segmentId", "")),
                    ),
                ),
            ).toString()
            executePost("https://docs.googleapis.com/v1/documents/$docId:batchUpdate", accessToken, batchPayload)
        }
        "Updated Google Doc \"$docTitle\"."
    }
    // endregion

    // region 5. GOOGLE SHEETS
    suspend fun readTopGoogleSheet(
        accessToken: String,
        query: String,
    ): String = withContext(Dispatchers.IO) {
        val sheets = fetchDriveFileObjects(
            accessToken = accessToken,
            query = query,
            mimeTypeFilter = "application/vnd.google-apps.spreadsheet",
            maxResults = 4,
        )
        if (sheets.isEmpty()) return@withContext "No matching Google Sheets found in your Drive."
        val target = sheets.first()
        val sheetId = target.optString("id")
        val title = target.optString("name", "Spreadsheet")
        val meta = JSONObject(
            executeGet("https://sheets.googleapis.com/v4/spreadsheets/$sheetId?fields=properties.title,sheets.properties.title", accessToken),
        )
        val firstTab = meta.optJSONArray("sheets")
            ?.optJSONObject(0)
            ?.optJSONObject("properties")
            ?.optString("title")
            .orEmpty()
            .ifBlank { "Sheet1" }
        val rangeUrl = "https://sheets.googleapis.com/v4/spreadsheets/$sheetId/values".toHttpUrl().newBuilder()
            .addPathSegment("${firstTab}!A1:H25")
            .build()
            .toString()
        val valuesObj = JSONObject(executeGet(rangeUrl, accessToken))
        val rows = valuesObj.optJSONArray("values")
        if (rows == null || rows.length() == 0) {
            return@withContext "Google Sheet \"$title\" (tab $firstTab) currently has no rows."
        }
        val formattedRows = mutableListOf<String>()
        for (r in 0 until minOf(rows.length(), 15)) {
            val row = rows.optJSONArray(r) ?: continue
            val cells = (0 until row.length()).map { c -> row.optString(c) }
            formattedRows += "Row ${r + 1}: " + cells.joinToString(" | ")
        }
        "Google Sheet \"$title\" (tab: $firstTab):\n" + formattedRows.joinToString("\n")
    }

    suspend fun appendGoogleSheetRow(
        accessToken: String,
        query: String,
        cells: List<String>,
    ): String = withContext(Dispatchers.IO) {
        val sheets = fetchDriveFileObjects(
            accessToken = accessToken,
            query = query,
            mimeTypeFilter = "application/vnd.google-apps.spreadsheet",
            maxResults = 3,
        )
        if (sheets.isEmpty()) return@withContext "No matching Google Sheets found in your Drive to update."
        val target = sheets.first()
        val sheetId = target.optString("id")
        val title = target.optString("name", "Spreadsheet")
        val meta = JSONObject(
            executeGet("https://sheets.googleapis.com/v4/spreadsheets/$sheetId?fields=sheets.properties.title", accessToken),
        )
        val firstTab = meta.optJSONArray("sheets")
            ?.optJSONObject(0)
            ?.optJSONObject("properties")
            ?.optString("title")
            .orEmpty()
            .ifBlank { "Sheet1" }
        val appendUrl = "https://sheets.googleapis.com/v4/spreadsheets/$sheetId/values".toHttpUrl().newBuilder()
            .addPathSegment("${firstTab}!A:Z:append")
            .addQueryParameter("valueInputOption", "USER_ENTERED")
            .build()
            .toString()
        val rowArr = JSONArray(cells.ifEmpty { listOf(query) })
        val payload = JSONObject()
            .put("values", JSONArray().put(rowArr))
            .toString()
        executePost(appendUrl, accessToken, payload)
        "Appended row [${cells.joinToString(" | ")}] to Google Sheet \"$title\" ($firstTab)."
    }
    // endregion

    // region 6. GOOGLE SLIDES
    suspend fun readTopGoogleSlides(
        accessToken: String,
        query: String,
    ): String = withContext(Dispatchers.IO) {
        val decks = fetchDriveFileObjects(
            accessToken = accessToken,
            query = query,
            mimeTypeFilter = "application/vnd.google-apps.presentation",
            maxResults = 3,
        )
        if (decks.isEmpty()) return@withContext "No matching Google Slides decks found in your Drive."
        val target = decks.first()
        val deckId = target.optString("id")
        val title = target.optString("name", "Presentation")
        val pres = JSONObject(
            executeGet("https://slides.googleapis.com/v1/presentations/$deckId", accessToken),
        )
        val slides = pres.optJSONArray("slides") ?: return@withContext "Google Slides \"$title\" has 0 slides."
        val lines = mutableListOf("Google Slides \"$title\" (${slides.length()} slides):")
        for (i in 0 until minOf(slides.length(), 10)) {
            val slide = slides.optJSONObject(i) ?: continue
            val slideText = extractSlideText(slide)
            lines += "Slide ${i + 1}: ${slideText.ifBlank { "(visual/media slide)" }.take(220)}"
        }
        lines.joinToString("\n")
    }

    private fun extractSlideText(slideObj: JSONObject): String {
        val elements = slideObj.optJSONArray("pageElements") ?: return ""
        val sb = StringBuilder()
        for (i in 0 until elements.length()) {
            val textElements = elements.optJSONObject(i)
                ?.optJSONObject("shape")
                ?.optJSONObject("text")
                ?.optJSONArray("textElements") ?: continue
            for (j in 0 until textElements.length()) {
                val content = textElements.optJSONObject(j)
                    ?.optJSONObject("textRun")
                    ?.optString("content")
                    .orEmpty()
                if (content.isNotBlank()) sb.append(content.replace('\n', ' '))
            }
        }
        return sb.toString().trim()
    }
    // endregion

    // region 7. GOOGLE FORMS
    suspend fun readTopGoogleForm(
        accessToken: String,
        query: String,
    ): String = withContext(Dispatchers.IO) {
        val forms = fetchDriveFileObjects(
            accessToken = accessToken,
            query = query,
            mimeTypeFilter = "application/vnd.google-apps.form",
            maxResults = 3,
        )
        if (forms.isEmpty()) return@withContext "No matching Google Forms found in your Drive."
        val target = forms.first()
        val formId = target.optString("id")
        val title = target.optString("name", "Form")
        val formObj = JSONObject(
            executeGet("https://forms.googleapis.com/v1/forms/$formId", accessToken),
        )
        val responsesObj = runCatching {
            JSONObject(executeGet("https://forms.googleapis.com/v1/forms/$formId/responses", accessToken))
        }.getOrNull()
        val responseCount = responsesObj?.optJSONArray("responses")?.length() ?: 0
        val items = formObj.optJSONArray("items")
        val questions = mutableListOf<String>()
        if (items != null) {
            for (i in 0 until minOf(items.length(), 10)) {
                val qTitle = items.optJSONObject(i)?.optString("title").orEmpty().trim()
                if (qTitle.isNotBlank()) questions += "- $qTitle"
            }
        }
        buildString {
            appendLine("Google Form: \"$title\" ($responseCount total responses)")
            if (questions.isNotEmpty()) {
                appendLine("Questions:")
                questions.forEach { appendLine(it) }
            }
        }.trim()
    }
    // endregion

    // region 8. GOOGLE CHAT
    suspend fun listGoogleChatSpaces(accessToken: String): String = withContext(Dispatchers.IO) {
        val root = JSONObject(executeGet("https://chat.googleapis.com/v1/spaces?pageSize=10", accessToken))
        val spaces = root.optJSONArray("spaces") ?: return@withContext "No Google Chat spaces found."
        if (spaces.length() == 0) return@withContext "No Google Chat spaces found."
        val lines = mutableListOf("Google Chat spaces:")
        for (i in 0 until minOf(spaces.length(), 8)) {
            val sp = spaces.optJSONObject(i) ?: continue
            val name = sp.optString("displayName").ifBlank { sp.optString("name") }
            val type = sp.optString("spaceType", "SPACE")
            lines += "${i + 1}. $name [$type]"
        }
        lines.joinToString("\n")
    }

    suspend fun postGoogleChatMessage(
        accessToken: String,
        spaceHint: String,
        messageText: String,
    ): String = withContext(Dispatchers.IO) {
        val root = JSONObject(executeGet("https://chat.googleapis.com/v1/spaces?pageSize=15", accessToken))
        val spaces = root.optJSONArray("spaces")
            ?: throw IOException("No Google Chat spaces found.")
        var targetName = ""
        var targetDisplay = ""
        val hintLower = spaceHint.lowercase(Locale.US)
        for (i in 0 until spaces.length()) {
            val sp = spaces.optJSONObject(i) ?: continue
            val resName = sp.optString("name")
            val display = sp.optString("displayName").ifBlank { resName }
            if (hintLower.isNotBlank() && hintLower.contains(display.lowercase(Locale.US))) {
                targetName = resName
                targetDisplay = display
                break
            }
            if (targetName.isBlank()) {
                targetName = resName
                targetDisplay = display
            }
        }
        if (targetName.isBlank()) throw IOException("No writable Google Chat space found.")
        val payload = JSONObject().put("text", messageText.trim()).toString()
        executePost("https://chat.googleapis.com/v1/$targetName/messages", accessToken, payload)
        "Posted message to Google Chat space \"$targetDisplay\"."
    }
    // endregion

    // region 9. GOOGLE CONTACTS
    suspend fun searchGoogleContacts(
        accessToken: String,
        query: String,
    ): String = withContext(Dispatchers.IO) {
        val personFields = "names,emailAddresses,phoneNumbers"
        val cleanQuery = extractContactSearchTerms(query)
        val url = if (cleanQuery.isNotBlank()) {
            "https://people.googleapis.com/v1/people:searchContacts".toHttpUrl().newBuilder()
                .addQueryParameter("query", cleanQuery)
                .addQueryParameter("readMask", personFields)
                .addQueryParameter("pageSize", "10")
                .build()
                .toString()
        } else {
            "https://people.googleapis.com/v1/people/me/connections".toHttpUrl().newBuilder()
                .addQueryParameter("personFields", personFields)
                .addQueryParameter("pageSize", "10")
                .build()
                .toString()
        }
        val root = JSONObject(executeGet(url, accessToken))
        val people = if (cleanQuery.isNotBlank()) {
            val results = root.optJSONArray("results") ?: JSONArray()
            (0 until results.length()).mapNotNull { results.optJSONObject(it)?.optJSONObject("person") }
        } else {
            val conns = root.optJSONArray("connections") ?: JSONArray()
            (0 until conns.length()).mapNotNull { conns.optJSONObject(it) }
        }
        if (people.isEmpty()) return@withContext "No matching Google Contacts found."
        val lines = people.take(8).mapIndexed { idx, p ->
            val name = p.optJSONArray("names")?.optJSONObject(0)?.optString("displayName").orEmpty().ifBlank { "Unnamed" }
            val email = p.optJSONArray("emailAddresses")?.optJSONObject(0)?.optString("value").orEmpty()
            val phone = p.optJSONArray("phoneNumbers")?.optJSONObject(0)?.optString("value").orEmpty()
            val details = listOfNotNull(
                email.takeIf { it.isNotBlank() }?.let { "email: $it" },
                phone.takeIf { it.isNotBlank() }?.let { "phone: $it" },
            ).joinToString(", ")
            "${idx + 1}. $name${if (details.isNotBlank()) " ($details)" else ""}"
        }
        "Google Contacts:\n" + lines.joinToString("\n")
    }
    // endregion

    // region HTTP Helpers & Parsing
    private fun executeGet(url: String, accessToken: String): String {
        val req = Request.Builder()
            .url(url)
            .addHeader("Authorization", "Bearer $accessToken")
            .get()
            .build()
        httpClient.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw WorkspaceHttpException(resp.code, parseGoogleApiError(resp.code, body))
            }
            return body
        }
    }

    private fun executePost(url: String, accessToken: String, jsonBody: String): String {
        val req = Request.Builder()
            .url(url)
            .addHeader("Authorization", "Bearer $accessToken")
            .post(jsonBody.toRequestBody(JSON_MEDIA))
            .build()
        httpClient.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw WorkspaceHttpException(resp.code, parseGoogleApiError(resp.code, body))
            }
            return body
        }
    }

    private fun executePatch(url: String, accessToken: String, jsonBody: String): String {
        val req = Request.Builder()
            .url(url)
            .addHeader("Authorization", "Bearer $accessToken")
            .patch(jsonBody.toRequestBody(JSON_MEDIA))
            .build()
        httpClient.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw WorkspaceHttpException(resp.code, parseGoogleApiError(resp.code, body))
            }
            return body
        }
    }

    private fun executeDelete(url: String, accessToken: String) {
        val req = Request.Builder()
            .url(url)
            .addHeader("Authorization", "Bearer $accessToken")
            .delete()
            .build()
        httpClient.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw WorkspaceHttpException(resp.code, parseGoogleApiError(resp.code, body))
            }
        }
    }

    internal fun parseGoogleApiError(statusCode: Int, rawBody: String): String {
        val apiMsg = runCatching {
            JSONObject(rawBody).optJSONObject("error")?.optString("message").orEmpty()
        }.getOrDefault("")
        return when (statusCode) {
            401 -> "Google OAuth session expired (401). Refreshing access."
            403 -> apiMsg.ifBlank { "Google Workspace permission denied (403). Please reconnect this connector." }
            404 -> apiMsg.ifBlank { "Requested Google Workspace item was not found (404)." }
            else -> apiMsg.ifBlank { "Google API returned HTTP $statusCode" }
        }
    }

    private fun findHeader(headers: JSONArray?, name: String): String {
        if (headers == null) return ""
        for (i in 0 until headers.length()) {
            val h = headers.optJSONObject(i) ?: continue
            if (h.optString("name").equals(name, ignoreCase = true)) {
                return h.optString("value").trim()
            }
        }
        return ""
    }

    private fun isoNowUtc(): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
        fmt.timeZone = TimeZone.getTimeZone("UTC")
        return fmt.format(Date())
    }

    private fun friendlyMimeLabel(mime: String): String = when (mime) {
        "application/vnd.google-apps.document" -> "Doc"
        "application/vnd.google-apps.spreadsheet" -> "Sheet"
        "application/vnd.google-apps.presentation" -> "Slides"
        "application/vnd.google-apps.form" -> "Form"
        "application/vnd.google-apps.folder" -> "Folder"
        "application/pdf" -> "PDF"
        else -> mime.substringAfterLast('.').substringAfterLast('/').ifBlank { "File" }
    }

    internal fun extractGmailSearchTerms(query: String): String {
        val lower = query.lowercase(Locale.US)
        if (lower.contains("unread")) return "is:unread"
        val cleaned = query
            .replace(Regex("""(?i)\b(?:check|show|read|search|find|summarize|my|latest|recent|in|on|from|gmail|emails?|e-mails?|inbox)\b"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
        return cleaned
    }

    internal fun extractCalendarSearchTerms(query: String): String {
        val lower = query.lowercase(Locale.US)
        if (lower.contains("today") || lower.contains("upcoming") || lower.contains("schedule") || lower.contains("agenda")) {
            return ""
        }
        return query
            .replace(Regex("""(?i)\b(?:check|show|what'?s|on|my|google|calendar|events?|meetings?|upcoming)\b"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    internal fun extractWorkspaceFilenameHint(query: String): String = query
        .replace(
            Regex("""(?i)\b(?:check|show|read|open|find|search|summarize|list|my|latest|recent|the|in|on|from|google|drive|docs?|documents?|sheets?|spreadsheets?|slides?|presentations?|forms?|files?)\b"""),
            " ",
        )
        .replace(Regex("""\s+"""), " ")
        .trim()

    internal fun extractContactSearchTerms(query: String): String = query
        .replace(
            Regex("""(?i)\b(?:find|search|check|get|what\s+is|who\s+is|in|on|from|my|google|contacts?|email|address|phone|number|of|for|'s)\b"""),
            " ",
        )
        .replace(Regex("""\s+"""), " ")
        .trim()
    // endregion
}
