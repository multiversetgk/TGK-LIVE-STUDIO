package com.tgk.studio.data.local

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TgkDatabaseIntegrationTest {

    private lateinit var database: TgkDatabase

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, TgkDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun upsertAndToggleStreamDestinationPersistsEncryptedRecord() = runTest {
        val dao = database.streamDestinationDao()
        val entity = StreamDestinationEntity(
            id = "yt-primary",
            accountLabel = "TGK Main Channel",
            platform = "YOUTUBE",
            ingestUrl = "rtmps://a.rtmps.youtube.com/live2/",
            encryptedStreamKey = "BASE64_AES_GCM_CIPHERTEXT",
            keystoreSecretAlias = "tgk_stream_key_yt-primary",
            isEnabled = true,
        )

        dao.upsert(entity)
        dao.updateEnabled("yt-primary", false)

        val rows = dao.observeAll().first()
        assertThat(rows).hasSize(1)
        assertThat(rows.first().isEnabled).isFalse()
        assertThat(rows.first().encryptedStreamKey).isEqualTo("BASE64_AES_GCM_CIPHERTEXT")
    }
}
