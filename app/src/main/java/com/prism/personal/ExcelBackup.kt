package com.prism.personal

import android.content.Context
import android.net.Uri
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Writes a standards-compliant, macro-free XLSX workbook using inline strings.
 * The destination is selected by the user through Android's Storage Access Framework.
 */
internal object ExcelBackup {
    fun write(
        context: Context,
        destination: Uri,
        stories: List<NewsStory>,
        saved: List<NewsStory>,
        history: List<NewsStory>,
        topics: List<String>,
        viewed: Set<String>,
        selectedTopic: String
    ) {
        val storyHeaders = listOf(
            "Headline", "Summary", "Topic", "Publisher", "Published",
            "Published timestamp (ms)", "Article URL", "Publisher image URL", "Read status"
        )
        fun storyRows(entries: List<NewsStory>) = entries.map { story ->
            val id = story.category.trim().lowercase() + "|" + story.key
            listOf(
                story.title, story.teaser, story.category, story.publisher, story.published,
                story.publishedAt?.toString().orEmpty(), story.link, story.image.orEmpty(),
                if (id in viewed || story.key in viewed) "Viewed" else "Unread"
            )
        }

        val sheets = listOf(
            Sheet("All Stories", storyHeaders, storyRows(stories)),
            Sheet("Saved", storyHeaders, storyRows(saved)),
            Sheet("History", storyHeaders, storyRows(history)),
            Sheet("Topics", listOf("Topic", "Selected"), topics.map { listOf(it, if (it.equals(selectedTopic, true)) "Yes" else "No") }),
            Sheet("Read IDs", listOf("Category-aware story ID"), viewed.sorted().map { listOf(it) }),
            Sheet("App State", listOf("Setting", "Value"), listOf(
                listOf("Selected topic", selectedTopic),
                listOf("Stories in cache", stories.size.toString()),
                listOf("Saved stories", saved.size.toString()),
                listOf("History entries", history.size.toString()),
                listOf("Viewed story IDs", viewed.size.toString()),
                listOf("Backup format", "ECHO Excel backup v1")
            ))
        )

        val output = context.contentResolver.openOutputStream(destination, "w")
            ?: error("Couldn't open the selected backup destination.")
        ZipOutputStream(output, Charsets.UTF_8).use { zip ->
            val contentTypes = buildString {
                append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
                append("""<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""")
                append("""<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>""")
                append("""<Default Extension="xml" ContentType="application/xml"/>""")
                append("""<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>""")
                sheets.indices.forEach { i ->
                    append("""<Override PartName="/xl/worksheets/sheet${i + 1}.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>""")
                }
                append("</Types>")
            }
            put(zip, "[Content_Types].xml", contentTypes)
            put(zip, "_rels/.rels", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/></Relationships>""")

            val workbook = buildString {
                append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
                append("""<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets>""")
                sheets.forEachIndexed { index, sheet ->
                    append("""<sheet name="${xml(sheet.name)}" sheetId="${index + 1}" r:id="rId${index + 1}"/>""")
                }
                append("</sheets></workbook>")
            }
            put(zip, "xl/workbook.xml", workbook)

            val workbookRels = buildString {
                append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""")
                sheets.indices.forEach { index ->
                    append("""<Relationship Id="rId${index + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet${index + 1}.xml"/>""")
                }
                append("</Relationships>")
            }
            put(zip, "xl/_rels/workbook.xml.rels", workbookRels)
            sheets.forEachIndexed { index, sheet -> put(zip, "xl/worksheets/sheet${index + 1}.xml", sheetXml(sheet)) }
            zip.finish()
        }
    }

    private data class Sheet(val name: String, val headers: List<String>, val rows: List<List<String>>)

    private fun sheetXml(sheet: Sheet): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>""")
        val allRows = sequenceOf(sheet.headers) + sheet.rows.asSequence()
        allRows.forEachIndexed { rowIndex, values ->
            val rowNumber = rowIndex + 1
            append("""<row r="$rowNumber">""")
            values.forEachIndexed { columnIndex, value ->
                val ref = columnName(columnIndex + 1) + rowNumber
                append("""<c r="$ref" t="inlineStr"><is><t xml:space="preserve">${xml(value)}</t></is></c>""")
            }
            append("</row>")
        }
        append("</sheetData></worksheet>")
    }

    private fun columnName(index: Int): String {
        var value = index
        val result = StringBuilder()
        while (value > 0) {
            val remainder = (value - 1) % 26
            result.insert(0, ('A'.code + remainder).toChar())
            value = (value - 1) / 26
        }
        return result.toString()
    }

    private fun xml(value: String): String = buildString {
        value.forEach { ch ->
            when (ch.code) {
                38 -> append("&amp;")
                60 -> append("&lt;")
                62 -> append("&gt;")
                34 -> append("&quot;")
                39 -> append("&apos;")
                else -> if (ch == '\t' || ch == '\n' || ch == '\r' || ch.code >= 0x20) append(ch)
            }
        }
    }

    private fun put(zip: ZipOutputStream, path: String, content: String) {
        zip.putNextEntry(ZipEntry(path))
        zip.write(content.toByteArray(Charsets.UTF_8))
        zip.closeEntry()
    }
}
