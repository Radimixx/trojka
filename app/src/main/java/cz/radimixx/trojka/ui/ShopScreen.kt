package cz.radimixx.trojka.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cz.radimixx.trojka.billing.BillingManager
import cz.radimixx.trojka.billing.BillingStatus
import cz.radimixx.trojka.billing.ShopProduct
import cz.radimixx.trojka.data.Economy
import cz.radimixx.trojka.data.Progress
import cz.radimixx.trojka.game.Booster

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
fun ShopScreen(progress: Progress, billing: BillingManager, onBack: () -> Unit) {
    val status by billing.status.collectAsState()
    val products by billing.products.collectAsState()
    val message by billing.lastMessage.collectAsState()
    val activity = LocalContext.current.findActivity()
    LaunchedEffect(Unit) { if (status is BillingStatus.Unavailable) billing.start() }

    Column(
        Modifier
            .fillMaxSize()
            .background(GameBackground)
            .systemBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(20.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("←", color = Color.White, fontSize = 26.sp, modifier = Modifier.clickable(onClick = onBack).padding(end = 12.dp))
            Text("Obchod", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text("🪙 ${progress.coins}", color = Color(0xFFFFD54F), fontWeight = FontWeight.Bold, fontSize = 18.sp)
        }
        message?.let {
            Spacer(Modifier.height(10.dp))
            Text(it, color = Color(0xFFFFEB3B))
        }

        Spacer(Modifier.height(20.dp))
        SectionTitle("Pomocníci za mince")
        for (b in Booster.entries) {
            ShopRow(
                title = "${b.icon} ${b.label}",
                subtitle = "Máš ${progress.boosterCount(b)}×",
                action = "${Economy.price(b)} 🪙",
                enabled = progress.coins >= Economy.price(b),
            ) { if (progress.spendCoins(Economy.price(b))) progress.addBooster(b, 1) }
        }

        Spacer(Modifier.height(24.dp))
        SectionTitle("Balíčky (Google Play)")
        when (val s = status) {
            BillingStatus.Connecting -> Text("Připojuji se ke Google Play…", color = Color.White.copy(alpha = 0.7f))
            is BillingStatus.Unavailable -> Text(
                "Nákupy teď nejsou dostupné: ${s.message}",
                color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp,
            )
            BillingStatus.Ready -> Unit
        }
        for (p in ShopProduct.entries) {
            val details = products[p.productId]
            val owned = !p.consumable && progress.hasOwned(p.productId)
            ShopRow(
                title = p.title,
                subtitle = p.description,
                action = when {
                    owned -> "Koupeno"
                    details != null -> details.oneTimePurchaseOfferDetails?.formattedPrice ?: "—"
                    else -> "—"
                },
                enabled = details != null && !owned && activity != null,
            ) { activity?.let { billing.launchPurchase(it, p) } }
        }
        Spacer(Modifier.height(16.dp))
        Text(
            "Nákupy jsou volitelné – každý level jde dohrát bez nich a mince i pomocníky dostáváš za hraní.",
            color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp,
        )
    }
}

@Composable
private fun SectionTitle(t: String) {
    Text(t, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
    Spacer(Modifier.height(8.dp))
}

@Composable
private fun ShopRow(title: String, subtitle: String, action: String, enabled: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .background(Color.White.copy(alpha = 0.1f), RoundedCornerShape(14.dp))
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, fontWeight = FontWeight.Bold)
            Text(subtitle, color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp)
        }
        Button(onClick = onClick, enabled = enabled) { Text(action) }
    }
}
