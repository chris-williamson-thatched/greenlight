package ai.thatched.greenlight.feature.review

import ai.thatched.greenlight.core.designsystem.BrandTokens
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Brand = BrandTokens.Dark

/**
 * Stamp row: hold the button for 600 ms (StampGestureRecognizer arms), then tap Confirm to stamp.
 * Once stamped the whole row turns into the verdict banner. Short presses and double taps never stamp.
 */
@Composable
fun StampConfirmBanner(
    armed: Boolean,
    stampedLabel: String?,
    onPress: () -> Unit,
    onRelease: () -> Unit,
    onConfirm: () -> Unit,
    /** Accessibility click on the hold button: a full hold in one step (Confirm is still required). */
    onHoldAction: () -> Unit = {},
    holdModifier: Modifier = Modifier,
    confirmModifier: Modifier = Modifier
) {
    if (stampedLabel != null) {
        Box(Modifier.background(Color(Brand.accent), RoundedCornerShape(14.dp)).padding(horizontal = 18.dp, vertical = 8.dp)) {
            BasicText(stampedLabel, style = TextStyle(Color(Brand.bg), 30.sp))
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            holdModifier
                .background(Color(if (armed) Brand.highlight else Brand.line), RoundedCornerShape(12.dp))
                .pointerInput(Unit) {
                    detectTapGestures(onPress = {
                        onPress()
                        tryAwaitRelease()
                        onRelease()
                    })
                }
                .semantics(mergeDescendants = true) {
                    role = Role.Button
                    onClick {
                        onHoldAction()
                        true
                    }
                }
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            BasicText(
                if (armed) "Release, then confirm" else "Hold to greenlight",
                style = TextStyle(Color(Brand.ink), 21.sp),
                maxLines = 1,
                softWrap = false
            )
        }
        Box(
            Modifier.padding(start = 10.dp).then(confirmModifier)
                .background(Color(if (armed) Brand.accent else Brand.surface), RoundedCornerShape(12.dp))
                .pointerInput(Unit) { detectTapGestures { onConfirm() } }
                .semantics(mergeDescendants = true) {
                    role = Role.Button
                    onClick {
                        onConfirm()
                        true
                    }
                }
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            BasicText("Confirm", style = TextStyle(Color(if (armed) Brand.bg else Brand.muted), 21.sp), maxLines = 1, softWrap = false)
        }
    }
}
