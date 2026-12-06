package com.repostzap.core.data.datastore

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.google.common.truth.Truth.assertThat
import com.repostzap.core.data.local.datastore.QuotaPreferencesDataSource
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Test

class QuotaPreferencesDataSourceTest {

    private fun newSource(dir: File, scope: CoroutineScope): QuotaPreferencesDataSource {
        val store = PreferenceDataStoreFactory.create(scope = scope) { File(dir, "quota.preferences_pb") }
        return QuotaPreferencesDataSource(store)
    }

    @Test
    fun referralCode_isGeneratedOnFirstReadAndStaysStable() = runBlocking {
        val dir = File.createTempFile("quota", "dir").apply { delete(); mkdirs() }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val source = newSource(dir, scope)
            val first = source.ledgerFlow.first().referralCode
            val second = source.ledgerFlow.first().referralCode

            assertThat(first).isNotEmpty()
            assertThat(first).isNotEqualTo("ZAP-0000")
            assertThat(first).startsWith("ZAP-")
            assertThat(second).isEqualTo(first)
        } finally {
            scope.cancel()
            dir.deleteRecursively()
        }
    }
}
