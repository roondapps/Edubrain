package com.edubrain.mobile.domain

object ProjectInputValidator {
    const val MAX_TITLE_LENGTH = 100

    /** Mengembalikan pesan kesalahan, atau null jika input valid. */
    fun validate(title: String, description: String): String? = when {
        title.isBlank() -> "Judul tidak boleh kosong."
        title.trim().length > MAX_TITLE_LENGTH -> "Judul maksimal $MAX_TITLE_LENGTH karakter."
        description.isBlank() -> "Deskripsi tidak boleh kosong."
        else -> null
    }
}
