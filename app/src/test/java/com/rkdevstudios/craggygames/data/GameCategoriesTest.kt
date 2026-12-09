package com.rkdevstudios.craggygames.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GameCategoriesTest {

    // --- keyOf: the normalization contract ---------------------------------

    @Test
    fun `dot-io spellings collapse to one key`() {
        assertEquals(".io", GameCategories.keyOf(".IO"))
        assertEquals(".io", GameCategories.keyOf(".Io"))
        assertEquals(".io", GameCategories.keyOf(" .io "))
        assertEquals(".io", GameCategories.keyOf(".io"))
        // Same key => same category identity.
        assertEquals(GameCategories.keyOf(".IO"), GameCategories.keyOf(".io"))
    }

    @Test
    fun `case differences collapse for regular words`() {
        assertEquals(GameCategories.keyOf("Action"), GameCategories.keyOf("action"))
        assertEquals(GameCategories.keyOf("Action"), GameCategories.keyOf("ACTION"))
        assertEquals(GameCategories.keyOf("Action"), GameCategories.keyOf(" aCtIoN "))
        assertEquals("action", GameCategories.keyOf("ACTION"))
    }

    @Test
    fun `whitespace differences collapse`() {
        assertEquals(GameCategories.keyOf("Action"), GameCategories.keyOf(" Action "))
        assertEquals(GameCategories.keyOf("2 Player"), GameCategories.keyOf("  2   Player  "))
        assertEquals("2 player", GameCategories.keyOf("2\tPlayer"))
    }

    @Test
    fun `distinct categories keep distinct keys`() {
        val keys = listOf(".io", "Arcade", "Card", "Driving", "Word").map(GameCategories::keyOf)
        assertEquals(keys.size, keys.distinct().size)
    }

    // --- Synonym table -------------------------------------------------------

    @Test
    fun `puzzle and puzzles resolve to one key`() {
        assertEquals("puzzle", GameCategories.keyOf("Puzzle"))
        assertEquals("puzzle", GameCategories.keyOf("Puzzles"))
        assertEquals("puzzle", GameCategories.keyOf(" PUZZLES "))
        assertEquals(GameCategories.keyOf("Puzzle"), GameCategories.keyOf("Puzzles"))
    }

    @Test
    fun `synonyms apply after case and whitespace normalization`() {
        assertEquals(GameCategories.keyOf("Puzzle"), GameCategories.keyOf("  pUzZlEs  "))
        assertEquals("puzzle", GameCategories.keyOf("\tPuzzles\n"))
    }

    @Test
    fun `synonym does not swallow distinct categories`() {
        val keys = listOf("Puzzle", "Puzzles", "Action", "Arcade").map(GameCategories::keyOf)
        assertEquals(setOf("puzzle", "action", "arcade"), keys.toSet())
    }

    @Test
    fun `display name still first-seen even through a synonym`() {
        val c = GameCategories.Canonicalizer()
        // "Puzzles" seen first (i.e. GameMonetize normalized first):
        // group key is "puzzle", display stays "Puzzles".
        assertEquals("Puzzles", c.normalize("Puzzles")!!.display)
        assertEquals("puzzle", c.normalize("Puzzles")!!.key)
        assertEquals("Puzzles", c.normalize("Puzzle")!!.display)
        // Repository order normalizes CrazyGames first, so in practice the
        // curated "Puzzle" spelling labels the whole group.
    }

    @Test
    fun `blank categories normalize to null`() {
        assertNull(GameCategories.keyOf(""))
        assertNull(GameCategories.keyOf("   "))
        assertNull(GameCategories.keyOf("\t\n"))
    }

    // --- Canonicalizer: display names ---------------------------------------

    @Test
    fun `first-seen display name wins for the whole group`() {
        val c = GameCategories.Canonicalizer()
        assertEquals(".io", c.normalize(".io")!!.display)
        assertEquals(".io", c.normalize(".IO")!!.display) // display stays .io
        assertEquals(".io", c.normalize(" .Io ")!!.display)

        assertEquals("Action", c.normalize(" Action ")!!.display)
        assertEquals("Action", c.normalize("ACTION")!!.display)
    }

    @Test
    fun `canonicalizer exposes one entry per identity`() {
        val c = GameCategories.Canonicalizer()
        listOf(".IO", ".io", "Action", "  action ", "Puzzles").forEach { c.normalize(it) }
        val all = c.all
        // "Puzzles" resolves through the synonym table to the "puzzle" key.
        assertEquals(3, all.size)
        assertEquals(setOf(".io", "action", "puzzle"), all.map { it.key }.toSet())
    }

    @Test
    fun `canonicalizer returns null for blank input`() {
        val c = GameCategories.Canonicalizer()
        assertNull(c.normalize("  "))
        assertTrue(c.all.isEmpty())
    }

    // --- Repository-level: normalization reaches the merged catalog ----------

    @Test
    fun `bundled catalog carries canonical categories`() {
        val repository = GameRepository() // null sources: seeded from the bundled list only
        val categories = repository.categories

        // .io present, and the only chip for that identity is the lowercase one
        assertTrue(".io should be a category", categories.any { it == ".io" })
        assertFalse(
            ".IO must be normalized away",
            categories.any { GameCategories.keyOf(it) == ".io" && it != ".io" },
        )
        // No two chips share a normalized identity.
        val keys = categories.map { GameCategories.keyOf(it) }
        assertEquals(categories.size, keys.distinct().size)
    }

    @Test
    fun `byCategory matches case and whitespace insensitively`() {
        val repository = GameRepository()
        val expected = repository.byCategory(".io")
        assertTrue("expected .io games in the bundled catalog", expected.isNotEmpty())
        assertEquals(expected, repository.byCategory(".IO"))
        assertEquals(expected, repository.byCategory("  .Io  "))
        assertEquals(expected, repository.byCategory(".IO".uppercase()))
    }

    @Test
    fun `byCategory matches synonym groups`() {
        val repository = GameRepository()
        val expected = repository.byCategory("Puzzle")
        assertTrue("expected Puzzle games in the bundled catalog", expected.isNotEmpty())
        assertEquals(expected, repository.byCategory("Puzzles"))
        assertEquals(expected, repository.byCategory("  PUZZLES "))
    }

    @Test
    fun `bundled catalog shows one puzzle chip`() {
        val categories = GameRepository().categories
        assertEquals(1, categories.count { GameCategories.keyOf(it) == "puzzle" })
        assertEquals("Puzzle", categories.first { GameCategories.keyOf(it) == "puzzle" })
    }

    @Test
    fun `normalization touches categories only`() {
        val repository = GameRepository()
        for (game in repository.games) {
            // Titles, slugs, providers, URLs are untouched by category normalization.
            assertTrue(game.title.isNotBlank())
            assertTrue(game.provider == ProviderConfigs.CRAZYGAMES || game.provider == ProviderConfigs.GAMEMONETIZE)
        }
    }

    // --- Merger interplay ----------------------------------------------------

    @Test
    fun `merge still dedups by normalized title after category normalization`() {
        val cg = listOf(
            Game(title = "Blade Merge", slug = "blade-merge", thumbnailUrl = "https://x/1.jpg", gameUrl = "https://cg/1", category = ".io"),
        )
        val gm = listOf(
            Game(
                title = "blade   merge!", slug = "gamemonetize-42",
                thumbnailUrl = "https://y/2.jpg", gameUrl = "https://gm/2", category = ".IO",
                provider = "gamemonetize",
            ),
            Game(
                title = "Unique Game", slug = "gamemonetize-43",
                thumbnailUrl = "https://y/3.jpg", gameUrl = "https://gm/3", category = ".IO",
                provider = "gamemonetize",
            ),
        )
        val merged = CatalogMerger.merge(cg, gm)
        assertEquals(2, merged.games.size)
        assertEquals(1, merged.stats.deduplicatedCount)
        // CrazyGames entry wins the collision.
        assertEquals("blade-merge", merged.games.first { it.title == "Blade Merge" }.slug)
    }
}
