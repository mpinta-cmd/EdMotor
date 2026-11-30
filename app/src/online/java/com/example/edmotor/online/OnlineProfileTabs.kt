package com.example.edmotor.online

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SecondaryTabRow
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
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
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

    Column(Modifier.fillMaxSize()) {
        SecondaryTabRow(selectedTabIndex = pager.currentPage) {
            tabs.forEachIndexed { index, title ->
                Tab(
                    selected = pager.currentPage == index,
                    onClick = { scope.launch { pager.animateScrollToPage(index) } },
                    text = { Text(title) }
                )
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
