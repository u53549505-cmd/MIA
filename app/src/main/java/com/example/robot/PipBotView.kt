package com.example.robot

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.ChampagneBlush
import com.example.ui.theme.ChampagneGold
import com.example.ui.theme.ChampagneGoldDeep
import com.example.ui.theme.ChampagneGoldHighlight
import com.example.ui.theme.IceBlueCore
import com.example.ui.theme.IceBlueGlow
import com.example.ui.theme.ObsidianVisorBottom
import com.example.ui.theme.ObsidianVisorTop
import com.example.ui.theme.PearlWhiteBody
import com.example.ui.theme.PearlWhiteHighlight
import com.example.ui.theme.PearlWhiteShade
import com.example.ui.theme.PorcelainRimStroke
import com.example.ui.theme.SkyBlueIris
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.launch

/**
 * Tiny, animated pearl-white robot with champagne-gold accents and glowing blue eyes.
 * Designed to stay crisp over both bright and dark Android apps.
 */
@Composable
fun PipBotView(
  reaction: RobotReaction,
  reactionTrigger: Int,
  isPressed: Boolean,
  dragTiltDegrees: Float,
  modifier: Modifier = Modifier,
  size: Dp = 88.dp,
) {
  val description = stringResource(R.string.robot_content_description)
  val infiniteTransition = rememberInfiniteTransition(label = "pipbot_idle")

  // Gentle weightless hovering motion
  val floatPhase by
    infiniteTransition.animateFloat(
      initialValue = 0f,
      targetValue = 1f,
      animationSpec =
        infiniteRepeatable(
          animation = tween(durationMillis = 2200, easing = FastOutSlowInEasing),
          repeatMode = RepeatMode.Reverse,
        ),
      label = "float_phase",
    )

  // Periodic natural blink every ~3.4s
  val blinkOpenness by
    infiniteTransition.animateFloat(
      initialValue = 1f,
      targetValue = 1f,
      animationSpec =
        infiniteRepeatable(
          animation =
            keyframes {
              durationMillis = 3400
              1f at 0
              1f at 2950
              0.08f at 3080
              1f at 3220
              1f at 3400
            },
          repeatMode = RepeatMode.Restart,
        ),
      label = "blink_openness",
    )

  // Subtle curious eye glance while idling
  val idleLookX by
    infiniteTransition.animateFloat(
      initialValue = 0f,
      targetValue = 0f,
      animationSpec =
        infiniteRepeatable(
          animation =
            keyframes {
              durationMillis = 5200
              0f at 0
              0f at 1400
              1f at 1850
              1f at 2500
              -0.8f at 3100
              -0.8f at 3600
              0f at 4200
              0f at 5200
            },
          repeatMode = RepeatMode.Restart,
        ),
      label = "idle_look_x",
    )

  // Soft chest core & antenna pulse
  val corePulse by
    infiniteTransition.animateFloat(
      initialValue = 0.55f,
      targetValue = 1f,
      animationSpec =
        infiniteRepeatable(
          animation = tween(durationMillis = 1500, easing = FastOutSlowInEasing),
          repeatMode = RepeatMode.Reverse,
        ),
      label = "core_pulse",
    )

  // Gentle breathing pulse for the torso
  val breatheScale by
    infiniteTransition.animateFloat(
      initialValue = 0.985f,
      targetValue = 1.032f,
      animationSpec =
        infiniteRepeatable(
          animation = tween(durationMillis = 2600, easing = FastOutSlowInEasing),
          repeatMode = RepeatMode.Reverse,
        ),
      label = "breathe_scale",
    )

  // Subtle curious head tilt while idling
  val idleHeadTilt by
    infiniteTransition.animateFloat(
      initialValue = -3.5f,
      targetValue = 3.5f,
      animationSpec =
        infiniteRepeatable(
          animation =
            keyframes {
              durationMillis = 6400
              0f at 0
              -3.5f at 1600
              -3.5f at 2400
              3.5f at 4200
              3.5f at 5000
              0f at 6400
            },
          repeatMode = RepeatMode.Restart,
        ),
      label = "idle_head_tilt",
    )

  // Tap & shake reaction animatables
  val bounceY = remember { Animatable(0f) }
  val reactionSpin = remember { Animatable(0f) }
  val headShakeDeg = remember { Animatable(0f) }
  val particleProgress = remember { Animatable(0f) }
  val antennaGlow = remember { Animatable(0f) }
  val startleScale = remember { Animatable(1f) }

  LaunchedEffect(reactionTrigger, reaction) {
    if (reactionTrigger > 0) {
      launch {
        bounceY.snapTo(0f)
        val hopTarget = if (reaction == RobotReaction.SURPRISED) -1.55f else -1f
        bounceY.animateTo(
          targetValue = hopTarget,
          animationSpec = spring(dampingRatio = 0.42f, stiffness = Spring.StiffnessMedium),
        )
        bounceY.animateTo(
          targetValue = 0f,
          animationSpec = spring(dampingRatio = 0.48f, stiffness = Spring.StiffnessMediumLow),
        )
      }
      launch {
        antennaGlow.snapTo(1f)
        antennaGlow.animateTo(0f, tween(durationMillis = 950, easing = FastOutSlowInEasing))
      }
      launch {
        particleProgress.snapTo(0f)
        particleProgress.animateTo(1f, tween(durationMillis = 900, easing = FastOutSlowInEasing))
      }
      if (reaction == RobotReaction.SURPRISED) {
        launch {
          startleScale.snapTo(0.88f)
          startleScale.animateTo(
            targetValue = 1.14f,
            animationSpec = spring(dampingRatio = 0.42f, stiffness = Spring.StiffnessHigh),
          )
          startleScale.animateTo(
            targetValue = 1f,
            animationSpec = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium),
          )
        }
        launch {
          headShakeDeg.snapTo(0f)
          headShakeDeg.animateTo(
            targetValue = 0f,
            animationSpec =
              keyframes {
                durationMillis = 420
                0f at 0
                -10f at 80
                10f at 180
                -6f at 290
                0f at 420
              },
          )
        }
      }
      if (reaction == RobotReaction.EXCITED) {
        launch {
          reactionSpin.snapTo(0f)
          reactionSpin.animateTo(
            targetValue = 360f,
            animationSpec = tween(durationMillis = 520, easing = FastOutSlowInEasing),
          )
          reactionSpin.snapTo(0f)
        }
      }
      if (reaction == RobotReaction.AGITATED) {
        launch {
          headShakeDeg.snapTo(0f)
          headShakeDeg.animateTo(
            targetValue = 0f,
            animationSpec =
              keyframes {
                durationMillis = 1150
                0f at 0
                -26f at 70
                26f at 140
                -25f at 210
                25f at 280
                -22f at 360
                22f at 440
                -19f at 530
                18f at 620
                -14f at 720
                13f at 820
                -8f at 930
                5f at 1040
                0f at 1150
              },
          )
        }
      }
      if (reaction == RobotReaction.DIZZY) {
        launch {
          headShakeDeg.snapTo(0f)
          headShakeDeg.animateTo(
            targetValue = 0f,
            animationSpec =
              keyframes {
                durationMillis = 820
                0f at 0
                -22f at 90
                22f at 190
                -19f at 290
                19f at 390
                -13f at 490
                11f at 590
                -5f at 690
                0f at 820
              },
          )
        }
      }
    }
  }

  // Tactile press squash & drag lean
  val pressScaleX by
    animateFloatAsState(
      targetValue = if (isPressed) 1.08f else 1f,
      animationSpec = spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMedium),
      label = "press_scale_x",
    )
  val pressScaleY by
    animateFloatAsState(
      targetValue = if (isPressed) 0.91f else 1f,
      animationSpec = spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMedium),
      label = "press_scale_y",
    )
  val smoothDragTilt by
    animateFloatAsState(
      targetValue = dragTiltDegrees.coerceIn(-14f, 14f),
      animationSpec = spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMediumLow),
      label = "drag_tilt",
    )
  val headReactionTilt by
    animateFloatAsState(
      targetValue =
        when (reaction) {
          RobotReaction.CURIOUS -> -12f
          RobotReaction.WINK -> 8f
          RobotReaction.HAPPY -> 4f
          RobotReaction.SURPRISED -> -6f
          RobotReaction.AGITATED -> 0f
          else -> idleHeadTilt
        },
      animationSpec = spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMediumLow),
      label = "head_tilt",
    )

  Box(
    modifier =
      modifier
        .size(width = size, height = size * 1.15f)
        .testTag("pipbot_avatar")
        .semantics { contentDescription = description },
    contentAlignment = Alignment.Center,
  ) {
    Canvas(modifier = Modifier.fillMaxSize()) {
      val w = this.size.width
      val h = this.size.height
      val hoverDy = (floatPhase - 0.5f) * h * 0.055f
      val tapJumpDy = bounceY.value * h * 0.11f
      val totalDy = hoverDy + tapJumpDy

      // Soft ambient ground shadow so the white robot pops over bright or dark screens
      val shadowScale = (1f - floatPhase * 0.14f + bounceY.value * 0.2f).coerceIn(0.55f, 1.08f)
      drawOval(
        brush =
          Brush.radialGradient(
            colors = listOf(Color(0x55060910), Color(0x00060910)),
            center = Offset(w * 0.5f, h * 0.915f),
            radius = w * 0.28f * shadowScale,
          ),
        topLeft = Offset(w * 0.5f - w * 0.25f * shadowScale, h * 0.875f),
        size = Size(w * 0.50f * shadowScale, h * 0.08f * shadowScale),
      )

      // Tap sparkle / exclamation / agitation burst above the antennas
      if (particleProgress.value in 0.01f..0.99f) {
        drawTapParticles(
          progress = particleProgress.value,
          reaction = reaction,
          center = Offset(w * 0.5f, h * 0.16f + totalDy),
          spread = w * 0.34f,
        )
      }

      // Main animated robot transform
      withTransform({
        translate(left = headShakeDeg.value * 0.55f, top = totalDy)
        rotate(
          degrees = smoothDragTilt + reactionSpin.value + headShakeDeg.value * 0.38f,
          pivot = Offset(w * 0.5f, h * 0.56f),
        )
        scale(
          scaleX = pressScaleX * breatheScale * startleScale.value,
          scaleY =
            pressScaleY *
              (2f - breatheScale * 0.99f).coerceIn(0.97f, 1.03f) *
              startleScale.value,
          pivot = Offset(w * 0.5f, h * 0.78f),
        )
      }) {
        drawRobotBodyAndArms(
          w = w,
          h = h,
          floatPhase = floatPhase,
          corePulse = corePulse,
          reaction = reaction,
          bounceFactor = -bounceY.value,
          shakeDeg = headShakeDeg.value,
        )

        // Head with independent gentle breathing offset, tilt, and shake-reaction oscillation
        withTransform({
          translate(left = 0f, top = (breatheScale - 1f) * -h * 0.35f)
          rotate(
            degrees = headReactionTilt + headShakeDeg.value,
            pivot = Offset(w * 0.5f, h * 0.55f),
          )
        }) {
          drawRobotHeadAndEyes(
            w = w,
            h = h,
            reaction = reaction,
            blinkOpenness = blinkOpenness,
            idleLookX = idleLookX,
            antennaGlowBoost = antennaGlow.value,
            corePulse = corePulse,
          )
        }
      }
    }
  }
}

