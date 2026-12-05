package com.example

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.example.ui.VpnScreen
import com.example.ui.VpnViewModel
import com.example.ui.theme.PaoTmVpnTheme

class MainActivity : ComponentActivity() {
  private val vpnViewModel: VpnViewModel by viewModels()

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge(
      statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
      navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
    )
    setContent {
      PaoTmVpnTheme {
        VpnScreen(viewModel = vpnViewModel)
      }
    }
  }
}
