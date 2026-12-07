package com.forgelab.aiterminal

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.forgelab.aiterminal.config.AppInfo
import com.forgelab.aiterminal.ui.MainViewModel
import com.forgelab.aiterminal.ui.NavTab
import com.forgelab.aiterminal.ui.screens.AboutScreen
import com.forgelab.aiterminal.ui.screens.AiAssistantScreen
import com.forgelab.aiterminal.ui.screens.AiModelsScreen
import com.forgelab.aiterminal.ui.screens.CodeEditorScreen
import com.forgelab.aiterminal.ui.screens.FilesScreen
import com.forgelab.aiterminal.ui.screens.PackagesScreen
import com.forgelab.aiterminal.ui.screens.PythonScreen
import com.forgelab.aiterminal.ui.screens.SettingsScreen
import com.forgelab.aiterminal.ui.screens.SplashScreen
import com.forgelab.aiterminal.ui.screens.TerminalScreen
import com.forgelab.aiterminal.ui.screens.VpsManagerScreen
import com.forgelab.aiterminal.ui.theme.ForgeLabColors
import com.forgelab.aiterminal.ui.theme.ForgeLabTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            ForgeLabTheme {
                var showSplash by remember { mutableStateOf(true) }
                if (showSplash) {
                    SplashScreen(onFinished = { showSplash = false })
                } else {
                    ForgeLabRootScreen()
                }
            }
        }
    }
}

private fun NavTab.icon(): ImageVector = when (this) {
    NavTab.TERMINAL -> Icons.Default.Terminal
    NavTab.PYTHON -> Icons.Default.Code
    NavTab.AI_ASSISTANT -> Icons.Default.AutoAwesome
    NavTab.CODE_EDITOR -> Icons.Default.Code
    NavTab.FILES -> Icons.Default.Folder
    NavTab.PACKAGES -> Icons.Default.Inventory2
    NavTab.VPS_MANAGER -> Icons.Default.Dns
    NavTab.AI_MODELS -> Icons.Default.Memory
    NavTab.SETTINGS -> Icons.Default.Settings
    NavTab.ABOUT -> Icons.Default.Info
}

private val PRIMARY_TABS = listOf(
    NavTab.TERMINAL,
    NavTab.PYTHON,
    NavTab.AI_ASSISTANT,
    NavTab.CODE_EDITOR,
    NavTab.FILES,
    NavTab.PACKAGES,
    NavTab.VPS_MANAGER,
    NavTab.AI_MODELS,
    NavTab.SETTINGS
)

@Composable
fun ForgeLabRootScreen(vm: MainViewModel = viewModel()) {
    val activeTab by vm.selectedTab.collectAsState()

    Scaffold(
        containerColor = ForgeLabColors.MidnightBlue,
        topBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(ForgeLabColors.ObsidianBlack)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = AppInfo.APP_NAME,
                    color = ForgeLabColors.TextPrimary,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp
                )
                IconButton(
                    onClick = { vm.selectTab(NavTab.ABOUT) },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Info,
                        contentDescription = "About App",
                        tint = if (activeTab == NavTab.ABOUT) ForgeLabColors.NeonCyan else ForgeLabColors.TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        },
        bottomBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(ForgeLabColors.ObsidianBlack)
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PRIMARY_TABS.forEach { tab ->
                    val selected = activeTab == tab
                    Row(
                        modifier = Modifier
                            .background(
                                if (selected) ForgeLabColors.ElevatedNavy else ForgeLabColors.SurfaceNavy,
                                RoundedCornerShape(8.dp)
                            )
                            .border(
                                1.dp,
                                if (selected) ForgeLabColors.NeonCyan else ForgeLabColors.HairlineBorder,
                                RoundedCornerShape(8.dp)
                            )
                            .clickable { vm.selectTab(tab) }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = tab.icon(),
                            contentDescription = tab.label,
                            tint = if (selected) ForgeLabColors.NeonCyan else ForgeLabColors.TextSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = tab.label,
                            color = if (selected) ForgeLabColors.NeonCyan else ForgeLabColors.TextSecondary,
                            fontSize = 12.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(ForgeLabColors.MidnightBlue)
                .padding(innerPadding)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    when (activeTab) {
                        NavTab.TERMINAL -> TerminalScreen(vm)
                        NavTab.PYTHON -> PythonScreen(vm)
                        NavTab.AI_ASSISTANT -> AiAssistantScreen(vm)
                        NavTab.CODE_EDITOR -> CodeEditorScreen(vm)
                        NavTab.FILES -> FilesScreen(vm)
                        NavTab.PACKAGES -> PackagesScreen(vm)
                        NavTab.VPS_MANAGER -> VpsManagerScreen(vm)
                        NavTab.AI_MODELS -> AiModelsScreen(vm)
                        NavTab.SETTINGS -> SettingsScreen(vm)
                        NavTab.ABOUT -> AboutScreen()
                    }
                }
            }
        }
    }
}