private fun DrawScope.drawRobotBodyAndArms(
  w: Float,
  h: Float,
  floatPhase: Float,
  corePulse: Float,
  reaction: RobotReaction,
  bounceFactor: Float,
  shakeDeg: Float,
) {
  val bodyLeft = w * 0.31f
  val bodyTop = h * 0.54f
  val bodyW = w * 0.38f
  val bodyH = h * 0.285f

  val armWaveAngle =
    when (reaction) {
      RobotReaction.SURPRISED -> 48f + bounceFactor * 16f
      RobotReaction.AGITATED -> 34f + shakeDeg * 1.35f
      RobotReaction.HAPPY,
      RobotReaction.EXCITED -> 26f + bounceFactor * 22f
      RobotReaction.WINK -> 18f
      else -> (floatPhase - 0.5f) * 8f
    }

  // Left & Right tiny floating arms
  drawArm(
    pivot = Offset(w * 0.305f, h * 0.61f),
    armW = w * 0.088f,
    armH = h * 0.165f,
    angleDeg = 16f + armWaveAngle,
    isLeft = true,
  )
  drawArm(
    pivot = Offset(w * 0.695f, h * 0.61f),
    armW = w * 0.088f,
    armH = h * 0.165f,
    angleDeg = -16f - armWaveAngle,
    isLeft = false,
  )

  // Pearl-white ovoid torso
  val torsoBrush =
    Brush.linearGradient(
      colors = listOf(PearlWhiteHighlight, PearlWhiteBody, PearlWhiteShade),
      start = Offset(bodyLeft, bodyTop),
      end = Offset(bodyLeft + bodyW, bodyTop + bodyH),
    )
  drawRoundRect(
    brush = torsoBrush,
    topLeft = Offset(bodyLeft, bodyTop),
    size = Size(bodyW, bodyH),
    cornerRadius = CornerRadius(bodyW * 0.48f, bodyH * 0.54f),
  )
  drawRoundRect(
    color = PorcelainRimStroke,
    topLeft = Offset(bodyLeft, bodyTop),
    size = Size(bodyW, bodyH),
    cornerRadius = CornerRadius(bodyW * 0.48f, bodyH * 0.54f),
    style = Stroke(width = w * 0.011f),
  )

  // Champagne-gold collar bib & crest
  val goldBrush =
    Brush.linearGradient(
      colors = listOf(ChampagneGoldHighlight, ChampagneGold, ChampagneGoldDeep),
      start = Offset(w * 0.34f, h * 0.53f),
      end = Offset(w * 0.66f, h * 0.65f),
    )

  val collarPath =
    Path().apply {
      moveTo(w * 0.34f, h * 0.555f)
      quadraticTo(w * 0.50f, h * 0.605f, w * 0.66f, h * 0.555f)
      lineTo(w * 0.625f, h * 0.592f)
      quadraticTo(w * 0.56f, h * 0.605f, w * 0.545f, h * 0.635f)
      quadraticTo(w * 0.50f, h * 0.662f, w * 0.455f, h * 0.635f)
      quadraticTo(w * 0.44f, h * 0.605f, w * 0.375f, h * 0.592f)
      close()
    }
  drawPath(path = collarPath, brush = goldBrush)
  drawPath(
    path = collarPath,
    color = ChampagneGoldDeep.copy(alpha = 0.55f),
    style = Stroke(width = w * 0.007f, join = StrokeJoin.Round),
  )

  // Luminous miniature blue heart/core jewel on chest crest
  val jewelCenter = Offset(w * 0.50f, h * 0.622f)
  drawCircle(
    color = IceBlueGlow.copy(alpha = 0.45f * corePulse),
    radius = w * 0.032f,
    center = jewelCenter,
  )
  drawCircle(
    color = SkyBlueIris,
    radius = w * 0.017f,
    center = jewelCenter,
  )
  drawCircle(
    color = IceBlueCore,
    radius = w * 0.008f,
    center = jewelCenter - Offset(w * 0.004f, w * 0.004f),
  )
}

