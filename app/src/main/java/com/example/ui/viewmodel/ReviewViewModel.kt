package com.example.ui.viewmodel

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.local.ChapterReviewEntity
import com.example.data.repository.ExamRepository
import com.example.data.review.ChapterCatalog
import com.example.data.review.ChapterReviewJsonParser
import com.example.data.review.SyllabusChapter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ChapterReviewDisplayItem(
    val chapter: SyllabusChapter,
    val review: ChapterReviewEntity?,
    val weakTopics: List<String>,
    val reviseTopics: List<String>,
    val weakTopicsLower: List<String> = emptyList()
) {
    val hasUploadedJson: Boolean get() = review != null
}

enum class ReviewFilter(val label: String) {
    ALL("All"),
    CLASS_11("11th"),
    CLASS_12("12th"),
    UPLOADED("Saved")
}

data class ReviewUiState(
    val searchQuery: String = "",
    val selectedFilter: ReviewFilter = ReviewFilter.ALL,
    val items: List<ChapterReviewDisplayItem> = emptyList(),
    val uploadedCount: Int = 0,
    val errorMessage: String? = null
)

class ReviewViewModel(
    private val examRepository: ExamRepository
) : ViewModel() {

    private val _searchQuery = MutableStateFlow("")
    private val _selectedFilter = MutableStateFlow(ReviewFilter.ALL)
    private val _errorMessage = MutableStateFlow<String?>(null)

    private val baseDisplayItems = combine(
        examRepository.chapterCatalogOverrides,
        examRepository.allChapterReviews.distinctUntilChanged()
    ) { overrides, savedList ->
        val savedById = savedList.associateBy { it.chapterId }
        val resolvedChapters = ChapterCatalog.resolveChapters(overrides)
        var uploadedCount = 0
        val items = resolvedChapters.map { ch ->
            val entity = savedById[ch.id]
            if (entity != null) uploadedCount++
            val weak = entity?.let { ChapterReviewJsonParser.decodeStringList(it.weakTopicsJson) }.orEmpty()
            val revise = entity?.let { ChapterReviewJsonParser.decodeStringList(it.reviseTopicsJson) }.orEmpty()
            ChapterReviewDisplayItem(
                chapter = ch,
                review = entity,
                weakTopics = weak,
                reviseTopics = revise,
                weakTopicsLower = weak.map { it.lowercase() }
            )
        }
        items to uploadedCount
    }.flowOn(Dispatchers.Default)

    val uiState: StateFlow<ReviewUiState> = combine(
        baseDisplayItems,
        _searchQuery,
        _selectedFilter,
        _errorMessage
    ) { (allDisplay, uploadedCount), query, filter, err ->
        val q = query.trim().lowercase()
        val hasQuery = q.isNotBlank()

        val filtered = if (!hasQuery && filter == ReviewFilter.ALL) {
            allDisplay
        } else {
            allDisplay.filter { item ->
                val matchesFilter = when (filter) {
                    ReviewFilter.ALL -> true
                    ReviewFilter.CLASS_11 -> item.chapter.classLevel == "11th"
                    ReviewFilter.CLASS_12 -> item.chapter.classLevel == "12th"
                    ReviewFilter.UPLOADED -> item.hasUploadedJson
                }
                if (!matchesFilter) return@filter false
                if (!hasQuery) return@filter true

                item.chapter.nameLower.contains(q) ||
                    item.chapter.subjectLower.contains(q) ||
                    item.chapter.classLevelLower.contains(q) ||
                    item.weakTopicsLower.any { it.contains(q) }
            }
        }

        ReviewUiState(
            searchQuery = query,
            selectedFilter = filter,
            items = filtered,
            uploadedCount = uploadedCount,
            errorMessage = err
        )
    }.flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(0L),
            initialValue = ReviewUiState()
        )

    fun onSearchQueryChanged(query: String) {
        _searchQuery.value = query
    }

    fun setFilter(filter: ReviewFilter) {
        _selectedFilter.value = filter
    }

    fun importChapterJson(chapter: SyllabusChapter, uri: Uri) {
        viewModelScope.launch {
            _errorMessage.value = null
            examRepository.readTextFromUri(uri)
                .onSuccess { rawJson ->
                    ChapterReviewJsonParser.parse(rawJson)
                        .onSuccess { parsed ->
                            val entity = ChapterReviewJsonParser.toEntity(chapter, parsed, rawJson)
                            examRepository.upsertChapterReview(entity)
                        }
                        .onFailure { err ->
                            _errorMessage.value = err.localizedMessage ?: "Invalid chapter JSON format."
                        }
                }
                .onFailure { err ->
                    _errorMessage.value = err.localizedMessage ?: "Failed to read selected JSON file."
                }
        }
    }

    fun addOrUpdateChapter(
        existingChapterId: String?,
        name: String,
        classLevel: String,
        subject: String,
        weakTopicsRaw: String? = null,
        reviseTopicsRaw: String? = null,
        practiceCountRaw: String? = null
    ) {
        val cleanName = name.trim()
        if (cleanName.isBlank()) {
            _errorMessage.value = "Chapter name cannot be empty."
            return
        }
        val cleanClass = classLevel.trim().ifBlank { "11th" }
        val cleanSubject = subject.trim().ifBlank { "Physics" }

        val parsedWeak = weakTopicsRaw?.let { raw ->
            raw.split(',', '\n')
                .map { it.trim() }
                .filter { it.isNotBlank() }
        }
        val parsedRevise = reviseTopicsRaw?.let { raw ->
            raw.split('\n', ';')
                .map { it.trim().removePrefix("•").trim() }
                .filter { it.isNotBlank() }
        }
        val parsedCount = practiceCountRaw?.trim()?.takeIf { it.isNotEmpty() }?.toIntOrNull()
            ?: if (practiceCountRaw != null && practiceCountRaw.isBlank()) 0 else null

        viewModelScope.launch {
            _errorMessage.value = null
            examRepository.addOrUpdateChapter(
                existingChapterId = existingChapterId,
                name = cleanName,
                classLevel = cleanClass,
                subject = cleanSubject,
                weakTopics = parsedWeak,
                reviseTopics = parsedRevise,
                practiceQuestionsCount = parsedCount
            )
        }
    }

    fun deleteChapter(chapterId: String) {
        viewModelScope.launch {
            _errorMessage.value = null
            examRepository.deleteChapter(chapterId)
        }
    }

    fun deleteChapterReview(chapterId: String) {
        viewModelScope.launch {
            examRepository.deleteChapterReview(chapterId)
        }
    }

    fun dismissError() {
        _errorMessage.update { null }
    }

    class Factory(
        private val examRepository: ExamRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return ReviewViewModel(examRepository) as T
        }
    }
}
