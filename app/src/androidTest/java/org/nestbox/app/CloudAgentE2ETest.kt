// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
package org.nestbox.app

import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestName
import org.junit.runner.RunWith
import org.nestbox.app.pilot.ChatMessage
import org.nestbox.app.pilot.ChatRole
import org.nestbox.app.pilot.CloudAgent
import org.nestbox.app.pilot.CloudEndpoint
import org.nestbox.app.pilot.CloudProvider
import org.nestbox.app.pilot.EndpointStatus
import org.nestbox.app.pilot.PhoneTaskReporter
import org.nestbox.app.pilot.PhoneTaskPauseGate
import org.nestbox.app.pilot.PhoneTaskUiState
import org.nestbox.app.pilot.VirtualPhone
import org.nestbox.app.pilot.VirtualMachinePower
import org.nestbox.app.pilot.VmPowerStartResult
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread

/**
 * Manual cloud-agent device check using a local, scripted OpenAI-compatible
 * HTTP server. No real provider key or network is involved. It boots the target
 * virtual phone and changes its foreground app (it opens Settings > Wi-Fi).
 */
@RunWith(AndroidJUnit4::class)
class CloudAgentE2ETest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext
    private val containerId = "android-13-nestbox"
    private val log = StringBuilder()
    private val progress = Collections.synchronizedList(mutableListOf<String>())

    @get:Rule
    val testName = TestName()

    @Before
    fun setUp() {
        assumeTrue("Target virtual phone is not installed", Vm.isInstalled(app, containerId))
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

    @After
    fun tearDown() {
        File(app.cacheDir, "cloud-agent-e2e-${testName.methodName}.txt").writeText(
            buildString {
                append("progress=").append(progress.toList()).append('\n')
                append(log)
            },
        )
    }

    @Test(timeout = 180_000)
    fun cloudAgentOpensWifiThroughMockOpenAi() {
        val server = ServerSocket(0, 5, InetAddress.getByName("127.0.0.1"))
        server.soTimeout = 45_000
        val requestBodies = Collections.synchronizedList(mutableListOf<String>())
        val serverErrors = Collections.synchronizedList(mutableListOf<String>())
        val responses = listOf(
            """
            {"choices":[{"finish_reason":"tool_calls","message":{"role":"assistant","content":null,"tool_calls":[{"id":"call_plan","type":"function","function":{"name":"set_task_plan","arguments":"{\"steps\":[\"打开 Wi-Fi 设置\",\"进入 Wi-Fi 页面\"],\"current\":1}"}}]}}],"usage":{"completion_tokens":5}}
            """.trimIndent(),
            """
            {"choices":[{"finish_reason":"tool_calls","message":{"role":"assistant","content":null,"tool_calls":[{"id":"call_1","type":"function","function":{"name":"open_settings","arguments":"{\"section\":\"wifi\"}"}}]}}],"usage":{"completion_tokens":5}}
            """.trimIndent(),
            """
            {"choices":[{"finish_reason":"stop","message":{"role":"assistant","content":"已打开 Wi-Fi 设置。"}}],"usage":{"completion_tokens":6}}
            """.trimIndent(),
        )
        val serverThread = thread(name = "mock-openai", isDaemon = true) {
            try {
                for (responseBody in responses) {
                    server.accept().use { socket ->
                        requestBodies += readRequestBody(socket)
                        val payload = responseBody.toByteArray(Charsets.UTF_8)
                        val out = socket.getOutputStream()
                        out.write(
                            ("HTTP/1.1 200 OK\r\n" +
                                "Content-Type: application/json\r\n" +
                                "Content-Length: ${payload.size}\r\n" +
                                "Connection: close\r\n\r\n").toByteArray(Charsets.UTF_8),
                        )
                        out.write(payload)
                        out.flush()
                    }
                }
            } catch (t: Throwable) {
                serverErrors += t.toString()
            }
        }
        val endpoint = CloudEndpoint(
            id = "mock-gpt",
            provider = CloudProvider.CUSTOM_OPENAI,
            name = "Mock GPT",
            baseUrl = "http://127.0.0.1:${server.localPort}/v1",
            apiKey = "test-key",
            modelId = "mock-gpt",
            status = EndpointStatus.CONNECTED,
        )
        val phone = VirtualPhone(app, containerId)
        val taskStates = Collections.synchronizedList(mutableListOf<PhoneTaskUiState?>())
        val taskReporter = PhoneTaskReporter { taskStates += it }
        phone.press("home")
        Thread.sleep(700)
        try {
            val started = SystemClock.elapsedRealtime()
            val reply = runBlocking {
                CloudAgent.complete(
                    context = app,
                    endpoint = endpoint,
                    history = listOf(
                        ChatMessage(id = 1, role = ChatRole.USER, text = "打开 Wi-Fi 设置"),
                    ),
                    phoneTarget = containerId,
                    taskProgress = taskReporter,
                    onProgress = { progress += it },
                )
            }
            log.append("elapsed_ms=").append(SystemClock.elapsedRealtime() - started).append('\n')
            log.append("reply=").append(reply.text).append('\n')
            log.append("output_tokens=").append(reply.outputTokens).append('\n')
            assertEquals("已打开 Wi-Fi 设置。", reply.text)
            assertEquals(16, reply.outputTokens)
            assertTrue(progress.any { it.contains("设置栏目") })
            assertTrue(progress.any { it.contains("规划任务步骤") })
            val withPlan = taskStates.filterNotNull().firstOrNull { it.plan.size == 2 }
            assertEquals(1, withPlan?.currentStep)
            assertTrue(
                "Task card never received the phone action: $taskStates",
                taskStates.any {
                    it != null && it.action.contains("设置栏目") && it.completedActions >= 1
                },
            )

            Thread.sleep(800)
            val screen = JSONObject(phone.readScreen())
            log.append("screen=").append(screen).append('\n')
            assertEquals("com.android.settings", screen.optString("app"))
            val elements = screen.optJSONArray("elements") ?: JSONArray()
            assertTrue(
                "Wi-Fi settings were not visible: $elements",
                (0 until elements.length()).any {
                    val line = elements.optString(it)
                    line.contains("Wi-Fi") || line.contains("Internet")
                },
            )

            assertTrue("mock server error: $serverErrors", serverErrors.isEmpty())
            assertEquals("requests", 3, requestBodies.size)
            val firstRequest = JSONObject(requestBodies[0])
            assertEquals("mock-gpt", firstRequest.getString("model"))
            assertEquals(11, firstRequest.getJSONArray("tools").length())
            val firstMessages = firstRequest.getJSONArray("messages")
            assertEquals("system", firstMessages.getJSONObject(0).getString("role"))
            val secondRequest = JSONObject(requestBodies[1])
            val secondMessages = secondRequest.getJSONArray("messages")
            val planToolMessage = secondMessages.getJSONObject(secondMessages.length() - 1)
            assertEquals("tool", planToolMessage.getString("role"))
            assertEquals("call_plan", planToolMessage.getString("tool_call_id"))
            assertTrue(planToolMessage.getString("content").contains("\"ok\":true"))
            val thirdRequest = JSONObject(requestBodies[2])
            val thirdMessages = thirdRequest.getJSONArray("messages")
            val toolMessage = thirdMessages.getJSONObject(thirdMessages.length() - 1)
            assertEquals("tool", toolMessage.getString("role"))
            assertEquals("call_1", toolMessage.getString("tool_call_id"))
            assertTrue(toolMessage.getString("content").contains("\"ok\":true"))
            log.append("requests=3\n")
        } finally {
            taskReporter.finish()
            runCatching { server.close() }
            serverThread.join(3_000)
            runCatching { phone.press("home") }
        }
    }

    @Test(timeout = 90_000)
    fun cloudAgentExecutesVmPowerThroughMockOpenAi() {
        val server = ServerSocket(0, 5, InetAddress.getByName("127.0.0.1"))
        server.soTimeout = 45_000
        val requestBodies = Collections.synchronizedList(mutableListOf<String>())
        val serverErrors = Collections.synchronizedList(mutableListOf<String>())
        val responses = listOf(
            """
            {"choices":[{"finish_reason":"tool_calls","message":{"role":"assistant","content":null,"tool_calls":[{"id":"call_power","type":"function","function":{"name":"vm_power","arguments":"{\"action\":\"stop\"}"}}]}}],"usage":{"completion_tokens":5}}
            """.trimIndent(),
            """
            {"choices":[{"finish_reason":"stop","message":{"role":"assistant","content":"虚拟手机已关闭。"}}],"usage":{"completion_tokens":5}}
            """.trimIndent(),
        )
        val serverThread = thread(name = "mock-openai-power", isDaemon = true) {
            try {
                for (responseBody in responses) {
                    server.accept().use { socket ->
                        requestBodies += readRequestBody(socket)
                        val payload = responseBody.toByteArray(Charsets.UTF_8)
                        val out = socket.getOutputStream()
                        out.write(
                            ("HTTP/1.1 200 OK\r\n" +
                                "Content-Type: application/json\r\n" +
                                "Content-Length: ${payload.size}\r\n" +
                                "Connection: close\r\n\r\n").toByteArray(Charsets.UTF_8),
                        )
                        out.write(payload)
                        out.flush()
                    }
                }
            } catch (t: Throwable) {
                serverErrors += t.toString()
            }
        }
        val endpoint = CloudEndpoint(
            id = "mock-gpt-power",
            provider = CloudProvider.CUSTOM_OPENAI,
            name = "Mock GPT",
            baseUrl = "http://127.0.0.1:${server.localPort}/v1",
            apiKey = "test-key",
            modelId = "mock-gpt",
            status = EndpointStatus.CONNECTED,
        )
        val taskStates = Collections.synchronizedList(mutableListOf<PhoneTaskUiState?>())
        val taskReporter = PhoneTaskReporter { taskStates += it }
        val power = object : VirtualMachinePower {
            var state = VmState.RUNNING
            override fun currentState(): Int = state
            override fun start(): VmPowerStartResult {
                state = VmState.RUNNING
                return VmPowerStartResult.STARTED
            }
            override fun stop() {
                state = VmState.STOPPED
            }
        }
        try {
            val reply = runBlocking {
                CloudAgent.complete(
                    context = app,
                    endpoint = endpoint,
                    history = listOf(
                        ChatMessage(id = 1, role = ChatRole.USER, text = "关闭虚拟手机"),
                    ),
                    phoneTarget = containerId,
                    taskProgress = taskReporter,
                    onProgress = { progress += it },
                    vmPower = power,
                )
            }
            assertEquals("虚拟手机已关闭。", reply.text)
            assertEquals(10, reply.outputTokens)
            assertEquals(VmState.STOPPED, power.state)
            assertTrue(progress.any { it.contains("关闭虚拟手机") })
            assertTrue(
                "Task card never received the power action: $taskStates",
                taskStates.any {
                    it != null && it.action.contains("关闭虚拟手机") && it.completedActions >= 1
                },
            )
            assertTrue("mock server error: $serverErrors", serverErrors.isEmpty())
            assertEquals("requests", 2, requestBodies.size)
            val firstRequest = JSONObject(requestBodies[0])
            assertEquals(11, firstRequest.getJSONArray("tools").length())
            val secondMessages = JSONObject(requestBodies[1]).getJSONArray("messages")
            val toolMessage = secondMessages.getJSONObject(secondMessages.length() - 1)
            assertEquals("tool", toolMessage.getString("role"))
            assertEquals("call_power", toolMessage.getString("tool_call_id"))
            val toolResult = toolMessage.getString("content")
            assertTrue(toolResult.contains("\"ok\":true"))
            assertTrue(toolResult.contains("\"state\":\"stopped\""))
            log.append("power_stop_state=").append(power.state).append('\n')
            log.append("requests=2\n")
        } finally {
            taskReporter.finish()
            runCatching { server.close() }
            serverThread.join(3_000)
        }
    }

    @Test(timeout = 90_000)
    fun cloudAgentWaitsWhilePausedBeforeRequest() {
        val server = ServerSocket(0, 5, InetAddress.getByName("127.0.0.1"))
        server.soTimeout = 45_000
        val requestBodies = Collections.synchronizedList(mutableListOf<String>())
        val serverErrors = Collections.synchronizedList(mutableListOf<String>())
        val response = """
            {"choices":[{"finish_reason":"stop","message":{"role":"assistant","content":"继续完成。"}}],"usage":{"completion_tokens":4}}
        """.trimIndent()
        val serverThread = thread(name = "mock-openai-paused", isDaemon = true) {
            try {
                server.accept().use { socket ->
                    requestBodies += readRequestBody(socket)
                    val payload = response.toByteArray(Charsets.UTF_8)
                    val out = socket.getOutputStream()
                    out.write(
                        ("HTTP/1.1 200 OK\r\n" +
                            "Content-Type: application/json\r\n" +
                            "Content-Length: ${payload.size}\r\n" +
                            "Connection: close\r\n\r\n").toByteArray(Charsets.UTF_8),
                    )
                    out.write(payload)
                    out.flush()
                }
            } catch (t: Throwable) {
                serverErrors += t.toString()
            }
        }
        val endpoint = CloudEndpoint(
            id = "mock-gpt-pause",
            provider = CloudProvider.CUSTOM_OPENAI,
            name = "Mock GPT",
            baseUrl = "http://127.0.0.1:${server.localPort}/v1",
            apiKey = "test-key",
            modelId = "mock-gpt",
            status = EndpointStatus.CONNECTED,
        )
        val gate = PhoneTaskPauseGate()
        gate.pause()
        try {
            val reply = runBlocking {
                val pending = async(Dispatchers.IO) {
                    CloudAgent.complete(
                        context = app,
                        endpoint = endpoint,
                        history = listOf(
                            ChatMessage(id = 1, role = ChatRole.USER, text = "继续"),
                        ),
                        phoneTarget = containerId,
                        pauseGate = gate,
                        onProgress = { progress += it },
                    )
                }
                delay(600)
                assertEquals("paused agent made an HTTP request", 0, requestBodies.size)
                gate.resume()
                pending.await()
            }
            assertEquals("继续完成。", reply.text)
            assertEquals(4, reply.outputTokens)
            assertEquals(1, requestBodies.size)
            assertTrue("mock server error: $serverErrors", serverErrors.isEmpty())
            log.append("paused_before_request=true\nrequests=1\n")
        } finally {
            gate.resume()
            runCatching { server.close() }
            serverThread.join(3_000)
        }
    }

    @Test(timeout = 240_000)
    fun cloudAgentHasNoFixedRoundOrToolCallCap() {
        val requestBodies = Collections.synchronizedList(mutableListOf<String>())
        val serverErrors = Collections.synchronizedList(mutableListOf<String>())
        val responses = ArrayList<String>()
        repeat(13) { round ->
            val calls = JSONArray()
            repeat(2) { index ->
                calls.put(
                    JSONObject()
                        .put("id", "call_${round}_$index")
                        .put("type", "function")
                        .put(
                            "function",
                            JSONObject()
                                .put("name", "read_screen")
                                .put("arguments", "{}"),
                        ),
                )
            }
            val message = JSONObject()
                .put("role", "assistant")
                .put("content", JSONObject.NULL)
                .put("tool_calls", calls)
            responses += JSONObject()
                .put(
                    "choices",
                    JSONArray().put(
                        JSONObject()
                            .put("finish_reason", "tool_calls")
                            .put("message", message),
                    ),
                )
                .toString()
        }
        responses += """
            {"choices":[{"finish_reason":"stop","message":{"role":"assistant","content":"界面读取完成。"}}]}
        """.trimIndent()
        assertEquals(14, responses.size)

        val server = ServerSocket(0, 5, InetAddress.getByName("127.0.0.1"))
        server.soTimeout = 60_000
        val serverThread = thread(name = "mock-openai-long", isDaemon = true) {
            try {
                for (responseBody in responses) {
                    server.accept().use { socket ->
                        requestBodies += readRequestBody(socket)
                        val payload = responseBody.toByteArray(Charsets.UTF_8)
                        val out = socket.getOutputStream()
                        out.write(
                            ("HTTP/1.1 200 OK\r\n" +
                                "Content-Type: application/json\r\n" +
                                "Content-Length: ${payload.size}\r\n" +
                                "Connection: close\r\n\r\n").toByteArray(Charsets.UTF_8),
                        )
                        out.write(payload)
                        out.flush()
                    }
                }
            } catch (t: Throwable) {
                serverErrors += t.toString()
            }
        }
        val endpoint = CloudEndpoint(
            id = "mock-gpt-long",
            provider = CloudProvider.CUSTOM_OPENAI,
            name = "Mock GPT",
            baseUrl = "http://127.0.0.1:${server.localPort}/v1",
            apiKey = "test-key",
            modelId = "mock-gpt",
            status = EndpointStatus.CONNECTED,
        )
        val phone = VirtualPhone(app, containerId)
        try {
            val reply = runBlocking {
                CloudAgent.complete(
                    context = app,
                    endpoint = endpoint,
                    history = listOf(
                        ChatMessage(id = 1, role = ChatRole.USER, text = "测试长任务"),
                    ),
                    phoneTarget = containerId,
                    onProgress = { progress += it },
                )
            }
            assertEquals("界面读取完成。", reply.text)
            assertEquals(14, requestBodies.size)
            assertEquals(26, progress.count { it.contains("读取虚拟手机界面") })
            assertTrue("mock server error: $serverErrors", serverErrors.isEmpty())
            log.append("rounds=13\ntool_calls=26\nrequests=14\n")
        } finally {
            runCatching { server.close() }
            serverThread.join(3_000)
        }
    }

    @Test(timeout = 120_000)
    fun cloudAgentStreamsOpenAiFinalAnswerDeltas() {
        val captured = AtomicReference("")
        val deltas = Collections.synchronizedList(mutableListOf<String>())
        val server = ServerSocket(0, 5, InetAddress.getByName("127.0.0.1"))
        val serverThread = thread(name = "mock-openai-stream", isDaemon = true) {
            try {
                server.accept().use { socket ->
                    captured.set(readRequestBody(socket))
                    val out = socket.getOutputStream()
                    out.write(
                        ("HTTP/1.1 200 OK\r\n" +
                            "Content-Type: text/event-stream; charset=utf-8\r\n" +
                            "Connection: close\r\n\r\n").toByteArray(Charsets.UTF_8),
                    )
                    for (chunk in listOf("你", "好")) {
                        val data = """{"choices":[{"delta":{"content":"$chunk"},"finish_reason":null}]}"""
                        out.write("data: $data\n\n".toByteArray(Charsets.UTF_8))
                        out.flush()
                    }
                    out.write(
                        """data: {"choices":[{"delta":{},"finish_reason":"stop"}]}""".toByteArray(Charsets.UTF_8),
                    )
                    out.write("\n\ndata: [DONE]\n\n".toByteArray(Charsets.UTF_8))
                    out.flush()
                }
            } catch (_: Throwable) {
            }
        }
        try {
            val endpoint = CloudEndpoint(
                id = "stream-e2e",
                provider = CloudProvider.CUSTOM_OPENAI,
                name = "Stream mock",
                baseUrl = "http://127.0.0.1:${server.localPort}/v1",
                apiKey = "test-key",
                modelId = "mock-gpt",
                status = EndpointStatus.CONNECTED,
            )
            val reply = kotlinx.coroutines.runBlocking {
                CloudAgent.complete(
                    context = app,
                    endpoint = endpoint,
                    history = listOf(ChatMessage(1, ChatRole.USER, "你好")),
                    phoneTarget = containerId,
                    onDelta = { deltas += it },
                )
            }
            assertEquals("你好", reply.text)
            assertTrue(captured.get().contains("\"stream\":true"))
            assertEquals(listOf("", "你", "你好"), deltas)
        } finally {
            runCatching { server.close() }
            serverThread.join(3_000)
        }
    }

    private fun readRequestBody(socket: java.net.Socket): String {
        val input = socket.getInputStream()
        val header = ByteArrayOutputStream()
        var matched = 0
        while (true) {
            val b = input.read()
            if (b < 0) break
            header.write(b)
            matched = when {
                b == '\r'.code && (matched == 0 || matched == 2) -> matched + 1
                b == '\n'.code && (matched == 1 || matched == 3) -> matched + 1
                b == '\r'.code -> 1
                else -> 0
            }
            if (matched == 4) break
        }
        val headerText = header.toString(Charsets.UTF_8.name())
        val length = Regex("(?i)\\bcontent-length:\\s*(\\d+)")
            .find(headerText)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        val body = ByteArrayOutputStream()
        var remaining = length
        val buffer = ByteArray(4096)
        while (remaining > 0) {
            val read = input.read(buffer, 0, minOf(buffer.size, remaining))
            if (read < 0) break
            body.write(buffer, 0, read)
            remaining -= read
        }
        return body.toString(Charsets.UTF_8.name())
    }
}