private fun DrawScope.drawArm(
  pivot: Offset,
  armW: Float,
  armH: Float,
  angleDeg: Float,
  isLeft: Boolean,
) {
  withTransform({
    rotate(degrees = angleDeg, pivot = pivot)
  }) {
    val left = if (isLeft) pivot.x - armW * 0.78f else pivot.x - armW * 0.22f
    val top = pivot.y - armH * 0.12f

    // Champagne-gold shoulder joint dot
    drawCircle(
      brush =
        Brush.linearGradient(
          colors = listOf(ChampagneGoldHighlight, ChampagneGoldDeep),
          start = pivot - Offset(armW * 0.3f, armW * 0.3f),
          end = pivot + Offset(armW * 0.3f, armW * 0.3f),
        ),
      radius = armW * 0.36f,
      center = pivot,
    )

    // Pearl-white arm pill
    drawRoundRect(
      brush =
        Brush.linearGradient(
          colors = listOf(PearlWhiteHighlight, PearlWhiteBody, PearlWhiteShade),
          start = Offset(left, top),
          end = Offset(left + armW, top + armH),
        ),
      topLeft = Offset(left, top),
      size = Size(armW, armH),
      cornerRadius = CornerRadius(armW * 0.5f, armW * 0.5f),
    )
    drawRoundRect(
      color = PorcelainRimStroke,
      topLeft = Offset(left, top),
      size = Size(armW, armH),
      cornerRadius = CornerRadius(armW * 0.5f, armW * 0.5f),
      style = Stroke(width = armW * 0.11f),
    )

    // Champagne-gold wrist cuff
    val cuffTop = top + armH * 0.66f
    drawRoundRect(
      brush =
        Brush.horizontalGradient(
          colors = listOf(ChampagneGold, ChampagneGoldHighlight, ChampagneGoldDeep),
          startX = left,
          endX = left + armW,
        ),
      topLeft = Offset(left - armW * 0.04f, cuffTop),
      size = Size(armW * 1.08f, armH * 0.16f),
      cornerRadius = CornerRadius(armW * 0.3f, armW * 0.3f),
    )
  }
}

