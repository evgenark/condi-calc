package io.github.evgenark.condicalc.data

import com.google.gson.Gson
import com.google.gson.GsonBuilder

object BackupJson {

    private val gson: Gson = GsonBuilder()
        .setPrettyPrinting()
        .create()

    /**
     * Преобразует резервную копию в JSON.
     */
    fun encode(data: BackupData): String {
        return gson.toJson(data)
    }

    /**
     * Читает JSON и проверяет его содержимое.
     */
    fun decode(json: String): BackupData {
        require(json.isNotBlank()) {
            "Файл резервной копии пуст"
        }

        val data = gson.fromJson(json, BackupData::class.java)
            ?: throw IllegalArgumentException(
                "Не удалось прочитать файл резервной копии"
            )

        BackupValidator.validate(data)

        return data
    }
}
