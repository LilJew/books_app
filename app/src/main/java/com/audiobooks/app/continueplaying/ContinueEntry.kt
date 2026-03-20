package com.audiobooks.app.continueplaying

/**
 * Запись «последнего воспроизведённого» для карточки «Продолжить».
 * trackId — идентификатор трека (у каталога обычно -chapterId).
 */
data class ContinueEntry(
    val trackId: Long,
    val title: String,
    val subtitle: String?,
    val type: Type,
    val catalogBookId: Long?,
) {
    enum class Type { LIBRARY, CATALOG }
}
