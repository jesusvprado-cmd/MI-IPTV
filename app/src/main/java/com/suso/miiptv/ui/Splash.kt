package com.suso.miiptv.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Verde del logo y del nombre: siempre el mismo, no cambia con el foco ni con la pantalla. */
val BRAND_GREEN = Color(0xFF8FE27C)

val GoldBrush = Brush.linearGradient(listOf(Color(0xFFD6FBCB), Color(0xFF8EDB7E)))

/** Marca de la app: rodaja de pepino (aro y 8 semillas). [ring] de 0 a 1 dibuja el aro poco a poco. */
@Composable
fun BrandMark(size: Dp, ring: Float = 1f, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        val s = this.size.width
        // Verde fijo y algo más saturado: se ve verde sobre cualquier fondo (con el pastel, en pantallas grises parecía blanco).
        val green = BRAND_GREEN
        val stroke = s * 0.075f
        val r = s * 0.42f
        drawArc(
            green, startAngle = -90f, sweepAngle = 360f * ring, useCenter = false,
            topLeft = Offset(s / 2 - r, s / 2 - r),
            size = androidx.compose.ui.geometry.Size(r * 2, r * 2),
            style = Stroke(stroke, cap = StrokeCap.Round),
        )
        // Semillas: 8 gotas alrededor del centro, que aparecen con el aro.
        val a = ring.coerceIn(0f, 1f)
        val sw = s * 0.052f
        val sh = s * 0.105f
        for (i in 0 until 8) {
            rotate(i * 45f, Offset(s / 2, s / 2)) {
                drawOval(
                    green.copy(alpha = a),
                    topLeft = Offset(s / 2 - sw / 2, s / 2 - s * 0.145f - sh / 2),
                    size = androidx.compose.ui.geometry.Size(sw, sh),
                )
            }
        }
    }
}

/** «Pepino IPTV»: «Pepino» en blanco e «IPTV» en verde pepino claro. */
fun BrandName() = androidx.compose.ui.text.buildAnnotatedString {
    pushStyle(androidx.compose.ui.text.SpanStyle(color = Color.White))
    append("Pepino ")
    pop()
    pushStyle(androidx.compose.ui.text.SpanStyle(color = BRAND_GREEN))
    append("IPTV")
    pop()
}

private var splashShown = false

/**
 * Pantalla de arranque (solo la primera vez que se abre la app en cada sesión): el logo y el nombre sobre el fondo
 * liso, sin lema, sin barra de carga y sin animaciones; al final solo se desvanece.
 */
@Composable
fun SplashOverlay() {
    val firstTime = remember { !splashShown }
    if (!firstTime) return
    var visible by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        delay(1200)
        splashShown = true
        visible = false
    }
    AnimatedVisibility(visible = visible, enter = androidx.compose.animation.EnterTransition.None, exit = fadeOut(tween(300))) {
        Box(
            Modifier
                .fillMaxSize()
                .background(C.bg),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                BrandMark(120.dp)
                Spacer(Modifier.height(26.dp))
                Text(BrandName(), color = Color.White, fontSize = 40.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}
