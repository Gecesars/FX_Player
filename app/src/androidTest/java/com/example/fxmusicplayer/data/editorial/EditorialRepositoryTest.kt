package com.example.fxmusicplayer.data.editorial

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.fxmusicplayer.model.EditorialTrackDescriptor
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EditorialRepositoryTest {
    private lateinit var database: EditorialDatabase
    private lateinit var repository: EditorialRepository

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        database = Room.inMemoryDatabaseBuilder(context, EditorialDatabase::class.java).build()
        repository = EditorialRepository(context, database.editorialDao())
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun bundledTrackIsImportedOnceAndObservedOffline() = runBlocking {
        val descriptor = EditorialTrackDescriptor(
            trackKey = "test-engenheiros",
            title = "Surfando Karmas e DNA",
            artist = "Engenheiros do Hawaii",
            album = "Surfando Karmas & DNA",
            displayName = "01 Surfando Karmas e Dna__android_14AQYPnz.m4a",
            contentUri = "",
            durationMs = 200_000L,
            sizeBytes = 4_000_000L,
        )

        assertFalse(repository.ensureLocal(descriptor))
        val stored = database.editorialDao().get(descriptor.trackKey)
        assertEquals(EditorialStatus.READY.name, stored?.track?.status)
        assertEquals(EditorialRepository.PROVIDER_BUNDLED, stored?.track?.provider)
        assertEquals("Public domain", stored?.image?.licenseName)
        assertNotNull(stored?.image?.localPath?.takeIf { it.startsWith("asset://") })

        val observed = repository.observe(descriptor.trackKey).first()
        assertEquals(EditorialStatus.READY.name, observed?.status)
        assertEquals(stored?.track?.text, observed?.text)
        assertFalse(repository.ensureLocal(descriptor))
    }
}
