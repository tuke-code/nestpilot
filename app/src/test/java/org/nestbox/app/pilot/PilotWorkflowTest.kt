// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
package org.nestbox.app.pilot

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PilotWorkflowTest {
    @Test
    fun workflowCodecRoundTripsManualStepsAndMetadata() {
        val workflow = TaskWorkflow(
            id = "wf-1",
            name = "打开设置看电池",
            steps = listOf(
                WorkflowStep("press", JSONObject().put("key", "back").toString(), 600),
                WorkflowStep(
                    "tap",
                    JSONObject().put("x", 300).put("y", 500).put("long_press", true).toString(),
                    350,
                ),
                WorkflowStep(
                    "swipe_gesture",
                    JSONObject()
                        .put("x1", 100).put("y1", 1500).put("x2", 900).put("y2", 1500)
                        .put("duration_ms", 420)
                        .toString(),
                    800,
                ),
            ),
            createdAt = 1234L,
            updatedAt = 2345L,
            source = TaskWorkflow.SOURCE_MANUAL,
            recordedWidth = 1080,
            recordedHeight = 1920,
            startsFromHome = true,
            description = "示例",
        )
        assertEquals(listOf(workflow), WorkflowCodec.decode(WorkflowCodec.encode(listOf(workflow))))
        assertEquals(listOf(workflow), WorkflowCodec.decode(WorkflowCodec.encode(listOf(workflow))).take(1))
    }

    @Test
    fun workflowCodecDropsInvalidStepsAndCapsLists() {
        val steps = (1..100).map { index ->
            WorkflowStep("tap", JSONObject().put("x", index).put("y", index).toString(), 350)
        } + WorkflowStep("not_a_tool", "{}", 0) + WorkflowStep("tap", "not-json", 0)
        val workflow = TaskWorkflow(
            id = "wf-long",
            name = "n".repeat(100),
            steps = steps,
            createdAt = 1L,
            source = TaskWorkflow.SOURCE_MANUAL,
            startsFromHome = true,
        )
        val decoded = WorkflowCodec.decode(WorkflowCodec.encode(listOf(workflow))).single()
        assertEquals(WorkflowCodec.MAX_NAME, decoded.name.length)
        assertEquals(WorkflowCodec.MAX_STEPS, decoded.steps.size)
        assertEquals("tap", decoded.steps.first().tool)

        val raw = JSONObject().put("version", 1).put(
            "workflows",
            JSONArray()
                .put(
                    JSONObject()
                        .put("id", "wf-bad")
                        .put("name", "bad")
                        .put("steps", JSONArray().put(JSONObject().put("tool", "tap").put("arguments", "bad-json")))
                        .put("createdAt", 1),
                )
                .put(
                    JSONObject()
                        .put("id", "wf-good")
                        .put("name", "good")
                        .put("steps", JSONArray().put(JSONObject().put("tool", "press").put("arguments", """{"key":"home"}""")))
                        .put("createdAt", 2),
                ),
        ).toString()
        assertEquals(listOf("wf-good"), WorkflowCodec.decode(raw).map { it.id })
        assertTrue(WorkflowCodec.decode("""{"version":99,"workflows":[]}""").isEmpty())
        assertTrue(WorkflowCodec.decode("junk").isEmpty())
    }

    @Test
    fun gestureRecorderTurnsSingleFingerTapsIntoStepsWithTiming() {
        val counts = ArrayList<Int>()
        val recorder = WorkflowGestureRecorder(1080, 1920) { counts += it }
        recorder.onDown(100, 200, 1_000)
        recorder.onUp(105, 204, 1_150)
        recorder.onDown(300, 500, 1_300)
        recorder.onUp(301, 501, 1_900)
        recorder.onDown(600, 700, 2_000)
        recorder.onUp(600, 700, 2_100)
        val steps = recorder.finish()
        assertEquals(3, steps.size)
        assertEquals(listOf(1, 2, 3), counts)
        assertEquals("tap", steps[0].tool)
        assertEquals(600L, steps[0].waitBeforeMs)
        assertFalse(JSONObject(steps[0].arguments).has("long_press"))
        assertEquals("tap", steps[1].tool)
        assertTrue(JSONObject(steps[1].arguments).getBoolean("long_press"))
        assertEquals(750L, steps[1].waitBeforeMs)
        assertEquals(350L, steps[2].waitBeforeMs)
        assertEquals(600, JSONObject(steps[2].arguments).getInt("x"))
        assertEquals(700, JSONObject(steps[2].arguments).getInt("y"))
    }

    @Test
    fun gestureRecorderTurnsDragsIntoRawSwipesAndIgnoresMultiTouch() {
        val recorder = WorkflowGestureRecorder(1080, 1920)
        recorder.onDown(100, 1500, 1_000)
        recorder.onMultiTouch()
        recorder.onUp(100, 1500, 1_200)
        assertTrue(recorder.finish().isEmpty())

        recorder.onDown(100, 1500, 2_000)
        recorder.onUp(900, 1500, 2_320)
        recorder.onCancel()
        recorder.onDown(100, 1500, 3_000)
        recorder.onMultiTouch()
        recorder.onUp(100, 400, 3_300)
        val steps = recorder.finish()
        assertEquals(1, steps.size)
        val args = JSONObject(steps.single().arguments)
        assertEquals("swipe_gesture", steps.single().tool)
        assertEquals(100, args.getInt("x1"))
        assertEquals(1500, args.getInt("y1"))
        assertEquals(900, args.getInt("x2"))
        assertEquals(1500, args.getInt("y2"))
        assertEquals(320, args.getInt("duration_ms"))
    }

    @Test
    fun gestureRecorderRecordsSupportedKeysAndCapsAtTheLimit() {
        val recorder = WorkflowGestureRecorder(1080, 1920)
        recorder.onDown(10, 20, 1_000)
        recorder.onUp(10, 20, 1_100)
        recorder.recordKey("back", 1_600)
        recorder.recordKey("bogus", 1_900)
        val steps = recorder.finish()
        assertEquals(listOf("tap", "press"), steps.map { it.tool })
        assertEquals("""{"key":"back"}""", steps[1].arguments)
        assertEquals(500L, steps[1].waitBeforeMs)

        val full = WorkflowGestureRecorder(1080, 1920)
        repeat(90) { index ->
            full.onDown(10, 20, 1_000L + index * 400)
            full.onUp(10, 20, 1_010L + index * 400)
            full.onUp(10, 20, 1_020L + index * 400)
        }
        assertEquals(WorkflowCodec.MAX_STEPS, full.finish().size)
        assertTrue(full.isFull)
    }

    @Test
    fun coordinateScalingOnlyAffectsRawGestures() {
        assertEquals(360, WorkflowCodec.scaleCoordinate(540, 1080, 720))
        assertEquals(719, WorkflowCodec.scaleCoordinate(2000, 1080, 720))
        assertEquals(12, WorkflowCodec.scaleCoordinate(12, 0, 720))

        val tap = WorkflowStep(
            "tap",
            JSONObject().put("x", 540).put("y", 960).put("long_press", true).toString(),
        )
        val scaledTap = JSONObject(
            WorkflowCodec.scaleStepArguments(tap, 1080, 1920, 720, 1280),
        )
        assertEquals(360, scaledTap.getInt("x"))
        assertEquals(640, scaledTap.getInt("y"))
        assertTrue(scaledTap.getBoolean("long_press"))

        val drag = WorkflowStep(
            "swipe_gesture",
            JSONObject()
                .put("x1", 0).put("y1", 0).put("x2", 1080).put("y2", 1920)
                .put("duration_ms", 400)
                .toString(),
        )
        val scaledDrag = JSONObject(
            WorkflowCodec.scaleStepArguments(drag, 1080, 1920, 720, 1280),
        )
        assertEquals(0, scaledDrag.getInt("x1"))
        assertEquals(719, scaledDrag.getInt("x2"))
        assertEquals(1279, scaledDrag.getInt("y2"))
        assertEquals(400, scaledDrag.getInt("duration_ms"))

        val semantic = WorkflowStep("tap_text", JSONObject().put("text", "设置").toString())
        assertEquals(semantic.arguments, WorkflowCodec.scaleStepArguments(semantic, 1080, 1920, 720, 1280))
    }

    @Test
    fun stepLabelsStayCompactAndLanguageNeutral() {
        assertEquals(
            "600 ms wait → tap (120, 340)",
            WorkflowCodec.stepLabel(
                WorkflowStep("tap", JSONObject().put("x", 120).put("y", 340).toString(), 600),
            ),
        )
        assertEquals(
            "press back",
            WorkflowCodec.stepLabel(WorkflowStep("press", JSONObject().put("key", "back").toString())),
        )
        assertEquals(
            "swipe (1, 2) → (3, 4) 500ms",
            WorkflowCodec.stepLabel(
                WorkflowStep(
                    "swipe_gesture",
                    JSONObject()
                        .put("x1", 1).put("y1", 2).put("x2", 3).put("y2", 4)
                        .put("duration_ms", 500)
                        .toString(),
                ),
            ),
        )
    }
}
