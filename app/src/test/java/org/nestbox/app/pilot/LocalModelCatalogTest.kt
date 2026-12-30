// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
package org.nestbox.app.pilot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalModelCatalogTest {
    @Test
    fun catalogEntriesHaveUniqueIdsAndFiles() {
        val models = LocalModelCatalog.models
        assertTrue(models.isNotEmpty())
        assertEquals(models.size, models.map { it.id }.toSet().size)
        assertEquals(models.size, models.map { it.fileName }.toSet().size)
        assertTrue(models.all { it.fileName.endsWith(".litertlm") && !it.fileName.contains('/') })
    }

    @Test
    fun sourceUrlsArePinnedToHttpsHuggingFaceRevisions() {
        for (model in LocalModelCatalog.models) {
            assertTrue(model.sourceUrl.startsWith("https://huggingface.co/"))
            assertTrue(model.downloadUrl.startsWith("https://huggingface.co/"))
            assertTrue(model.mirrorDownloadUrl.startsWith("https://hf-mirror.com/"))
            assertTrue(model.downloadUrl.contains("/resolve/${model.revision}/"))
            assertTrue(model.mirrorDownloadUrl.contains("/resolve/${model.revision}/"))
            assertEquals(40, model.revision.length)
            assertTrue(model.revision.all { it in "0123456789abcdef" })
        }
    }

    @Test
    fun digestsAndSizesArePinned() {
        for (model in LocalModelCatalog.models) {
            assertEquals(64, model.sha256.length)
            assertTrue(model.sha256.all { it in "0123456789abcdef" })
            assertTrue(model.sizeBytes > 1_000_000_000L)
            assertTrue(model.licenseId in setOf("Apache-2.0", "MIT"))
            assertTrue(model.capability.isNotBlank())
        }
    }

    @Test
    fun progressComesFromRealDownloadedBytes() {
        val source = LocalModelCatalog.models.first()
        val model = LocalModel(source, LocalModelStatus.DOWNLOADING, bytesDownloaded = source.sizeBytes / 4)
        assertEquals(0.25f, model.progress, 0.0001f)
        assertEquals(source.sizeBytes, LocalModel(source, LocalModelStatus.INSTALLED, source.sizeBytes).bytesDownloaded)
        assertNotEquals(LocalModelStatus.INSTALLED, LocalModel(source, LocalModelStatus.AVAILABLE).status)
    }

    @Test
    fun sizesMatchTheApproximatePublicLabels() {
        assertEquals("2.4 GB", formatModelSize(2_481_831_936L))
        assertEquals("3.4 GB", formatModelSize(3_486_040_064L))
        assertEquals("1.5 GB", formatModelSize(1_597_922_856L))
        assertEquals("1.8 GB", formatModelSize(1_833_451_520L))
    }
}
