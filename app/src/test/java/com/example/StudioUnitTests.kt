package com.example

import com.example.data.firebase.TopicDuplicateChecker
import com.example.data.model.AiProviderType
import com.example.data.model.JobStatus
import com.example.data.model.LogSeverity
import com.example.data.model.LogType
import com.example.data.model.ProjectStatus
import com.example.data.model.StudioLanguage
import com.example.data.model.TopicHistoryEntry
import com.example.data.security.EncryptedVault
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StudioUnitTests {

    @Test
    fun duplicateTopicCheckerDetectsOverlapAndAllowsFreshIdeas() {
        val history = listOf(
            TopicHistoryEntry(
                id = "t1",
                topic = "How Quantum Computers Break RSA Encryption",
                topicNormalized = TopicDuplicateChecker.normalizeTopic("How Quantum Computers Break RSA Encryption")
            )
        )
        val exact = TopicDuplicateChecker.checkDuplicate("How quantum computers break RSA encryption!", history)
        assertTrue(exact.duplicateFound)
        assertTrue(exact.similarityScore >= 0.99)

        val nearDuplicate = TopicDuplicateChecker.checkDuplicate("Why Quantum Computers Break Classic RSA Encryption", history)
        assertTrue(nearDuplicate.duplicateFound)

        val fresh = TopicDuplicateChecker.checkDuplicate("Ancient Roman Concrete Self Healing Secret", history)
        assertFalse(fresh.duplicateFound)
    }

    @Test
    fun secretMaskingNeverExposesMiddleCharacters() {
        val raw = "gsk_super_secret_token_987654321"
        val masked = EncryptedVault.maskSecret(raw)
        assertFalse(masked.contains("super_secret"))
        assertTrue(masked.startsWith("gsk_"))
        assertTrue(masked.endsWith("4321"))

        val shortMasked = EncryptedVault.maskSecret("12345")
        assertEquals("••••••••", shortMasked)
    }

    @Test
    fun enumParsingFallsBackSafely() {
        assertEquals(AiProviderType.GEMINI, AiProviderType.fromRaw("UNKNOWN"))
        assertEquals(AiProviderType.GROQ, AiProviderType.backupFromRaw(null))
        assertEquals(StudioLanguage.ENGLISH, StudioLanguage.fromRaw("BAD"))
        assertEquals(ProjectStatus.DRAFT, ProjectStatus.fromRaw("NONE"))
        assertEquals(JobStatus.PENDING, JobStatus.fromRaw("NONE"))
        assertEquals(LogSeverity.INFO, LogSeverity.fromRaw("NONE"))
        assertEquals(LogType.GENERATION, LogType.fromRaw("NONE"))
    }
}
