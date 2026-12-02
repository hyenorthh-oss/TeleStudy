package com.telestudy.app.data.telegram

import com.telestudy.app.data.local.entity.LessonEntity
import org.drinkless.tdlib.TdApi

data class ParsedCourseContent(
    val lessons: List<LessonEntity>,
    val thumbnailFileIds: List<Int>
)

object ModuleParser {

    private val MODULE_PREFIX_REGEX = Regex(
        """^(?:\[?\s*(?:m[óo]dulo|module|mod|semana|week|unidade|unit|cap[íi]tulo|parte|bloco|etapa)\s*#?\d*[^a-zA-Z0-9]*.*|(?:#|//|==|--)\s*.+|\d{1,2}\s*[-.:)]\s+[A-ZÁÉÍÓÚÂÊÔÃÕÇ].+)$""",
        RegexOption.IGNORE_CASE
    )
    private val HASHTAG_MODULE_REGEX = Regex("""#(m[óo]dulo[_-]?\d+|mod[_-]?\d+|semana[_-]?\d+|parte[_-]?\d+)""", RegexOption.IGNORE_CASE)
    private val BRACKET_MODULE_REGEX = Regex("""^\[([^\]]{2,40})\]\s*(.*)$""")
    private val URL_REGEX = Regex("""https?://\S+""", RegexOption.IGNORE_CASE)

    fun parseMessagesToLessons(
        chatId: Long,
        rawMessages: List<TdApi.Message>,
        existingLessonsById: Map<Long, LessonEntity>
    ): ParsedCourseContent {
        if (rawMessages.isEmpty()) {
            return ParsedCourseContent(emptyList(), emptyList())
        }

        // GetChatHistory returns newest-first; sort chronologically so headers precede videos.
        val chronological = rawMessages.sortedBy { it.id }
        var currentModule = "Módulo 01"
        val lessons = ArrayList<LessonEntity>(chronological.size)
        val thumbIdsToDownload = LinkedHashSet<Int>()

        for (message in chronological) {
            when (val content = message.content) {
                is TdApi.MessageText -> {
                    val text = content.text?.text?.trim().orEmpty()
                    extractHeaderModule(text)?.let { header ->
                        currentModule = header
                    }
                }

                is TdApi.MessageVideo -> {
                    val video = content.video ?: continue
                    val file = video.video ?: continue
                    val caption = content.caption?.text?.trim().orEmpty()
                    val (resolvedModule, cleanedCaption) = resolveModuleFromCaption(caption, currentModule)
                    currentModule = resolvedModule

                    val existing = existingLessonsById[message.id]
                    val thumbFile = video.thumbnail?.file
                    val thumbLocalPath = thumbFile?.local?.takeIf {
                        it.isDownloadingCompleted && it.path.isNotBlank()
                    }?.path ?: existing?.thumbnailPath

                    val thumbFileId = thumbFile?.id ?: existing?.thumbnailFileId ?: 0
                    if (thumbLocalPath == null && thumbFileId != 0) {
                        thumbIdsToDownload.add(thumbFileId)
                    }

                    val title = deriveLessonTitle(
                        cleanedCaption = cleanedCaption,
                        fileName = video.fileName,
                        fallbackIndex = lessons.size + 1
                    )

                    lessons.add(
                        LessonEntity(
                            messageId = message.id,
                            chatId = chatId,
                            moduleName = existing?.moduleName ?: resolvedModule,
                            orderIndex = lessons.size,
                            title = title,
                            caption = caption,
                            durationSeconds = video.duration.toLong().coerceAtLeast(0L),
                            thumbnailPath = thumbLocalPath,
                            thumbnailFileId = thumbFileId,
                            fileId = file.id,
                            fileSize = file.expectedSize.takeIf { it > 0L } ?: file.size,
                            lastPositionMs = existing?.lastPositionMs ?: 0L,
                            isCompleted = existing?.isCompleted ?: false
                        )
                    )
                }

                is TdApi.MessageDocument -> {
                    val doc = content.document ?: continue
                    val mime = doc.mimeType.orEmpty()
                    if (!mime.startsWith("video/", ignoreCase = true)) continue
                    val file = doc.document ?: continue
                    val caption = content.caption?.text?.trim().orEmpty()
                    val (resolvedModule, cleanedCaption) = resolveModuleFromCaption(caption, currentModule)
                    currentModule = resolvedModule

                    val existing = existingLessonsById[message.id]
                    val thumbFile = doc.thumbnail?.file
                    val thumbLocalPath = thumbFile?.local?.takeIf {
                        it.isDownloadingCompleted && it.path.isNotBlank()
                    }?.path ?: existing?.thumbnailPath

                    val thumbFileId = thumbFile?.id ?: existing?.thumbnailFileId ?: 0
                    if (thumbLocalPath == null && thumbFileId != 0) {
                        thumbIdsToDownload.add(thumbFileId)
                    }

                    val title = deriveLessonTitle(
                        cleanedCaption = cleanedCaption,
                        fileName = doc.fileName,
                        fallbackIndex = lessons.size + 1
                    )

                    lessons.add(
                        LessonEntity(
                            messageId = message.id,
                            chatId = chatId,
                            moduleName = existing?.moduleName ?: resolvedModule,
                            orderIndex = lessons.size,
                            title = title,
                            caption = caption,
                            durationSeconds = existing?.durationSeconds ?: 0L,
                            thumbnailPath = thumbLocalPath,
                            thumbnailFileId = thumbFileId,
                            fileId = file.id,
                            fileSize = file.expectedSize.takeIf { it > 0L } ?: file.size,
                            lastPositionMs = existing?.lastPositionMs ?: 0L,
                            isCompleted = existing?.isCompleted ?: false
                        )
                    )
                }
            }
        }

        return ParsedCourseContent(
            lessons = lessons,
            thumbnailFileIds = thumbIdsToDownload.toList()
        )
    }

