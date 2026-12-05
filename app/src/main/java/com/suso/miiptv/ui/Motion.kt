package com.suso.miiptv.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp

/** Duraciones comunes de las animaciones de la interfaz. */
object Motion {
    const val FOCUS_MS = 220
    const val SCROLL_MS = 520
    const val FADE_MS = 260

    /**
     * Pausa al pasar el cursor por una sección o categoría antes de abrirla (para poder pasar de largo).
     * La misma en el menú de arriba, en las categorías, en la Guía y en Ajustes (antes: 260, 400, 350 y 180 ms).
     */
    const val DWELL_MS = 300L

    fun <T> focusSpec(): AnimationSpec<T> = tween(FOCUS_MS, easing = FastOutSlowInEasing)
}

/**
 * Desplazamiento de las listas al moverse con el mando: el elemento con el foco se coloca
 * a un 30 % del borde y la lista se desliza suavemente hasta él (como en Android TV).
 */
@OptIn(ExperimentalFoundationApi::class)
val TvBringIntoView = object : BringIntoViewSpec {
    // Curva suave (arranca y frena con delicadeza) para que los desplazamientos no se noten bruscos.
    override val scrollAnimationSpec: AnimationSpec<Float> = tween(Motion.SCROLL_MS, easing = CubicBezierEasing(0.22f, 0.61f, 0.36f, 1f))

    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val target = containerSize * 0.3f
        val available = containerSize - target
        val leading = if (size <= containerSize && available < size) containerSize - size else target
        return offset - leading
    }
}

/**
 * Filas de Inicio: como [TvBringIntoView], pero sin pedir más desplazamiento del que la fila tiene. Cerca del principio
 * o del final la fila no puede colocar la carátula al 30 %: antes la animación chocaba contra el borde a media
 * velocidad y el movimiento se notaba brusco (p. ej. al volver de la 3.ª carátula a la 2.ª). Ahora frena suave.
 */
@OptIn(ExperimentalFoundationApi::class)
fun rowBringIntoView(state: androidx.compose.foundation.lazy.LazyListState): BringIntoViewSpec = object : BringIntoViewSpec {
    override val scrollAnimationSpec: AnimationSpec<Float> = TvBringIntoView.scrollAnimationSpec

    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val want = TvBringIntoView.calculateScrollDistance(offset, size, containerSize)
        val info = state.layoutInfo
        val vis = info.visibleItemsInfo
        if (vis.isEmpty()) return want
        // Tamaño de cada elemento (en una fila de Inicio son todos iguales) y hueco entre ellos.
        val step = (vis.first().size + info.mainAxisItemSpacing).toFloat()
        val scrolled = state.firstVisibleItemIndex * step + state.firstVisibleItemScrollOffset
        val total = info.totalItemsCount * step - info.mainAxisItemSpacing + info.beforeContentPadding + info.afterContentPadding
        val remaining = (total - (info.viewportEndOffset - info.viewportStartOffset) - scrolled).coerceAtLeast(0f)
        return want.coerceIn(-scrolled, remaining)
    }
}

/** Aparición suave (fundido y pequeño deslizamiento) cada vez que cambia [key]. */
@Composable
fun Modifier.fadeInOnChange(key: Any?): Modifier {
    val a = remember(key) { Animatable(0f) }
    LaunchedEffect(key) {
        a.animateTo(1f, tween(Motion.FADE_MS, easing = FastOutSlowInEasing))
    }
    val shift = with(LocalDensity.current) { 14.dp.toPx() }
    return this.graphicsLayer {
        alpha = a.value
        translationY = (1f - a.value) * shift
        // Funde cada carátula al dibujarla, sin pintar la cuadrícula entera en una imagen aparte (caro en la Mi Box).
        if (com.suso.miiptv.data.Perf.light) compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha
    }
}

/**
 * Cuadrículas (Películas, Series, canales): mientras la tarjeta se ve entera no se mueve nada;
 * al llegar al borde se desplaza solo lo justo, con un margen, y con la curva suave.
 */
@OptIn(ExperimentalFoundationApi::class)
val RevealBringIntoView = object : BringIntoViewSpec {
    override val scrollAnimationSpec: AnimationSpec<Float> = TvBringIntoView.scrollAnimationSpec

    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val margin = (containerSize * 0.14f).coerceAtMost(containerSize - size).coerceAtLeast(0f)
        return when {
            offset < margin -> offset - margin
            offset + size > containerSize - margin -> offset + size - (containerSize - margin)
            else -> 0f
        }
    }
}