private fun DrawScope.drawRobotHeadAndEyes(
  w: Float,
  h: Float,
  reaction: RobotReaction,
  blinkOpenness: Float,
  idleLookX: Float,
  antennaGlowBoost: Float,
  corePulse: Float,
) {
  val goldBrush =
    Brush.linearGradient(
      colors = listOf(ChampagneGoldHighlight, ChampagneGold, ChampagneGoldDeep),
      start = Offset(w * 0.25f, h * 0.15f),
      end = Offset(w * 0.75f, h * 0.55f),
    )

  // Dual angled champagne-gold antennas
  val leftBase = Offset(w * 0.335f, h * 0.275f)
  val leftTip = Offset(w * 0.255f, h * 0.165f)
  val rightBase = Offset(w * 0.665f, h * 0.275f)
  val rightTip = Offset(w * 0.745f, h * 0.165f)

  listOf(leftBase to leftTip, rightBase to rightTip).forEach { (base, tip) ->
    drawLine(
      brush = goldBrush,
      start = base,
      end = tip,
      strokeWidth = w * 0.030f,
      cap = StrokeCap.Round,
    )
    drawCircle(
      brush = goldBrush,
      radius = w * 0.028f,
      center = base,
    )
    val tipGlowAlpha = (0.18f * corePulse + 0.55f * antennaGlowBoost).coerceIn(0f, 0.85f)
    drawCircle(
      color = ChampagneGoldHighlight.copy(alpha = tipGlowAlpha),
      radius = w * (0.062f + 0.025f * antennaGlowBoost),
      center = tip,
    )
    drawCircle(
      brush =
        Brush.radialGradient(
          colors = listOf(ChampagneGoldHighlight, ChampagneGold, ChampagneGoldDeep),
          center = tip - Offset(w * 0.01f, w * 0.01f),
          radius = w * 0.044f,
        ),
      radius = w * 0.036f,
      center = tip,
    )
  }

  // Sculpted champagne-gold ear pods
  val earW = w * 0.072f
  val earH = h * 0.155f
  val earTop = h * 0.325f
  listOf(w * 0.168f, w * 0.760f).forEach { earLeft ->
    drawRoundRect(
      brush = goldBrush,
      topLeft = Offset(earLeft, earTop),
      size = Size(earW, earH),
      cornerRadius = CornerRadius(earW * 0.48f, earW * 0.48f),
    )
    drawRoundRect(
      color = ChampagneGoldDeep.copy(alpha = 0.55f),
      topLeft = Offset(earLeft, earTop),
      size = Size(earW, earH),
      cornerRadius = CornerRadius(earW * 0.48f, earW * 0.48f),
      style = Stroke(width = w * 0.008f),
    )
  }

  // Pearl-white domed head shell
  val headLeft = w * 0.215f
  val headTop = h * 0.228f
  val headW = w * 0.57f
  val headH = h * 0.352f

  drawRoundRect(
    brush =
      Brush.linearGradient(
        colors = listOf(PearlWhiteHighlight, PearlWhiteBody, PearlWhiteShade),
        start = Offset(headLeft, headTop),
        end = Offset(headLeft + headW * 0.75f, headTop + headH),
      ),
    topLeft = Offset(headLeft, headTop),
    size = Size(headW, headH),
    cornerRadius = CornerRadius(headW * 0.46f, headH * 0.48f),
  )
  drawRoundRect(
    color = PorcelainRimStroke,
    topLeft = Offset(headLeft, headTop),
    size = Size(headW, headH),
    cornerRadius = CornerRadius(headW * 0.46f, headH * 0.48f),
    style = Stroke(width = w * 0.011f),
  )

  // Glossy pearl top-left head specular sheen
  drawOval(
    color = Color.White.copy(alpha = 0.75f),
    topLeft = Offset(w * 0.34f, h * 0.248f),
    size = Size(w * 0.22f, h * 0.036f),
  )

  // Deep obsidian visor screen with thin champagne-gold inner bezel
  val visorLeft = w * 0.272f
  val visorTop = h * 0.296f
  val visorW = w * 0.456f
  val visorH = h * 0.236f

  drawRoundRect(
    brush =
      Brush.verticalGradient(
        colors = listOf(ObsidianVisorTop, ObsidianVisorBottom),
        startY = visorTop,
        endY = visorTop + visorH,
      ),
    topLeft = Offset(visorLeft, visorTop),
    size = Size(visorW, visorH),
    cornerRadius = CornerRadius(visorW * 0.34f, visorH * 0.42f),
  )
  drawRoundRect(
    brush = goldBrush,
    topLeft = Offset(visorLeft, visorTop),
    size = Size(visorW, visorH),
    cornerRadius = CornerRadius(visorW * 0.34f, visorH * 0.42f),
    style = Stroke(width = w * 0.012f),
  )

  // Subtle curved glass reflection inside visor
  drawOval(
    color = Color.White.copy(alpha = 0.11f),
    topLeft = Offset(visorLeft + visorW * 0.15f, visorTop + visorH * 0.08f),
    size = Size(visorW * 0.48f, visorH * 0.18f),
  )

  // Expressive blue eyes
  val lookShiftX = if (reaction == RobotReaction.IDLE) idleLookX * w * 0.018f else 0f
  val leftEyeCenter = Offset(w * 0.415f + lookShiftX, h * 0.412f)
  val rightEyeCenter = Offset(w * 0.585f + lookShiftX, h * 0.412f)
  val eyeBaseRadius = w * 0.056f

  when (reaction) {
    RobotReaction.HAPPY -> {
      drawHappyEyeArc(leftEyeCenter, eyeBaseRadius * 1.05f)
      drawHappyEyeArc(rightEyeCenter, eyeBaseRadius * 1.05f)
      drawCircle(
        color = ChampagneBlush.copy(alpha = 0.45f),
        radius = w * 0.025f,
        center = Offset(w * 0.342f, h * 0.468f),
      )
      drawCircle(
        color = ChampagneBlush.copy(alpha = 0.45f),
        radius = w * 0.025f,
        center = Offset(w * 0.658f, h * 0.468f),
      )
    }

    RobotReaction.WINK -> {
      drawHappyEyeArc(leftEyeCenter, eyeBaseRadius * 1.0f)
      drawGlowingBlueEye(rightEyeCenter, eyeBaseRadius * 1.08f, openness = 1f)
    }

    RobotReaction.HEART -> {
      drawBlueHeartEye(leftEyeCenter, eyeBaseRadius * 1.25f)
      drawBlueHeartEye(rightEyeCenter, eyeBaseRadius * 1.25f)
    }

    RobotReaction.EXCITED -> {
      drawGlowingBlueEye(leftEyeCenter, eyeBaseRadius * 1.15f, openness = 1f)
      drawGlowingBlueEye(rightEyeCenter, eyeBaseRadius * 1.15f, openness = 1f)
    }

    RobotReaction.CURIOUS -> {
      drawGlowingBlueEye(leftEyeCenter, eyeBaseRadius * 0.85f, openness = 0.82f)
      drawGlowingBlueEye(rightEyeCenter, eyeBaseRadius * 1.18f, openness = 1f)
    }

    RobotReaction.SURPRISED -> {
      drawSurprisedEye(leftEyeCenter, eyeBaseRadius * 1.28f)
      drawSurprisedEye(rightEyeCenter, eyeBaseRadius * 1.28f)
    }

    RobotReaction.AGITATED -> {
      drawAgitatedEye(leftEyeCenter, eyeBaseRadius * 1.12f, isLeft = true)
      drawAgitatedEye(rightEyeCenter, eyeBaseRadius * 1.12f, isLeft = false)
      drawCircle(
        color = ChampagneBlush.copy(alpha = 0.62f),
        radius = w * 0.028f,
        center = Offset(w * 0.342f, h * 0.468f),
      )
      drawCircle(
        color = ChampagneBlush.copy(alpha = 0.62f),
        radius = w * 0.028f,
        center = Offset(w * 0.658f, h * 0.468f),
      )
    }

    RobotReaction.DIZZY -> {
      drawDizzyEye(leftEyeCenter, eyeBaseRadius * 1.08f)
      drawDizzyEye(rightEyeCenter, eyeBaseRadius * 1.08f)
      drawCircle(
        color = ChampagneBlush.copy(alpha = 0.45f),
        radius = w * 0.025f,
        center = Offset(w * 0.342f, h * 0.468f),
      )
      drawCircle(
        color = ChampagneBlush.copy(alpha = 0.45f),
        radius = w * 0.025f,
        center = Offset(w * 0.658f, h * 0.468f),
      )
    }

    RobotReaction.IDLE -> {
      drawGlowingBlueEye(leftEyeCenter, eyeBaseRadius, openness = blinkOpenness)
      drawGlowingBlueEye(rightEyeCenter, eyeBaseRadius, openness = blinkOpenness)
    }
  }
}