    private fun extractHeaderModule(rawText: String): String? {
        if (rawText.isBlank() || rawText.length > 90) return null
        if (URL_REGEX.containsMatchIn(rawText)) return null
        val firstLine = rawText.lineSequence().firstOrNull()?.trim().orEmpty()
        if (firstLine.isBlank() || firstLine.length > 75) return null

        val hashtagMatch = HASHTAG_MODULE_REGEX.find(firstLine)
        if (hashtagMatch != null) {
            return formatHashtagModule(hashtagMatch.groupValues[1])
        }

        if (MODULE_PREFIX_REGEX.matches(firstLine) || (!rawText.contains('\n') && firstLine.length <= 45)) {
            return firstLine
                .removePrefix("#")
                .removePrefix("//")
                .trim()
                .take(48)
                .ifBlank { null }
        }
        return null
    }

    private fun resolveModuleFromCaption(
        caption: String,
        currentModule: String
    ): Pair<String, String> {
        if (caption.isBlank()) return currentModule to ""

        val hashtagMatch = HASHTAG_MODULE_REGEX.find(caption)
        if (hashtagMatch != null) {
            val moduleName = formatHashtagModule(hashtagMatch.groupValues[1])
            val cleaned = caption.replace(hashtagMatch.value, "").trim()
            return moduleName to cleaned
        }

        val firstLine = caption.lineSequence().firstOrNull()?.trim().orEmpty()
        val bracketMatch = BRACKET_MODULE_REGEX.matchEntire(firstLine)
        if (bracketMatch != null) {
            val moduleName = bracketMatch.groupValues[1].trim()
            val restOfFirstLine = bracketMatch.groupValues[2].trim()
            val remainingLines = caption.lineSequence().drop(1).joinToString("\n").trim()
            val cleaned = listOf(restOfFirstLine, remainingLines)
                .filter { it.isNotBlank() }
                .joinToString("\n")
            return moduleName to cleaned
        }

        return currentModule to caption
    }

    private fun formatHashtagModule(rawTag: String): String {
        val cleaned = rawTag.replace('_', ' ').replace('-', ' ').trim()
        return cleaned.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
    }

    private fun deriveLessonTitle(
        cleanedCaption: String,
        fileName: String?,
        fallbackIndex: Int
    ): String {
        val firstLine = cleanedCaption
            .lineSequence()
            .map { it.trim() }
            .firstOrNull { it.isNotBlank() }
        if (!firstLine.isNullOrBlank()) {
            return firstLine.take(120)
        }
        val cleanFileName = fileName
            ?.substringBeforeLast('.')
            ?.replace('_', ' ')
            ?.trim()
        if (!cleanFileName.isNullOrBlank()) {
            return cleanFileName.take(120)
        }
        return "Aula ${fallbackIndex.toString().padStart(2, '0')}"
    }
}
