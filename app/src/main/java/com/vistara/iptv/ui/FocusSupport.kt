package com.vistara.iptv.ui

import androidx.compose.foundation.border
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

/** Visible ring while this element, or anything inside it, has focus. Remotes need to see where they are. */
fun Modifier.focusRing(shape: Shape, color: Color = Color.White): Modifier = composed {
    var focused by remember { mutableStateOf(false) }
    this
        .onFocusChanged { focused = it.hasFocus }
        .then(if (focused) Modifier.border(3.dp, color, shape) else Modifier)
}

/** Which card should hold focus when the list appears. Pure Kotlin, JVM-testable. */
object ListFocus {
    /** Index of [restoreKey] in [keys] when it still exists, otherwise the first card, otherwise none. */
    fun targetIndex(keys: List<String>, restoreKey: String?): Int? {
        if (keys.isEmpty()) return null
        if (restoreKey != null) {
            val index = keys.indexOf(restoreKey)
            if (index >= 0) return index
        }
        return 0
    }
}
