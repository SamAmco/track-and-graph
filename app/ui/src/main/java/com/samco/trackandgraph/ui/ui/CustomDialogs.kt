/*
 *  This file is part of Track & Graph
 *
 *  Track & Graph is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 *
 *  Track & Graph is distributed in the hope that it will be useful,
 *  but WITHOUT ANY WARRANTY; without even the implied warranty of
 *  MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *  GNU General Public License for more details.
 *
 *  You should have received a copy of the GNU General Public License
 *  along with Track & Graph.  If not, see <https://www.gnu.org/licenses/>.
 */
package com.samco.trackandgraph.ui.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.samco.trackandgraph.ui.R
import com.samco.trackandgraph.ui.theming.DialogTheme
import com.samco.trackandgraph.ui.theming.TnGComposeTheme
import com.samco.trackandgraph.ui.theming.tngColors

@Composable
fun CustomDialog(
    onDismissRequest: () -> Unit,
    scrollContent: Boolean = true,
    paddingValues: PaddingValues = PaddingValues(
        inputSpacingLarge
    ),
    dismissOnClickOutside: Boolean = true,
    dismissOnBackPress: Boolean = true,
    backgroundColor: Color = MaterialTheme.colorScheme.surface,
    width: DialogWidth = DialogWidth.Standard,
    supportSmoothHeightAnimation: Boolean = false,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) = DialogTheme {
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(
            decorFitsSystemWindows = !supportSmoothHeightAnimation,
            dismissOnClickOutside = dismissOnClickOutside,
            dismissOnBackPress = dismissOnBackPress,
            usePlatformDefaultWidth = width == DialogWidth.Standard,
        )
    ) {
        Box(
            modifier = if (supportSmoothHeightAnimation){
                Modifier
                    .fillMaxHeight()
                    .systemBarsPadding()
                    .imePadding()
            } else Modifier,
            contentAlignment = if (supportSmoothHeightAnimation) Alignment.Center else Alignment.TopStart
        ) {

            if (supportSmoothHeightAnimation && dismissOnClickOutside) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clickable(
                            onClick = onDismissRequest,
                            indication = null,
                            interactionSource = remember { MutableInteractionSource() }
                        )
                )
            }

            Surface(
                modifier = Modifier.dialogWidth(width).then(modifier),
                shape = MaterialTheme.shapes.large,
                color = backgroundColor,
            ) {
                Column(
                    modifier = Modifier
                        .padding(paddingValues)
                        .let {
                            if (scrollContent) it.verticalScroll(state = rememberScrollState())
                            else it
                        },
                    content = content
                )
            }
        }
    }
}

@Composable
fun CustomContinueCancelDialog(
    onDismissRequest: () -> Unit,
    onConfirm: () -> Unit,
    continueText: String = stringResource(R.string.continue_word),
    cancelText: String = stringResource(R.string.cancel),
    continueEnabled: Boolean = true,
    cancelVisible: Boolean = true,
    scrollContent: Boolean = true,
    dismissOnClickOutside: Boolean = true,
    backgroundColor: Color = MaterialTheme.colorScheme.surface,
    width: DialogWidth = DialogWidth.Standard,
    content: @Composable ColumnScope.() -> Unit,
) = CustomDialog(
    onDismissRequest = onDismissRequest,
    scrollContent = false,
    dismissOnClickOutside = dismissOnClickOutside,
    backgroundColor = backgroundColor,
    width = width,
    paddingValues = PaddingValues(
        start = inputSpacingLarge,
        end = inputSpacingLarge,
        bottom = halfDialogInputSpacing,
        top = inputSpacingLarge,
    )
) {
    ContinueCancelDialogContent(
        onConfirm = onConfirm,
        onDismissRequest = onDismissRequest,
        continueText = continueText,
        cancelText = cancelText,
        continueEnabled = continueEnabled,
        cancelVisible = cancelVisible,
        scrollContent = scrollContent,
        content = content
    )
}

@Composable
fun ContinueCancelDialogContent(
    modifier: Modifier = Modifier,
    onConfirm: () -> Unit,
    onDismissRequest: () -> Unit,
    continueText: String = stringResource(R.string.continue_word),
    cancelText: String = stringResource(R.string.cancel),
    continueEnabled: Boolean = true,
    cancelVisible: Boolean = true,
    scrollContent: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) = Column(
    modifier = modifier.wrapContentWidth()
) {
    Column(
        modifier = Modifier
            .weight(1f, fill = false)
            .let {
                if (scrollContent) it.verticalScroll(state = rememberScrollState())
                else it
            },
        content = content
    )

    DialogInputSpacing()

    ContinueCancelButtons(
        cancelVisible = cancelVisible,
        continueVisible = true,
        cancelText = cancelText,
        continueText = continueText,
        onContinue = onConfirm,
        onCancel = onDismissRequest,
        continueEnabled = continueEnabled
    )
}

