package com.example.edmotor.online

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

@Composable
internal fun OnlineProfileTabs(
    personalProfileRequest: Int,
    onShowWorkshop: () -> Unit,
    personalProfile: @Composable () -> Unit,
    workshopProfile: @Composable () -> Unit
) {
    val tabs = listOf("Perfil", "EdMotor")
    val pager = rememberPagerState { tabs.size }
    val scope = rememberCoroutineScope()
    val pageState = rememberSaveableStateHolder()
    var handledProfileRequest by rememberSaveable { mutableIntStateOf(personalProfileRequest) }

    LaunchedEffect(personalProfileRequest) {
        if (personalProfileRequest != handledProfileRequest) {
            pager.scrollToPage(0)
            handledProfileRequest = personalProfileRequest
        }
    }
    LaunchedEffect(pager.settledPage) {
        if (pager.settledPage == 1) onShowWorkshop()
    }

    val colors = MaterialTheme.colorScheme
    val tabShape = MaterialTheme.shapes.medium
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Surface(
                modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = 8.dp),
                shape = MaterialTheme.shapes.large,
                color = colors.surfaceContainerLow,
                border = BorderStroke(1.dp, colors.outlineVariant)
            ) {
                Row(
                    modifier = Modifier.selectableGroup().padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    tabs.forEachIndexed { index, title ->
                        val selected = pager.currentPage == index
                        Tab(
                            selected = selected,
                            onClick = { scope.launch { pager.animateScrollToPage(index) } },
                            modifier = Modifier.weight(1f).clip(tabShape)
                                .background(if (selected) colors.primaryContainer else Color.Transparent),
                            selectedContentColor = colors.onPrimaryContainer,
                            unselectedContentColor = colors.onSurfaceVariant,
                            text = { Text(title, style = MaterialTheme.typography.labelLarge) }
                        )
                    }
                }
            }
        }
        HorizontalPager(
            state = pager,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalAlignment = Alignment.Top
        ) { page ->
            pageState.SaveableStateProvider(page) {
                if (page == 0) personalProfile() else workshopProfile()
            }
        }
    }
}

@Composable
internal fun OnlineProfileLayout(
    overview: @Composable ColumnScope.() -> Unit,
    details: (@Composable ColumnScope.() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val wide = maxWidth / LocalDensity.current.fontScale.coerceAtLeast(1f) >= 576.dp && details != null
        FlowRow(
            modifier = Modifier.widthIn(max = if (wide) 960.dp else 560.dp).fillMaxSize()
                .verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
            maxItemsInEachRow = if (wide) 2 else 1,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            val pane = if (wide) Modifier.weight(1f) else Modifier.fillMaxWidth()
            Column(pane, verticalArrangement = Arrangement.spacedBy(16.dp), content = overview)
            if (details != null) {
                Column(pane, verticalArrangement = Arrangement.spacedBy(16.dp), content = details)
            }
        }
    }
}