private fun DrawScope.drawSurprisedEye(center: Offset, radius: Float) {
  // Wide startled outer halo
  drawCircle(
    brush =
      Brush.radialGradient(
        colors = listOf(IceBlueGlow.copy(alpha = 0.7f), IceBlueGlow.copy(alpha = 0f)),
        center = center,
        radius = radius * 1.75f,
      ),
    radius = radius * 1.65f,
    center = center,
  )
  // Wide circular eye ring
  drawCircle(
    brush =
      Brush.radialGradient(
        colors = listOf(IceBlueCore, SkyBlueIris, IceBlueGlow),
        center = center,
        radius = radius,
      ),
    radius = radius,
    center = center,
  )
  // Tiny contracted shock pupil
  drawCircle(
    color = ObsidianVisorBottom,
    radius = radius * 0.30f,
    center = center,
  )
  // Bright pinpoint highlight
  drawCircle(
    color = Color.White,
    radius = radius * 0.16f,
    center = Offset(center.x - radius * 0.25f, center.y - radius * 0.25f),
  )
}

private fun DrawScope.drawAgitatedEye(center: Offset, radius: Float, isLeft: Boolean) {
  // Intense glowing cyan/amber-rimmed eye + furrowed angry V brow
  drawCircle(
    brush =
      Brush.radialGradient(
        colors = listOf(IceBlueGlow.copy(alpha = 0.65f), IceBlueGlow.copy(alpha = 0f)),
        center = center,
        radius = radius * 1.7f,
      ),
    radius = radius * 1.5f,
    center = center,
  )
  drawOval(
    brush =
      Brush.radialGradient(
        colors = listOf(IceBlueCore, SkyBlueIris, IceBlueGlow),
        center = center,
        radius = radius,
      ),
    topLeft = Offset(center.x - radius * 0.95f, center.y - radius * 0.72f),
    size = Size(radius * 1.9f, radius * 1.44f),
  )
  // Sharp furrowed V-brow cutting down toward nose bridge
  val startX = if (isLeft) center.x - radius * 1.05f else center.x + radius * 1.05f
  val endX = if (isLeft) center.x + radius * 0.85f else center.x - radius * 0.85f
  drawLine(
    color = ChampagneGoldHighlight,
    start = Offset(startX, center.y - radius * 1.05f),
    end = Offset(endX, center.y - radius * 0.40f),
    strokeWidth = radius * 0.34f,
    cap = StrokeCap.Round,
  )
}

