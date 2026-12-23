package com.example.core.playback

import android.content.Context
import android.opengl.GLES20
import androidx.annotation.OptIn
import androidx.media3.common.VideoFrameProcessingException
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram
import com.example.core.model.VideoVisualAdjustments
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.max
import kotlin.math.min

/**
 * Thread-safe live state holder read by the OpenGL ES shader program on every video frame,
 * allowing real-time Contrast, Saturation, and Vibrance adjustment without resetting playback.
 */
class VideoColorStateHolder(
    initial: VideoVisualAdjustments = VideoVisualAdjustments(),
) {
    private val ref = AtomicReference(VideoColorMath.sanitize(initial))

    fun update(adjustments: VideoVisualAdjustments) {
        ref.set(VideoColorMath.sanitize(adjustments))
    }

    fun current(): VideoVisualAdjustments = ref.get()
}

/**
 * Media3 [GlEffect] that compiles and executes a real OpenGL ES fragment shader on every
 * decoded video frame to process Contrast, Saturation, and Vibrance in GPU hardware.
 */
@OptIn(UnstableApi::class)
class VideoColorAdjustmentEffect(
    private val stateHolder: VideoColorStateHolder,
) : GlEffect {

    override fun toGlShaderProgram(
        context: Context,
        useHdr: Boolean,
    ): GlShaderProgram {
        return VideoColorShaderProgram(
            useHdr = useHdr,
            stateHolder = stateHolder,
        )
    }

    override fun isNoOp(inputWidth: Int, inputHeight: Int): Boolean {
        // Keep shader program active in the Media3 GL pipeline so live slider adjustments
        // update uniforms immediately without tearing down ExoPlayer's VideoFrameProcessor.
        return false
    }
}

@OptIn(UnstableApi::class)
private class VideoColorShaderProgram(
    useHdr: Boolean,
    private val stateHolder: VideoColorStateHolder,
) : BaseGlShaderProgram(useHdr, /* texturePoolCapacity = */ 1) {

    private var glProgram: GlProgram? = null

    init {
        try {
            glProgram = GlProgram(VERTEX_SHADER, FRAGMENT_SHADER).apply {
                setBufferAttribute(
                    "aFramePosition",
                    GlUtil.getNormalizedCoordinateBounds(),
                    GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE,
                )
            }
        } catch (e: GlUtil.GlException) {
            throw VideoFrameProcessingException(e)
        }
    }

    override fun configure(inputWidth: Int, inputHeight: Int): Size {
        return Size(inputWidth, inputHeight)
    }

    override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
        val program = glProgram ?: return
        val adjustments = stateHolder.current()
        try {
            program.use()
            program.setSamplerTexIdUniform("uTexSampler", inputTexId, 0)
            program.setFloatUniform("uContrast", adjustments.contrast)
            program.setFloatUniform("uSaturation", adjustments.saturation)
            program.setFloatUniform("uVibrance", adjustments.vibrance)
            program.bindAttributesAndUniforms()
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
            GlUtil.checkGlError()
        } catch (e: GlUtil.GlException) {
            throw VideoFrameProcessingException(e, presentationTimeUs)
        }
    }

    override fun release() {
        super.release()
        try {
            glProgram?.delete()
        } catch (e: GlUtil.GlException) {
            throw VideoFrameProcessingException(e)
        } finally {
            glProgram = null
        }
    }

    private companion object {
        const val VERTEX_SHADER = """
            attribute vec4 aFramePosition;
            varying vec2 vTexSamplingCoord;
            void main() {
                gl_Position = aFramePosition;
                vTexSamplingCoord = vec2(aFramePosition.x * 0.5 + 0.5, aFramePosition.y * 0.5 + 0.5);
            }
        """

        // Matches VideoColorMath.applyAdjustmentsToRgb exactly per pixel:
        // 1) Contrast around 0.5 mid-gray
        // 2) Rec.709 luminance saturation
        // 3) Selective vibrance (boosts/attenuates muted colors proportionally more than saturated ones)
        const val FRAGMENT_SHADER = """
            precision mediump float;
            uniform sampler2D uTexSampler;
            uniform float uContrast;
            uniform float uSaturation;
            uniform float uVibrance;
            varying vec2 vTexSamplingCoord;

            void main() {
                vec4 color = texture2D(uTexSampler, vTexSamplingCoord);
                vec3 rgb = clamp((color.rgb - 0.5) * uContrast + 0.5, 0.0, 1.0);

                const vec3 lumaWeights = vec3(0.2126, 0.7152, 0.0722);
                float luma = dot(rgb, lumaWeights);
                rgb = clamp(mix(vec3(luma), rgb, uSaturation), 0.0, 1.0);

                float maxC = max(rgb.r, max(rgb.g, rgb.b));
                float minC = min(rgb.r, min(rgb.g, rgb.b));
                float chroma = maxC - minC;
                float vibFactor = clamp(1.0 + uVibrance * (1.0 - chroma), 0.0, 2.0);
                float lumaV = dot(rgb, lumaWeights);
                rgb = clamp(mix(vec3(lumaV), rgb, vibFactor), 0.0, 1.0);

                gl_FragColor = vec4(rgb, color.a);
            }
        """
    }
}

