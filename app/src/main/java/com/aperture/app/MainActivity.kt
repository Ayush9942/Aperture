package com.aperture.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aperture.app.data.cloud.AccountRepository
import com.aperture.app.ui.components.ApertureBrandMark
import com.aperture.app.ui.components.AppOpenRefreshHintPopup
import com.aperture.app.ui.components.LocalAllowNsfw
import com.aperture.app.ui.navigation.ApertureNavHost
import com.aperture.app.ui.navigation.AppLifecycleCoordinator
import com.aperture.app.ui.navigation.PlaybackSessionHolder
import com.aperture.app.ui.screens.startup.StartupViewModel
import com.aperture.app.ui.theme.ApertureColors
import com.aperture.app.ui.theme.ApertureTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    private val startupViewModel: StartupViewModel by viewModels()

    @Inject
    lateinit var playbackSessionHolder: PlaybackSessionHolder

    @Inject
    lateinit var appLifecycleCoordinator: AppLifecycleCoordinator

    @Inject
    lateinit var accountRepository: AccountRepository

    private var wasStopped = false
    private val openPopupTrigger = mutableLongStateOf(1L)

    override fun onStart() {
        super.onStart()
        if (wasStopped) {
            wasStopped = false
            openPopupTrigger.longValue = System.currentTimeMillis()
            appLifecycleCoordinator.notifyAppReopened()
        }
    }

    override fun onStop() {
        wasStopped = true
        super.onStop()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            val prefs by startupViewModel.preferences.collectAsStateWithLifecycle()
            val startupState by startupViewModel.startupState.collectAsStateWithLifecycle()
            val accountSession by accountRepository.sessionState.collectAsStateWithLifecycle()

            ApertureTheme(amoledBlack = prefs.amoledBlackMode) {
                if (!startupState.isInitialized) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(ApertureColors.PureBlack),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(20.dp),
                        ) {
                            ApertureBrandMark(iconSize = 44.dp)
                            Text(
                                text = "Android Media Platform",
                                style = MaterialTheme.typography.bodyMedium,
                                color = ApertureColors.TextTertiary,
                            )
                            CircularProgressIndicator(
                                modifier = Modifier.size(22.dp),
                                color = ApertureColors.AccentWhite,
                                strokeWidth = 2.dp,
                            )
                        }
                    }
                } else {
                    CompositionLocalProvider(LocalAllowNsfw provides prefs.allowNsfwContent) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            ApertureNavHost(
                                playbackSessionHolder = playbackSessionHolder,
                                accountSession = accountSession,
                            )
                            AppOpenRefreshHintPopup(
                                triggerId = openPopupTrigger.longValue,
                                modifier = Modifier.align(Alignment.TopCenter),
                            )
                        }
                    }
                }
            }
        }
    }
}
