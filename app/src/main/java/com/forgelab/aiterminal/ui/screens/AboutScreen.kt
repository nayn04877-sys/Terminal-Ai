package com.forgelab.aiterminal.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.forgelab.aiterminal.R
import com.forgelab.aiterminal.config.AppInfo
import com.forgelab.aiterminal.ui.theme.ForgeLabColors

@Composable
fun AboutScreen() {
    val context = LocalContext.current

    fun openUrl(url: String) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ForgeLabColors.MidnightBlue)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(ForgeLabColors.SurfaceNavy, RoundedCornerShape(10.dp))
                .border(1.dp, ForgeLabColors.HairlineBorder, RoundedCornerShape(10.dp))
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Image(
                painter = painterResource(id = R.drawable.ic_launcher_foreground),
                contentDescription = AppInfo.APP_NAME,
                modifier = Modifier.size(80.dp)
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = AppInfo.APP_NAME,
                color = ForgeLabColors.TextPrimary,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = AppInfo.POWERED_BY,
                color = ForgeLabColors.NeonCyan,
                fontSize = 13.sp
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(ForgeLabColors.SurfaceNavy, RoundedCornerShape(10.dp))
                .border(1.dp, ForgeLabColors.HairlineBorder, RoundedCornerShape(10.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            InfoRow("App Version", AppInfo.APP_VERSION)
            InfoRow("Team", AppInfo.TEAM_NAME)
            InfoRow("Developer", AppInfo.DEVELOPER_HANDLE)
            ClickableLinkRow("Telegram Developer Contact", AppInfo.TELEGRAM_DEVELOPER_URL) {
                openUrl(AppInfo.TELEGRAM_DEVELOPER_URL)
            }
            ClickableLinkRow("Official Team Channel", AppInfo.TELEGRAM_CHANNEL_URL) {
                openUrl(AppInfo.TELEGRAM_CHANNEL_URL)
            }
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, color = ForgeLabColors.TextSecondary, fontSize = 13.sp)
        Text(value, color = ForgeLabColors.TextPrimary, fontSize = 13.sp, fontFamily = FontFamily.Monospace)
    }
}

@Composable
private fun ClickableLinkRow(label: String, url: String, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 2.dp)
    ) {
        Text(label, color = ForgeLabColors.TextSecondary, fontSize = 12.sp)
        Text(url, color = ForgeLabColors.NeonCyan, fontSize = 13.sp, fontFamily = FontFamily.Monospace)
    }
}