/**
 * Pure-Kotlin mirror of the GPU GLSL color pipeline used for clamping, validation, and unit testing.
 */
object VideoColorMath {
    const val MIN_BRIGHTNESS = 0.05f
    const val MAX_BRIGHTNESS = 1.0f
    const val MIN_CONTRAST = 0.5f
    const val MAX_CONTRAST = 2.0f
    const val MIN_SATURATION = 0.0f
    const val MAX_SATURATION = 2.0f
    const val MIN_VIBRANCE = -1.0f
    const val MAX_VIBRANCE = 1.0f

    fun sanitize(adjustments: VideoVisualAdjustments): VideoVisualAdjustments {
        val brightness = if (adjustments.brightness < 0f) {
            -1f
        } else {
            adjustments.brightness.coerceIn(MIN_BRIGHTNESS, MAX_BRIGHTNESS)
        }
        return VideoVisualAdjustments(
            brightness = brightness,
            contrast = adjustments.contrast.coerceIn(MIN_CONTRAST, MAX_CONTRAST),
            saturation = adjustments.saturation.coerceIn(MIN_SATURATION, MAX_SATURATION),
            vibrance = adjustments.vibrance.coerceIn(MIN_VIBRANCE, MAX_VIBRANCE),
        )
    }

    fun applyAdjustmentsToRgb(
        r: Float,
        g: Float,
        b: Float,
        adjustments: VideoVisualAdjustments,
    ): Triple<Float, Float, Float> {
        val safe = sanitize(adjustments)

        var cr = ((r - 0.5f) * safe.contrast + 0.5f).coerceIn(0f, 1f)
        var cg = ((g - 0.5f) * safe.contrast + 0.5f).coerceIn(0f, 1f)
        var cb = ((b - 0.5f) * safe.contrast + 0.5f).coerceIn(0f, 1f)

        val luma = cr * 0.2126f + cg * 0.7152f + cb * 0.0722f
        cr = (luma + (cr - luma) * safe.saturation).coerceIn(0f, 1f)
        cg = (luma + (cg - luma) * safe.saturation).coerceIn(0f, 1f)
        cb = (luma + (cb - luma) * safe.saturation).coerceIn(0f, 1f)

        val maxC = max(cr, max(cg, cb))
        val minC = min(cr, min(cg, cb))
        val chroma = maxC - minC
        val vibFactor = (1f + safe.vibrance * (1f - chroma)).coerceIn(0f, 2f)
        val lumaV = cr * 0.2126f + cg * 0.7152f + cb * 0.0722f
        val outR = (lumaV + (cr - lumaV) * vibFactor).coerceIn(0f, 1f)
        val outG = (lumaV + (cg - lumaV) * vibFactor).coerceIn(0f, 1f)
        val outB = (lumaV + (cb - lumaV) * vibFactor).coerceIn(0f, 1f)

        return Triple(outR, outG, outB)
    }
}
