package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.domain.model.StarterTemplates
import com.example.platform.local.GUEST_USER_ID
import com.example.platform.local.LocalProjectRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("PocketForge", appName)
  }

  @Test
  fun `local guest repository persists creates updates and migration candidates`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val repo1 = LocalProjectRepository(context)

    val starterRes = repo1.seedStarterIfEmpty(StarterTemplates.neonSpaceShooter(GUEST_USER_ID))
    assertTrue(starterRes.isSuccess)
    // Untouched auto-seeded starter should not be marked for duplicate migration
    assertTrue(repo1.getCustomProjectsForMigration().isEmpty())

    val custom = StarterTemplates.pixelPlatformer(GUEST_USER_ID).copy(title = "本地试玩游戏")
    val createdRes = repo1.createProject(custom)
    assertTrue(createdRes.isSuccess)
    val created = createdRes.getOrThrow()

    // Reload from disk via a second instance
    val repo2 = LocalProjectRepository(context)
    val loadedList = repo2.observeProjects(GUEST_USER_ID).first()
    assertEquals(2, loadedList.size)
    assertEquals("本地试玩游戏", loadedList.first().title)

    val migrationList = repo2.getCustomProjectsForMigration()
    assertEquals(1, migrationList.size)
    assertEquals(created.id, migrationList.first().id)

    repo2.removeMigratedProjects(setOf(created.id))
    assertEquals(1, repo2.observeProjects(GUEST_USER_ID).first().size)
  }
}
