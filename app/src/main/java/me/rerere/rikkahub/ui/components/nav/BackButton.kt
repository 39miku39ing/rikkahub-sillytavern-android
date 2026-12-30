package me.rerere.rikkahub.ui.components.nav

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.ArrowLeft01
import me.rerere.rikkahub.R
import me.rerere.rikkahub.ui.context.LocalNavController
import me.rerere.rikkahub.ui.theme.CustomColors
import me.rerere.rikkahub.ui.theme.LiquidGlassOrbButton
import me.rerere.rikkahub.ui.theme.LocalMaterialMode
import me.rerere.rikkahub.ui.theme.isGlass

@Composable
fun BackButton(modifier: Modifier = Modifier) {
    val navController = LocalNavController.current
    if (LocalMaterialMode.current.isGlass) {
        LiquidGlassOrbButton(
            onClick = { navController.popBackStack() },
            modifier = modifier.padding(start = 6.dp),
            size = 42.dp,
        ) {
            me.rerere.rikkahub.ui.theme.LiquidGlassSymbol(
                imageVector = HugeIcons.ArrowLeft01,
                contentDescription = stringResource(R.string.back),
                modifier = Modifier.size(20.dp),
            )
        }
    } else {
        FilledTonalIconButton(
            onClick = {
                navController.popBackStack()
            },
            modifier = modifier,
            shapes = IconButtonDefaults.shapes(),
            colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = CustomColors.listItemColors.containerColor),
        ) {
            Icon(
                imageVector = HugeIcons.ArrowLeft01,
                contentDescription = stringResource(R.string.back)
            )
        }
    }
}
