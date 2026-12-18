package cz.radimixx.trojka

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import cz.radimixx.trojka.billing.BillingManager
import cz.radimixx.trojka.data.Progress
import cz.radimixx.trojka.game.Status
import cz.radimixx.trojka.ui.GameScreen
import cz.radimixx.trojka.ui.GameViewModel
import cz.radimixx.trojka.ui.MenuScreen
import cz.radimixx.trojka.ui.ShopScreen

private sealed interface Screen {
    data object Menu : Screen
    data class Game(val level: Int) : Screen
    data class Shop(val returnTo: Screen) : Screen
}

const val PRIVACY_URL = "https://radimixx.github.io/trojka/privacy.html"

class MainActivity : ComponentActivity() {

    private lateinit var progress: Progress
    private lateinit var billing: BillingManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        progress = Progress(applicationContext)
        billing = BillingManager(applicationContext, lifecycleScope, progress)
        billing.start()
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Color(0xFF9C6ADE),
                    secondary = Color(0xFFFFC107),
                    surface = Color(0xFF2B1B54),
                )
            ) {
                App(progress, billing, startScreen())
            }
        }
    }

    /**
     * Jen v testovacích buildech (debug, qa): CI spouští hru s parametry, aby pořídilo screenshoty pro Google Play
     * (adb shell am start ... --es screen game --ei level 14 --ei autoplay 6).
     */
    private fun startScreen(): StartArgs {
        if (!BuildConfig.TEST_HOOKS) return StartArgs()
        val i = intent ?: return StartArgs()
        return StartArgs(
            screen = i.getStringExtra("screen"),
            level = i.getIntExtra("level", 1),
            autoplay = i.getIntExtra("autoplay", 0),
        )
    }

    override fun onDestroy() {
        billing.end()
        super.onDestroy()
    }
}

data class StartArgs(val screen: String? = null, val level: Int = 1, val autoplay: Int = 0)

@Composable
private fun App(progress: Progress, billing: BillingManager, start: StartArgs) {
    var screen by remember {
        mutableStateOf<Screen>(
            when (start.screen) {
                "game" -> Screen.Game(start.level)
                "shop" -> Screen.Shop(Screen.Menu)
                else -> Screen.Menu
            }
        )
    }

    when (val s = screen) {
        Screen.Menu -> MenuScreen(
            progress = progress,
            onPlay = { screen = Screen.Game(it) },
            onShop = { screen = Screen.Shop(Screen.Menu) },
        )
        is Screen.Game -> {
            BackHandler { screen = Screen.Menu }
            val vm: GameViewModel = viewModel(key = "level-${s.level}") { GameViewModel(s.level, progress) }
            // Návrat na dohraný/prohraný level = nová hra; návrat z obchodu = pokračování.
            LaunchedEffect(s) { if (vm.state.status != Status.PLAYING) vm.restart() }
            if (start.autoplay > 0 && s.level == start.level) {
                LaunchedEffect(Unit) { vm.debugAutoplay(start.autoplay) }
            }
            GameScreen(
                vm = vm,
                progress = progress,
                onMenu = { screen = Screen.Menu },
                onNextLevel = { screen = Screen.Game(s.level + 1) },
                onShop = { screen = Screen.Shop(s) },
            )
        }
        is Screen.Shop -> {
            BackHandler { screen = s.returnTo }
            ShopScreen(progress, billing, onBack = { screen = s.returnTo })
        }
    }
}
