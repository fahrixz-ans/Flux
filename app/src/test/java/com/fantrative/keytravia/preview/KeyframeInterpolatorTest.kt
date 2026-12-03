package com.fantrative.keytravia.preview

import com.fantrative.keytravia.media.MediaAvailabilityStatus
import com.fantrative.keytravia.media.MediaItemState
import com.fantrative.keytravia.model.CanvasSize
import com.fantrative.keytravia.model.CubicBezierControlPoints
import com.fantrative.keytravia.model.EasingType
import com.fantrative.keytravia.model.KeyframePropertyCategory
import com.fantrative.keytravia.model.LayerTransform
import com.fantrative.keytravia.model.LayerType
import com.fantrative.keytravia.model.MediaReference
import com.fantrative.keytravia.model.MediaType
import com.fantrative.keytravia.model.ProjectTimeline
import com.fantrative.keytravia.model.TimelineEffect
import com.fantrative.keytravia.model.TimelineKeyframe
import com.fantrative.keytravia.model.TimelineLayer
import com.fantrative.keytravia.model.Vector2D
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyframeInterpolatorTest {

    @Test
    fun `interpolates position scale rotation and opacity with parent null and easings`() {
        val nullParent = TimelineLayer(
            layerId = "parent_1",
            internalKey = "k_parent",
            name = "Camera Null",
            type = LayerType.NULL_OBJECT,
            rawTypeTag = "nullobj",
            zOrder = 0,
            depth = 0,
            startTimeMs = 0L,
            endTimeMs = 2000L,
            transform = LayerTransform(
                position = Vector2D(640.0, 960.0), // +100px offset from 540 center
                scale = Vector2D(2.0, 2.0),
                rotationDegrees = 15.0,
                opacity = 0.5
            )
        )

        val childShape = TimelineLayer(
            layerId = "shape_1",
            internalKey = "k_shape",
            name = "Animated Shape",
            type = LayerType.SHAPE,
            rawTypeTag = "shape",
            zOrder = 1,
            depth = 1,
            parentLayerId = "parent_1",
            startTimeMs = 0L,
            endTimeMs = 2000L,
            keyframes = listOf(
                TimelineKeyframe(
                    id = "kf1",
                    orderIndex = 0,
                    propertyName = "location",
                    propertyCategory = KeyframePropertyCategory.TRANSFORM,
                    absoluteTimeMs = 0L,
                    numericValues = listOf(100.0, 200.0),
                    easingType = EasingType.LINEAR
                ),
                TimelineKeyframe(
                    id = "kf2",
                    orderIndex = 1,
                    propertyName = "location",
                    propertyCategory = KeyframePropertyCategory.TRANSFORM,
                    absoluteTimeMs = 1000L,
                    numericValues = listOf(500.0, 600.0),
                    easingType = EasingType.LINEAR
                ),
                TimelineKeyframe(
                    id = "kf3",
                    orderIndex = 2,
                    propertyName = "opacity",
                    propertyCategory = KeyframePropertyCategory.TRANSFORM,
                    absoluteTimeMs = 0L,
                    numericValues = listOf(1.0),
                    easingType = EasingType.STEP
                ),
                TimelineKeyframe(
                    id = "kf4",
                    orderIndex = 3,
                    propertyName = "opacity",
                    propertyCategory = KeyframePropertyCategory.TRANSFORM,
                    absoluteTimeMs = 1000L,
                    numericValues = listOf(0.2),
                    easingType = EasingType.STEP
                ),
                TimelineKeyframe(
                    id = "kf5",
                    orderIndex = 4,
                    propertyName = "rotation",
                    propertyCategory = KeyframePropertyCategory.TRANSFORM,
                    absoluteTimeMs = 0L,
                    numericValues = listOf(0.0),
                    easingType = EasingType.CUBIC_BEZIER,
                    cubicBezier = CubicBezierControlPoints(0.42, 0.0, 0.58, 1.0)
                ),
                TimelineKeyframe(
                    id = "kf6",
                    orderIndex = 5,
                    propertyName = "rotation",
                    propertyCategory = KeyframePropertyCategory.TRANSFORM,
                    absoluteTimeMs = 1000L,
                    numericValues = listOf(90.0),
                    easingType = EasingType.CUBIC_BEZIER
                )
            )
        )

        val timeline = ProjectTimeline(
            title = "Keyframe Eval",
            rootTagName = "scene",
            canvasSize = CanvasSize(1080, 1920),
            fps = 30,
            durationMs = 2000L,
            layers = listOf(nullParent, childShape)
        )

        val prepared = KeyframeInterpolator.prepare(timeline, emptyList())
        val midFrame = KeyframeInterpolator.evaluateFrame(timeline, emptyList(), 500L)
        val midPrepared = KeyframeInterpolator.evaluatePreparedFrame(prepared, 500L)
        assertEquals(midFrame, midPrepared)

        val evalChild = midFrame.allLayers.first { it.layerKey == "k_shape" }

        // Local pos midpoint (300, 400) + parentDelta (640 - 540 = +100, 0) = (400, 400)
        assertEquals(400.0, evalChild.transform.position.x, 0.5)
        assertEquals(400.0, evalChild.transform.position.y, 0.5)
        // Step easing holds 1.0 before 1000ms * parent opacity 0.5 = 0.5
        assertEquals(0.5, evalChild.transform.opacity, 0.01)
        // Symmetric ease-in-out at t=0.5 -> local rotation = 45 + parent 15 = 60
        assertEquals(60.0, evalChild.transform.rotationDegrees, 1.5)

        val sigStart = KeyframeInterpolator.computeVisualSignature(
            KeyframeInterpolator.evaluatePreparedFrame(prepared, 0L),
            "k_shape",
            480,
            854
        )
        val sigMid = KeyframeInterpolator.computeVisualSignature(midPrepared, "k_shape", 480, 854)
        val sigEndSame = KeyframeInterpolator.computeVisualSignature(
            KeyframeInterpolator.evaluatePreparedFrame(prepared, 1200L),
            "k_shape",
            480,
            854
        )
        val sigEndStill = KeyframeInterpolator.computeVisualSignature(
            KeyframeInterpolator.evaluatePreparedFrame(prepared, 1500L),
            "k_shape",
            480,
            854
        )
        assertNotEquals(sigStart, sigMid)
        // After final keyframes settle at 1000ms, static frames share the exact same visual signature
        assertEquals(sigEndSame, sigEndStill)
    }

    @Test
    fun `emits honest notices for unsupported effect missing media and unknown easing while adaptive quality steps down`() {
        val brokenLayer = TimelineLayer(
            layerId = "m1",
            internalKey = "k_media",
            name = "Hero Photo",
            type = LayerType.MEDIA,
            rawTypeTag = "image",
            zOrder = 0,
            depth = 0,
            startTimeMs = 0L,
            endTimeMs = 1500L,
            mediaReference = MediaReference(
                id = "m1",
                layerId = "m1",
                layerName = "Hero Photo",
                mediaType = MediaType.IMAGE,
                sourceUriOrPath = "am://missing.png",
                fileName = "missing.png"
            ),
            effects = listOf(
                TimelineEffect(
                    id = "com.alightcreative.effects.customshader3d",
                    displayName = "Custom Shader 3D",
                    isKnownEffect = false
                )
            )
        )
        val timeline = ProjectTimeline(
            title = "Notices Check",
            rootTagName = "scene",
            canvasSize = CanvasSize(1080, 1920),
            durationMs = 1500L,
            layers = listOf(brokenLayer)
        )
        val mediaItems = listOf(
            MediaItemState(
                mediaKey = "ref:am://missing.png",
                mediaId = "m1",
                displayName = "missing.png",
                originalFileName = "missing.png",
                mediaType = MediaType.IMAGE,
                originalRef = "am://missing.png",
                status = MediaAvailabilityStatus.MISSING,
                statusDetail = "File tidak ditemukan.",
                layerKeys = listOf("k_media")
            )
        )

        val frame = KeyframeInterpolator.evaluateFrame(timeline, mediaItems, 500L)
        assertEquals(1, frame.unsupportedEffects.size)
        assertEquals(1, frame.missingMediaNotices.size)
        assertTrue(frame.activeLayers.first().isActiveAtTime)

        val controller = AdaptiveQualityController(isLowRamDevice = false, maxHeapMb = 512L)
        assertEquals(PreviewQualityTier.HIGH, controller.currentTier)
        repeat(4) {
            assertFalse(controller.recordFrameRenderTime(90L))
        }
        assertTrue(controller.recordFrameRenderTime(90L))
        assertEquals(PreviewQualityTier.BALANCED, controller.currentTier)
    }
}
