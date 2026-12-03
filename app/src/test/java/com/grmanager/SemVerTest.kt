package com.grmanager

import com.grmanager.update.GitHubUpdater
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SemVerTest {

    @Test
    fun comparesSemVerCorrectly() {
        assertTrue(GitHubUpdater.isNewerVersion("v1.10.0", "1.2.0"))
        assertTrue(GitHubUpdater.isNewerVersion("1.3.0", "1.2.0"))
        assertTrue(GitHubUpdater.isNewerVersion("2.0.0", "1.9.9"))

        assertFalse(GitHubUpdater.isNewerVersion("v1.2.0", "1.2.0"))
        assertFalse(GitHubUpdater.isNewerVersion("1.1.9", "1.2.0"))
        assertFalse(GitHubUpdater.isNewerVersion("invalid", "1.2.0"))
    }
}
