package com.tabassum.assistant

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking

private val Context.tabassumDs by preferencesDataStore("tabassum_session")

class SessionStore(private val context: Context) {
    private val NAME = stringPreferencesKey("user_name")
    private val DIALECT = stringPreferencesKey("dialect")

    suspend fun name(): String = context.tabassumDs.data.first()[NAME] ?: ""
    fun nameBlocking(): String = runBlocking { name() }
    suspend fun setName(name: String) {
        context.tabassumDs.edit { it[NAME] = name }
    }

    suspend fun dialect(): Dialect =
        runCatching { Dialect.valueOf(context.tabassumDs.data.first()[DIALECT] ?: "CHATTI") }
            .getOrDefault(Dialect.CHATTI)

    val dialectFlow: Flow<Dialect> = context.tabassumDs.data.map { prefs ->
        runCatching { Dialect.valueOf(prefs[DIALECT] ?: "CHATTI") }.getOrDefault(Dialect.CHATTI)
    }

    suspend fun setDialect(dialect: Dialect) {
        context.tabassumDs.edit { it[DIALECT] = dialect.name }
    }
}