private fun DrawScope.drawDizzyEye(center: Offset, radius: Float) {
  drawCircle(
    brush =
      Brush.radialGradient(
        colors = listOf(IceBlueGlow.copy(alpha = 0.48f), IceBlueGlow.copy(alpha = 0f)),
        center = center,
        radius = radius * 1.75f,
      ),
    radius = radius * 1.6f,
    center = center,
  )
  val r = radius * 0.82f
  drawLine(
    color = IceBlueCore,
    start = Offset(center.x - r, center.y - r),
    end = Offset(center.x + r, center.y + r),
    strokeWidth = radius * 0.34f,
    cap = StrokeCap.Round,
  )
  drawLine(
    color = IceBlueCore,
    start = Offset(center.x - r, center.y + r),
    end = Offset(center.x + r, center.y - r),
    strokeWidth = radius * 0.34f,
    cap = StrokeCap.Round,
  )
}

private fun DrawScope.drawGlowingBlueEye(center: Offset, radius: Float, openness: Float) {
  val rx = radius * (if (openness < 0.25f) 1.15f else 1.0f)
  val ry = (radius * 1.12f * openness).coerceAtLeast(radius * 0.16f)

  drawOval(
    brush =
      Brush.radialGradient(
        colors = listOf(IceBlueGlow.copy(alpha = 0.55f), IceBlueGlow.copy(alpha = 0f)),
        center = center,
        radius = rx * 1.85f,
      ),
    topLeft = Offset(center.x - rx * 1.7f, center.y - ry * 1.7f),
    size = Size(rx * 3.4f, ry * 3.4f),
  )

  drawOval(
    brush =
      Brush.radialGradient(
        colors = listOf(IceBlueCore, SkyBlueIris, IceBlueGlow),
        center = center - Offset(rx * 0.18f, ry * 0.18f),
        radius = rx * 1.3f,
      ),
    topLeft = Offset(center.x - rx, center.y - ry),
    size = Size(rx * 2f, ry * 2f),
  )

  if (openness > 0.4f) {
    drawCircle(
      color = Color.White.copy(alpha = 0.9f),
      radius = rx * 0.30f,
      center = Offset(center.x - rx * 0.32f, center.y - ry * 0.32f),
    )
  }
}