@Composable
fun ContinueCancelButtons(
    cancelVisible: Boolean = true,
    continueVisible: Boolean = true,
    cancelText: String = stringResource(R.string.cancel),
    continueText: String = stringResource(R.string.continue_word),
    onContinue: () -> Unit = {},
    onCancel: () -> Unit = {},
    continueEnabled: Boolean = true,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End
    ) {
        if (cancelVisible) {
            SmallTextButton(
                text = cancelText,
                onClick = onCancel,
                colors = ButtonDefaults.textButtonColors(
                    contentColor = MaterialTheme.tngColors.onSurface
                )
            )
        }
        if (continueVisible) {
            SmallTextButton(
                text = continueText,
                onClick = onContinue,
                enabled = continueEnabled
            )
        }
    }
}

@Composable
fun ContinueDialog(
    @StringRes body: Int,
    onConfirm: () -> Unit,
    dismissOnClickOutside: Boolean = true,
    onDismissRequest: () -> Unit,
    @StringRes continueText: Int = R.string.continue_word,
) = CustomContinueCancelDialog(
    onConfirm = onConfirm,
    dismissOnClickOutside = dismissOnClickOutside,
    onDismissRequest = onDismissRequest,
    continueText = stringResource(continueText),
    cancelVisible = false,
    content = {
        Text(
            text = stringResource(id = body),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.tngColors.onSurface
        )
    }
)

@Composable
fun ContinueCancelDialog(
    @StringRes body: Int,
    onDismissRequest: () -> Unit,
    onConfirm: () -> Unit,
    @StringRes continueText: Int = R.string.continue_word,
    @StringRes cancelText: Int = R.string.cancel,
) = CustomContinueCancelDialog(
    onDismissRequest = onDismissRequest,
    onConfirm = onConfirm,
    continueText = stringResource(continueText),
    cancelText = stringResource(cancelText),
    content = {
        Text(
            text = stringResource(id = body),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.tngColors.onSurface
        )
    }
)

@Preview
@Composable
private fun CustomDialogPreview() {
    TnGComposeTheme {
        CustomDialog(
            onDismissRequest = { }
        ) {
            Text(
                text = "This is a custom dialog with scrollable content. " +
                        "It can contain multiple lines of text and other UI elements.",
                style = MaterialTheme.typography.bodyLarge
            )
            DialogInputSpacing()
            Text(
                text = "Additional content below spacing",
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}

@Preview
@Composable
private fun CustomContinueCancelDialogPreview() {
    TnGComposeTheme {
        CustomContinueCancelDialog(
            onDismissRequest = { },
            onConfirm = { }
        ) {
            Text(
                text = "Headline",
                style = MaterialTheme.typography.titleMedium
            )
            DialogInputSpacing()
            SelectorButton(
                modifier = Modifier,
                text = "Selector Text Button",
                onClick = {}
            )
            DialogInputSpacing()
            Text(
                text = "This is a continue/cancel dialog. You can confirm or cancel this action.",
                style = MaterialTheme.typography.bodyLarge
            )
        }
    }
}

@Preview
@Composable
private fun CustomContinueCancelDialogDisabledPreview() {
    TnGComposeTheme {
        CustomContinueCancelDialog(
            onDismissRequest = { },
            onConfirm = { },
            continueEnabled = false
        ) {
            Text(
                text = "This dialog has the continue button disabled.",
                style = MaterialTheme.typography.bodyLarge
            )
        }
    }
}

@Preview
@Composable
private fun ContinueDialogPreview() {
    TnGComposeTheme {
        CustomContinueCancelDialog(
            onConfirm = { },
            onDismissRequest = { },
            cancelVisible = false,
        ) {
            Text(
                text = "Are you sure you want to continue?",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.tngColors.onSurface,
            )
        }
    }
}

@Preview
@Composable
private fun ContinueCancelDialogPreview() {
    TnGComposeTheme {
        CustomContinueCancelDialog(
            onDismissRequest = { },
            onConfirm = { },
        ) {
            Text(
                text = "Are you sure you want to continue?",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.tngColors.onSurface,
            )
        }
    }
}
