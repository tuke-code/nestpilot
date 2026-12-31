// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
package org.nestbox.app

import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestName
import org.junit.runner.RunWith
import org.nestbox.app.pilot.ChatMessage
import org.nestbox.app.pilot.ChatRole
import org.nestbox.app.pilot.LocalChat
import org.nestbox.app.pilot.LocalInferenceSettings
import org.nestbox.app.pilot.LocalModel
import org.nestbox.app.pilot.LocalModelCatalog
import org.nestbox.app.pilot.LocalModelStatus
import org.nestbox.app.pilot.VirtualPhone
import org.nestbox.app.pilot.parseTopActivity
import java.io.File
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Manual device check for the phone tool loop. Starts the installed target
 * phone if needed and drives it either directly or through an installed local
 * model. It is skipped unless the named target phone and model files exist.
 * It is slow and changes the guest UI.
 */
@RunWith(AndroidJUnit4::class)
class PhoneAgentE2ETest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext
    private val containerId = "android-13-nestbox"
    private val log = StringBuilder()
    private val progress = Collections.synchronizedList(mutableListOf<String>())

    @get:Rule
    val testName = TestName()

    @Before
    fun setUp() {
        assumeTrue("Target virtual phone is not installed", Vm.isInstalled(app, containerId))
        ensureTargetVmRuns()
    }

    @After
    fun tearDown() {
        File(app.cacheDir, "phone-e2e-${testName.methodName}.txt").writeText(
            buildString {
                append("progress=").append(progress.toList()).append('\n')
                append(log)
            },
        )
    }

    @Test(timeout = 120_000)
    fun directOps() {
        val phone = VirtualPhone(app, containerId)
        val open = JSONObject(phone.openApp("设置"))
        log.append("open=").append(open).append('\n')
        assertTrue("open settings: $open", open.optBoolean("ok"))
        awaitForeground("com.android.settings")

        val screen = JSONObject(phone.readScreen())
        log.append("screen=").append(screen).append('\n')
        assertTrue("read screen: $screen", screen.optBoolean("ok"))
        assertEquals("com.android.settings", screen.optString("app"))
        assertTrue(screen.optJSONArray("elements")!!.length() > 0)

        val networkTap = JSONObject(phone.tapText("Network & internet"))
        log.append("tap_network=").append(networkTap).append('\n')
        assertTrue("tap Network & internet: $networkTap", networkTap.optBoolean("ok"))
        Thread.sleep(600)
        val networkScreen = JSONObject(phone.readScreen())
        log.append("network_screen=").append(networkScreen).append('\n')
        assertTrue("network screen: $networkScreen", networkScreen.optBoolean("ok"))
        assertEquals("com.android.settings", networkScreen.optString("app"))
        val swipe = JSONObject(phone.swipe("up"))
        log.append("swipe=").append(swipe).append('\n')
        assertTrue("swipe: $swipe", swipe.optBoolean("ok"))
        val back = JSONObject(phone.press("back"))
        log.append("back=").append(back).append('\n')
        assertTrue("back: $back", back.optBoolean("ok"))

        val rawTapMatch = Regex("\"Apps\" @\\((\\d+),(\\d+)\\)")
            .find(screen.optJSONArray("elements")!!.let { arr ->
                (0 until arr.length()).joinToString("\n") { arr.getString(it) }
            })
        if (rawTapMatch != null) {
            val rawTap = JSONObject(
                phone.tap(rawTapMatch.groupValues[1].toInt(), rawTapMatch.groupValues[2].toInt()),
            )
            log.append("raw_tap=").append(rawTap).append('\n')
            assertTrue("raw tap: $rawTap", rawTap.optBoolean("ok"))
            val rawBack = JSONObject(phone.press("back"))
            log.append("raw_back=").append(rawBack).append('\n')
            assertTrue("raw back: $rawBack", rawBack.optBoolean("ok"))
        } else {
            log.append("raw_tap=SKIPPED (Apps label not found in screen elements)\n")
        }

        val reopenForSearch = JSONObject(phone.openApp("设置"))
        log.append("reopen_for_search=").append(reopenForSearch).append('\n')
        assertTrue("reopen for search: $reopenForSearch", reopenForSearch.optBoolean("ok"))
        val searchTap = JSONObject(phone.tapText("Search settings"))
        log.append("search_tap=").append(searchTap).append('\n')
        assertTrue("tap Search settings: $searchTap", searchTap.optBoolean("ok"))
        Thread.sleep(600)
        val preInput = JSONObject(phone.readScreen())
        log.append("pre_input_screen=").append(preInput).append('\n')
        val input = JSONObject(phone.inputText("Wi-Fi"))
        log.append("input=").append(input).append('\n')
        assertTrue("input text: $input", input.optBoolean("ok"))
        Thread.sleep(600)
        val postInput = JSONObject(phone.readScreen())
        log.append("post_input_screen=").append(postInput).append('\n')

        val home = JSONObject(phone.press("home"))
        log.append("home=").append(home).append('\n')
        assertTrue("home: $home", home.optBoolean("ok"))
        assertNotEquals("com.android.settings", foregroundPackage())

        val reopened = JSONObject(phone.openApp("com.android.settings"))
        log.append("reopened=").append(reopened).append('\n')
        assertTrue("reopen settings by package: $reopened", reopened.optBoolean("ok"))
        awaitForeground("com.android.settings")
    }

    @Test(timeout = 120_000)
    fun unicodeInputWorksInFocusedField() {
        val phone = VirtualPhone(app, containerId)
        val open = JSONObject(phone.openApp("设置"))
        log.append("open=").append(open).append('\n')
        assertTrue("open settings: $open", open.optBoolean("ok"))
        val search = JSONObject(phone.tapText("Search settings"))
        log.append("search=").append(search).append('\n')
        assertTrue("open settings search: $search", search.optBoolean("ok"))
        Thread.sleep(700)
        val before = JSONObject(phone.readScreen())
        log.append("before=").append(before).append('\n')
        val text = "中文测试"
        val result = JSONObject(phone.inputText(text))
        log.append("input_text=").append(result).append('\n')
        Thread.sleep(800)
        val after = JSONObject(phone.readScreen())
        log.append("after=").append(after).append('\n')
        assertTrue("unicode input: $result", result.optBoolean("ok"))
        assertTrue(
            "field did not contain $text after paste: $after",
            after.optJSONArray("elements")?.toString()?.contains(text) == true,
        )

        val replacement = "替换测试"
        val replaced = JSONObject(phone.inputText(replacement))
        log.append("input_text_replace=").append(replaced).append('\n')
        Thread.sleep(800)
        val afterReplace = JSONObject(phone.readScreen())
        log.append("after_replace=").append(afterReplace).append('\n')
        assertTrue("replace unicode input: $replaced", replaced.optBoolean("ok"))
        assertTrue(
            "input field did not contain $replacement after replace: $afterReplace",
            fieldElementContains(afterReplace, replacement),
        )
        assertTrue(
            "old field text $text remained after replace: $afterReplace",
            !fieldElementContains(afterReplace, text),
        )

        val ascii = "abc 123"
        val asciiReplaced = JSONObject(phone.inputText(ascii))
        log.append("input_text_ascii_replace=").append(asciiReplaced).append('\n')
        Thread.sleep(600)
        val afterAscii = JSONObject(phone.readScreen())
        log.append("after_ascii_replace=").append(afterAscii).append('\n')
        assertTrue("replace ASCII input: $asciiReplaced", asciiReplaced.optBoolean("ok"))
        assertTrue(
            "input field did not contain $ascii after ASCII replace: $afterAscii",
            fieldElementContains(afterAscii, ascii),
        )
        assertTrue(
            "previous field text remained after ASCII replace: $afterAscii",
            !fieldElementContains(afterAscii, replacement),
        )
    }

    @Test(timeout = 360_000)
    fun qwenOpensSettings() {
        modelOpensSettings("qwen2.5-1.5b-instruct")
    }

    @Test(timeout = 480_000)
    fun gemmaOpensSettings() {
        modelOpensSettings("gemma-4-e4b-it")
    }

    private fun modelOpensSettings(modelId: String) {
        val source = LocalModelCatalog.models.first { it.id == modelId }
        val file = File(app.filesDir, "models/${source.fileName}")
        assumeTrue("Model $modelId is not installed and complete", file.isFile && file.length() == source.sizeBytes)
        val phone = VirtualPhone(app, containerId)
        val home = JSONObject(phone.press("home"))
        log.append("home=").append(home).append('\n')
        Thread.sleep(800)
        val before = foregroundPackage()
        log.append("before=").append(before).append('\n')
        assertNotEquals("com.android.settings", before)

        val model = LocalModel(source, LocalModelStatus.INSTALLED)
        val history = listOf(ChatMessage(id = 1, role = ChatRole.USER, text = "帮我打开设置"))
        val started = SystemClock.elapsedRealtime()
        val reply = runBlocking {
            LocalChat.complete(
                context = app,
                model = model,
                history = history,
                settings = LocalInferenceSettings(),
                phoneTarget = containerId,
                onProgress = { progress += it },
            )
        }
        val elapsed = SystemClock.elapsedRealtime() - started
        log.append("model=").append(modelId).append('\n')
        log.append("elapsed_ms=").append(elapsed).append('\n')
        log.append("backend=").append(reply.backend?.label).append('\n')
        log.append("output_tokens=").append(reply.outputTokens).append('\n')
        log.append("reply=").append(reply.text).append('\n')
        Thread.sleep(800)
        val after = foregroundPackage()
        log.append("after=").append(after).append('\n')
        try {
            val screen = JSONObject(phone.readScreen())
            log.append("after_screen=").append(screen).append('\n')
        } catch (t: Throwable) {
            log.append("after_screen_error=").append(t).append('\n')
        }
        assertEquals(
            "Model reply: ${reply.text}; progress: ${progress.toList()}",
            "com.android.settings",
            after,
        )
    }

    private fun ensureTargetVmRuns() {
        val ready = CountDownLatch(1)
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            VmClient.withService(app, 10_000) { ready.countDown() }
        }
        assertTrue(ready.await(15, TimeUnit.SECONDS))
        VmClient.refresh(containerId)
        if (VmClient.statusOf(containerId).state == VmState.STOPPED) {
            VmClient.start(containerId)
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(180)
            while (System.nanoTime() < deadline && VmClient.statusOf(containerId).state != VmState.RUNNING) {
                Thread.sleep(250)
                VmClient.refresh(containerId)
            }
            assertTrue(
                "VM did not run: ${VmClient.slots.value}",
                VmClient.statusOf(containerId).state == VmState.RUNNING,
            )
        }
        Thread.sleep(2_000)
    }

    private fun foregroundPackage(): String? {
        val result = GuestShell.run(
            app,
            listOf(
                "/system/bin/sh",
                "-c",
                "dumpsys activity activities | grep -m1 topResumedActivity",
            ),
            15,
            containerId,
        )
        return parseTopActivity(result.output)?.packageName
    }

    private fun awaitForeground(expected: String) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(6)
        var latest: String? = null
        while (System.nanoTime() < deadline) {
            latest = foregroundPackage()
            if (latest == expected) return
            Thread.sleep(300)
        }
        assertEquals(expected, latest)
    }

    private fun fieldElementContains(screen: JSONObject, value: String): Boolean {
        val elements = screen.optJSONArray("elements") ?: return false
        return (0 until elements.length()).any {
            val line = elements.optString(it)
            line.contains("[输入框]") && line.contains(value)
        }
    }
}