private fun DrawScope.drawHappyEyeArc(center: Offset, radius: Float) {
  val arcPath =
    Path().apply {
      moveTo(center.x - radius, center.y + radius * 0.15f)
      quadraticTo(center.x, center.y - radius * 0.95f, center.x + radius, center.y + radius * 0.15f)
    }
  drawPath(
    path = arcPath,
    color = IceBlueGlow.copy(alpha = 0.45f),
    style = Stroke(width = radius * 0.72f, cap = StrokeCap.Round),
  )
  drawPath(
    path = arcPath,
    color = IceBlueCore,
    style = Stroke(width = radius * 0.36f, cap = StrokeCap.Round),
  )
}

private fun DrawScope.drawBlueHeartEye(center: Offset, size: Float) {
  val heartPath =
    Path().apply {
      val topY = center.y - size * 0.32f
      moveTo(center.x, center.y + size * 0.85f)
      cubicTo(
        center.x - size * 1.35f,
        center.y + size * 0.05f,
        center.x - size * 0.95f,
        topY - size * 0.68f,
        center.x,
        topY + size * 0.08f,
      )
      cubicTo(
        center.x + size * 0.95f,
        topY - size * 0.68f,
        center.x + size * 1.35f,
        center.y + size * 0.05f,
        center.x,
        center.y + size * 0.85f,
      )
      close()
    }
  drawPath(
    path = heartPath,
    color = IceBlueGlow.copy(alpha = 0.45f),
    style = Stroke(width = size * 0.35f, join = StrokeJoin.Round),
  )
  drawPath(
    path = heartPath,
    brush =
      Brush.verticalGradient(
        colors = listOf(IceBlueCore, SkyBlueIris, IceBlueGlow),
        startY = center.y - size,
        endY = center.y + size,
      ),
  )
}

