package com.edubrain.mobile.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.edubrain.mobile.ui.navigation.Destination
import com.edubrain.mobile.ui.navigation.SETTINGS_ROUTE
import com.edubrain.mobile.ui.navigation.titleForRoute
import com.edubrain.mobile.ui.screens.AssetsScreen
import com.edubrain.mobile.ui.screens.BusinessScreen
import com.edubrain.mobile.ui.screens.ChannelScreen
import com.edubrain.mobile.ui.screens.CreateScreen
import com.edubrain.mobile.ui.screens.ProjectsScreen
import com.edubrain.mobile.ui.screens.SettingsScreen
import com.edubrain.mobile.ui.screens.VideoStudioScreen

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EduBrainApp() {
    val nav = rememberNavController()
    val backStack by nav.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(titleForRoute(currentRoute)) },
                actions = {
                    IconButton(onClick = {
                        nav.navigate(SETTINGS_ROUTE) { launchSingleTop = true }
                    }) {
                        Icon(Icons.Filled.Settings, contentDescription = "Settings")
                    }
                },
            )
        },
        bottomBar = {
            NavigationBar {
                Destination.entries.forEach { d ->
                    NavigationBarItem(
                        selected = currentRoute == d.route,
                        onClick = {
                            nav.navigate(d.route) {
                                popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = { Icon(d.icon, contentDescription = d.label) },
                        label = { Text(d.label) },
                    )
                }
            }
        },
    ) { padding ->
        NavHost(
            navController = nav,
            startDestination = Destination.Create.route,
            modifier = Modifier.padding(padding),
        ) {
            composable(Destination.Create.route) { CreateScreen() }
            composable(Destination.Projects.route) { ProjectsScreen() }
            composable(Destination.Video.route) { VideoStudioScreen() }
            composable(Destination.Assets.route) { AssetsScreen() }
            composable(Destination.Channel.route) { ChannelScreen() }
            composable(Destination.Business.route) { BusinessScreen() }
            composable(SETTINGS_ROUTE) { SettingsScreen() }
        }
    }
}
