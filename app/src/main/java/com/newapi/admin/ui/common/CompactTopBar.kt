@file:OptIn(ExperimentalMaterial3Api::class)

package com.newapi.admin.ui.common

import androidx.compose.foundation.layout.RowScope
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** A denser variant of the Material top bar: 48dp tall with a titleMedium title instead of 64dp / titleLarge. */
@Composable
fun CompactTopBar(
    title: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    scrollBehavior: TopAppBarScrollBehavior? = null,
) {
    TopAppBar(
        title = { ProvideTextStyle(MaterialTheme.typography.titleMedium) { title() } },
        modifier = modifier,
        navigationIcon = navigationIcon,
        actions = actions,
        expandedHeight = 48.dp,
        scrollBehavior = scrollBehavior,
    )
}