private fun DrawScope.drawTapParticles(
  progress: Float,
  reaction: RobotReaction,
  center: Offset,
  spread: Float,
) {
  val alpha = (1f - progress).coerceIn(0f, 1f)

  if (reaction == RobotReaction.SURPRISED) {
    // Exclamation burst ("!") above head
    val riseY = center.y - spread * (0.12f + progress * 0.25f)
    val strokeW = spread * 0.14f
    drawLine(
      color = ChampagneGoldHighlight.copy(alpha = alpha),
      start = Offset(center.x, riseY - spread * 0.32f),
      end = Offset(center.x, riseY + spread * 0.02f),
      strokeWidth = strokeW,
      cap = StrokeCap.Round,
    )
    drawCircle(
      color = IceBlueGlow.copy(alpha = alpha),
      radius = strokeW * 0.58f,
      center = Offset(center.x, riseY + spread * 0.20f),
    )
    return
  }

  val angles = listOf(-130f, -100f, -80f, -50f)
  angles.forEachIndexed { index, angleDeg ->
    val rad = angleDeg * (PI / 180.0)
    val dist = spread * (0.28f + progress * (0.65f + (index % 2) * 0.22f))
    val px = center.x + (cos(rad) * dist).toFloat()
    val py = center.y + (sin(rad) * dist).toFloat()
    val r = spread * 0.09f * (1f - progress * 0.45f)

    val color =
      when {
        reaction == RobotReaction.AGITATED && index % 2 == 0 -> Color(0xFFF59E0B)
        reaction == RobotReaction.HEART && index % 2 == 0 -> SkyBlueIris
        index % 2 == 0 -> ChampagneGoldHighlight
        else -> IceBlueGlow
      }.copy(alpha = alpha)

    val star =
      Path().apply {
        moveTo(px, py - r * 1.5f)
        lineTo(px + r * 0.45f, py - r * 0.45f)
        lineTo(px + r * 1.5f, py)
        lineTo(px + r * 0.45f, py + r * 0.45f)
        lineTo(px, py + r * 1.5f)
        lineTo(px - r * 0.45f, py + r * 0.45f)
        lineTo(px - r * 1.5f, py)
        lineTo(px - r * 0.45f, py - r * 0.45f)
        close()
      }
    drawPath(path = star, color = color)
  }
}
