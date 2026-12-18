package cz.radimixx.trojka.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cz.radimixx.trojka.PRIVACY_URL
import cz.radimixx.trojka.data.Economy
import cz.radimixx.trojka.data.Progress
import cz.radimixx.trojka.game.Booster
import cz.radimixx.trojka.game.LevelSpec

@Composable
fun MenuScreen(progress: Progress, onPlay: (Int) -> Unit, onShop: () -> Unit) {
    var dailyMessage by remember { mutableStateOf<String?>(null) }
    var dailyAvailable by remember { mutableStateOf(progress.canClaimDaily()) }
    var chosen by remember(progress.level) { mutableStateOf(progress.level) }
    val spec = LevelSpec.forLevel(chosen)

    Column(
        Modifier
            .fillMaxSize()
            .background(GameBackground)
            .systemBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            Text("🪙 ${progress.coins}", color = Color(0xFFFFD54F), fontWeight = FontWeight.Bold, fontSize = 18.sp)
        }
        Spacer(Modifier.height(24.dp))
        Text("🍎🍎🍎", fontSize = 44.sp)
        Text("Trojka", color = Color.White, fontSize = 48.sp, fontWeight = FontWeight.ExtraBold)
        Text("Najdi tři stejné karty", color = Color.White.copy(alpha = 0.8f), fontSize = 16.sp)
        Spacer(Modifier.height(32.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = { if (chosen > 1) chosen-- }, enabled = chosen > 1) { Text("◀", color = Color.White) }
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = 16.dp)) {
                Text("Level $chosen", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                val stars = progress.bestStars(chosen)
                Text(if (stars > 0) "⭐".repeat(stars) + "☆".repeat(3 - stars) else spec.layout.label, color = Color.White.copy(alpha = 0.8f))
            }
            OutlinedButton(onClick = { if (chosen < progress.level) chosen++ }, enabled = chosen < progress.level) { Text("▶", color = Color.White) }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "${spec.typeCount} druhů symbolů · ${spec.layers} vrstev" + (spec.secondsPerTile?.let { " · na čas ⏱" } ?: ""),
            color = Color.White.copy(alpha = 0.65f), fontSize = 13.sp,
        )
        Spacer(Modifier.height(20.dp))
        Button(
            onClick = { onPlay(chosen) },
            modifier = Modifier.fillMaxWidth().height(60.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFFC107), contentColor = Color(0xFF2B1B54)),
            shape = RoundedCornerShape(20.dp),
        ) { Text("Hrát", fontSize = 22.sp, fontWeight = FontWeight.Bold) }

        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(
                onClick = {
                    val b = progress.claimDaily()
                    dailyAvailable = progress.canClaimDaily()
                    dailyMessage = b?.let { "Dárek: 1× ${it.icon} ${it.label} + ${Economy.DAILY_COINS} 🪙" }
                },
                enabled = dailyAvailable,
                modifier = Modifier.weight(1f),
            ) { Text(if (dailyAvailable) "🎁 Denní dárek" else "🎁 Zítra zas") }
            Button(onClick = onShop, modifier = Modifier.weight(1f)) { Text("🛒 Obchod") }
        }
        dailyMessage?.let {
            Spacer(Modifier.height(8.dp))
            Text(it, color = Color(0xFFFFEB3B))
        }

        Spacer(Modifier.height(28.dp))
        Text("Tvoji pomocníci", color = Color.White, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            for (b in Booster.entries) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(b.icon, fontSize = 26.sp)
                    Text("${progress.boosterCount(b)}×", color = Color.White, fontSize = 13.sp)
                }
            }
        }
        Spacer(Modifier.height(28.dp))
        Text(
            "Ťukej na světlé (volné) karty. Ztmavené leží pod jinými.\n" +
                "Tři stejné v zásobníku zmizí. Když se zásobník zaplní, prohráváš.\n" +
                "Každý level jde vyřešit i bez pomocníků.",
            color = Color.White.copy(alpha = 0.7f),
            fontSize = 13.sp,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(16.dp))
        val uri = LocalUriHandler.current
        Text(
            "Zásady ochrany soukromí",
            color = Color.White.copy(alpha = 0.6f),
            fontSize = 12.sp,
            textDecoration = TextDecoration.Underline,
            modifier = Modifier.clickable { uri.openUri(PRIVACY_URL) }.padding(8.dp),
        )
    }
}
