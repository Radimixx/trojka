package cz.radimixx.trojka.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import cz.radimixx.trojka.data.Economy
import cz.radimixx.trojka.data.Progress
import cz.radimixx.trojka.game.Booster
import cz.radimixx.trojka.game.LoseReason
import cz.radimixx.trojka.game.Status
import cz.radimixx.trojka.game.TILE_H
import cz.radimixx.trojka.game.TILE_W
import cz.radimixx.trojka.game.Tile
import cz.radimixx.trojka.game.Vec2
import kotlinx.coroutines.delay
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

val GameBackground = Brush.verticalGradient(listOf(Color(0xFF2B1B54), Color(0xFF4A2C82), Color(0xFF6B3FA0)))

private sealed interface Place {
    data object Board : Place
    data class Dock(val index: Int) : Place
    data class Ghost(val index: Int) : Place
}

private data class RenderItem(val tile: Tile, val place: Place, val boardRank: Int)

@Composable
fun GameScreen(
    vm: GameViewModel,
    progress: Progress,
    onMenu: () -> Unit,
    onNextLevel: () -> Unit,
    onShop: () -> Unit,
) {
    val state = vm.state
    Column(
        Modifier
            .fillMaxSize()
            .background(GameBackground)
            .systemBarsPadding()
    ) {
        TopBar(vm, progress, onMenu)
        BoxWithConstraints(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp)
        ) {
            PlayField(vm, maxWidthPx = constraints.maxWidth.toFloat(), maxHeightPx = constraints.maxHeight.toFloat())
        }
        BoosterBar(vm, progress)
    }

    // --- dialogy ---
    val pausedNow = vm.pendingPurchase != null
    SideEffect { vm.paused = pausedNow }
    vm.pendingPurchase?.let { b ->
        val price = Economy.price(b)
        val enough = progress.coins >= price
        AlertDialog(
            onDismissRequest = { vm.pendingPurchase = null },
            title = { Text("${b.icon} ${b.label}") },
            text = {
                Text(
                    if (enough) "Došla ti zásoba. Koupit 1× za $price 🪙? (máš ${progress.coins})"
                    else "Došla ti zásoba a na koupi potřebuješ $price 🪙 (máš ${progress.coins}). Mince získáš za dohrané levely, denní dárek nebo v obchodě."
                )
            },
            confirmButton = {
                if (enough) Button(onClick = { vm.buyAndUse(b) }) { Text("Koupit a použít") }
                else Button(onClick = { vm.pendingPurchase = null; onShop() }) { Text("Obchod") }
            },
            dismissButton = { TextButton(onClick = { vm.pendingPurchase = null }) { Text("Zpět") } },
        )
    }

    var showResult by remember(vm.attempt) { mutableStateOf(false) }
    LaunchedEffect(state.status, vm.attempt) {
        showResult = false
        if (state.status != Status.PLAYING) {
            delay(650)
            showResult = true
        }
    }
    if (showResult && state.status == Status.WON) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text("Level ${vm.levelNumber} hotový! 🎉") },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    Text("⭐".repeat(state.stars) + "☆".repeat(3 - state.stars), fontSize = 36.sp)
                    Spacer(Modifier.height(8.dp))
                    Text("Skóre: ${state.score}")
                    Text("Odměna: +${vm.winReward ?: 0} 🪙")
                    if (state.stars < 3) {
                        Spacer(Modifier.height(4.dp))
                        Text("3 hvězdy získáš bez použití pomocníků.", fontSize = 12.sp, textAlign = TextAlign.Center)
                    }
                }
            },
            confirmButton = { Button(onClick = onNextLevel) { Text("Další level") } },
            dismissButton = { TextButton(onClick = onMenu) { Text("Menu") } },
        )
    }
    if (showResult && state.status == Status.LOST) {
        val freeRevive = progress.boosterCount(Booster.EXTRA_SLOT) > 0
        AlertDialog(
            onDismissRequest = {},
            title = { Text(if (state.loseReason == LoseReason.TIME_UP) "Došel čas ⏰" else "Zásobník je plný 😬") },
            text = {
                Text(
                    "Záchrana vrátí poslední 3 karty ze zásobníku zpět na plochu" +
                        (if (state.loseReason == LoseReason.TIME_UP) " a přidá 30 s." else ".") +
                        "\nCena: " + (if (freeRevive) "1× ${Booster.EXTRA_SLOT.icon} ze zásoby" else "${vm.reviveCostCoins()} 🪙")
                )
            },
            confirmButton = {
                Button(onClick = { vm.revive() }, enabled = vm.canRevive()) { Text("Zachránit") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = onMenu) { Text("Menu") }
                    TextButton(onClick = { vm.restart() }) { Text("Znovu") }
                }
            },
        )
    }
}

@Composable
private fun TopBar(vm: GameViewModel, progress: Progress, onMenu: () -> Unit) {
    val s = vm.state
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "←", color = Color.White, fontSize = 26.sp,
                modifier = Modifier.clickable(onClick = onMenu).padding(end = 12.dp),
            )
            Column(Modifier.weight(1f)) {
                Text("Level ${vm.levelNumber}", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Text(vm.spec.layout.label, color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp)
            }
            s.timeLeftMs?.let { ms ->
                val sec = (ms / 1000).toInt()
                Text(
                    "⏱ %d:%02d".format(sec / 60, sec % 60),
                    color = if (sec <= 10) Color(0xFFFF6E6E) else Color.White,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(end = 12.dp),
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("${s.score} b.", color = Color.White, fontWeight = FontWeight.Bold)
                Text("🪙 ${progress.coins}", color = Color(0xFFFFD54F), fontSize = 13.sp)
            }
        }
        Spacer(Modifier.height(6.dp))
        LinearProgressIndicator(
            progress = { s.removedTiles / s.totalTiles.toFloat() },
            modifier = Modifier.fillMaxWidth().height(6.dp),
            color = Color(0xFFFFD54F),
            trackColor = Color.White.copy(alpha = 0.2f),
        )
    }
}

@Composable
private fun PlayField(vm: GameViewModel, maxWidthPx: Float, maxHeightPx: Float) {
    val density = LocalDensity.current
    val state = vm.state
    val cap = state.dockCapacity

    // --- zásobník (dole) ---
    val gapPx = with(density) { 12.dp.toPx() }
    val dockPad = with(density) { 8.dp.toPx() }
    val slotW = (maxWidthPx - dockPad * 2) / max(cap, 7)
    val dockTileW = slotW * 0.9f
    val dockTileH = dockTileW * (TILE_H / TILE_W)
    val dockH = dockTileH + dockPad * 2.4f
    val dockTop = maxHeightPx - dockH
    val dockLeft = (maxWidthPx - slotW * cap) / 2f
    fun slotCenter(i: Int) = Offset(dockLeft + slotW * (i + 0.5f), dockTop + dockH / 2f)

    // --- plocha (měřítko podle všech karet levelu, aby se během hry neměnilo) ---
    val boardH = dockTop - gapPx
    val bounds = remember(vm) { vm.allTiles.map { it.bounds }.reduce { a, b -> a.union(b) } }
    val margin = 0.15f
    val scale = min(maxWidthPx / (bounds.width + margin * 2), boardH / (bounds.height + margin * 2))
    val originX = (maxWidthPx - bounds.width * scale) / 2f - bounds.minX * scale
    val originY = (boardH - bounds.height * scale) / 2f - bounds.minY * scale
    fun toPx(x: Float, y: Float) = Offset(originX + x * scale, originY + y * scale)

    // vrstva pro ťukání (hit-test řeší engine nad viditelnou částí karet)
    Box(
        Modifier
            .size(with(density) { maxWidthPx.toDp() }, with(density) { boardH.toDp() })
            .pointerInput(scale, originX, originY) {
                detectTapGestures { o -> vm.onBoardTap(Vec2((o.x - originX) / scale, (o.y - originY) / scale)) }
            }
    )

    // pozadí zásobníku se sloty
    Box(
        Modifier
            .offset { IntOffset(0, dockTop.roundToInt()) }
            .size(with(density) { maxWidthPx.toDp() }, with(density) { dockH.toDp() })
            .background(Color(0x55000000), RoundedCornerShape(18.dp))
            .border(2.dp, Color.White.copy(alpha = 0.15f), RoundedCornerShape(18.dp))
    )
    for (i in 0 until cap) {
        val cc = slotCenter(i)
        Box(
            Modifier
                .offset { IntOffset((cc.x - dockTileW / 2).roundToInt(), (cc.y - dockTileH / 2).roundToInt()) }
                .size(with(density) { dockTileW.toDp() }, with(density) { dockTileH.toDp() })
                .background(
                    if (i >= cap - 2 && state.dock.size >= cap - 2) Color(0x33FF5252) else Color(0x22FFFFFF),
                    RoundedCornerShape(10.dp),
                )
        )
    }

    // --- všechny karty v jedné smyčce (klíč = id), aby animace pokračovala při přesunu ---
    val dockTypes = state.dock.map { it.type }.toSet()
    val items = buildList {
        state.board.forEachIndexed { rank, t -> add(RenderItem(t, Place.Board, rank)) }
        state.dock.forEachIndexed { i, t -> add(RenderItem(t, Place.Dock(i), 0)) }
        vm.ghosts.forEach { g -> add(RenderItem(g.tile, Place.Ghost(g.slotIndex.coerceIn(0, cap - 1)), 0)) }
    }.distinctBy { it.tile.id }

    for (item in items) {
        androidx.compose.runtime.key(item.tile.id) {
            val t = item.tile
            when (val p = item.place) {
                Place.Board -> {
                    val free = t.id in state.freeIds
                    TileView(
                        tile = t,
                        center = toPx(t.x, t.y),
                        widthPx = TILE_W * scale,
                        heightPx = TILE_H * scale,
                        rotation = t.rotation,
                        z = 1f + item.boardRank * 0.01f,
                        dimmed = !free && !vm.peeking,
                        alpha = if (vm.peeking && free) 0.28f else 1f,
                        highlight = vm.peeking && t.type in dockTypes,
                        vanishing = false,
                        shakeNonce = if (vm.shakeTileId == t.id) vm.shakeNonce else 0,
                        flipNonce = vm.shuffleNonce,
                        introKey = vm.attempt,
                        introDelayMs = (t.layer.coerceAtMost(12) * 70 + (t.id % 9) * 18),
                    )
                }
                is Place.Dock -> TileView(
                    tile = t, center = slotCenter(p.index), widthPx = dockTileW, heightPx = dockTileH,
                    rotation = 0f, z = 100f + p.index, dimmed = false, alpha = 1f, highlight = false,
                    vanishing = false, shakeNonce = 0, flipNonce = 0, introKey = vm.attempt, introDelayMs = 0,
                )
                is Place.Ghost -> TileView(
                    tile = t, center = slotCenter(p.index), widthPx = dockTileW, heightPx = dockTileH,
                    rotation = 0f, z = 200f, dimmed = false, alpha = 1f, highlight = true,
                    vanishing = true, shakeNonce = 0, flipNonce = 0, introKey = vm.attempt, introDelayMs = 0,
                )
            }
        }
    }

    ComboPopup(vm, Offset(maxWidthPx / 2f, dockTop - gapPx * 3))
}

@Composable
private fun ComboPopup(vm: GameViewModel, anchor: Offset) {
    val popup = vm.comboPopup ?: return
    val anim = remember(popup.second) { Animatable(0f) }
    LaunchedEffect(popup.second) { anim.animateTo(1f, tween(900)) }
    val density = LocalDensity.current
    val t = anim.value
    Text(
        "KOMBO ×${popup.first}!",
        color = Color(0xFFFFEB3B),
        fontWeight = FontWeight.ExtraBold,
        fontSize = 28.sp,
        modifier = Modifier
            .zIndex(500f)
            .offset { IntOffset((anchor.x - with(density) { 80.dp.toPx() }).roundToInt(), (anchor.y - t * 80f).roundToInt()) }
            .width(160.dp)
            .graphicsLayer {
                alpha = 1f - t
                val s = 0.8f + t * 0.4f
                scaleX = s; scaleY = s
            },
        textAlign = TextAlign.Center,
    )
}

@Composable
private fun BoosterBar(vm: GameViewModel, progress: Progress) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
        for (b in Booster.entries) {
            val enabled = vm.state.status == Status.PLAYING && vm.canUse(b)
            val count = progress.boosterCount(b)
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .alpha(if (enabled) 1f else 0.4f)
                    .clickable(enabled = enabled) { vm.onBooster(b) }
                    .padding(4.dp),
            ) {
                Box(contentAlignment = Alignment.TopEnd) {
                    Box(
                        Modifier
                            .size(52.dp)
                            .background(Color.White.copy(alpha = 0.16f), CircleShape)
                            .border(2.dp, Color.White.copy(alpha = 0.3f), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) { Text(b.icon, fontSize = 24.sp) }
                    Box(
                        Modifier
                            .offset(x = 6.dp, y = (-4).dp)
                            .background(if (count > 0) Color(0xFF43A047) else Color(0xFFFFA000), RoundedCornerShape(10.dp))
                            .padding(horizontal = 6.dp, vertical = 1.dp)
                    ) {
                        Text(
                            if (count > 0) "$count" else "${Economy.price(b)}🪙",
                            color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                        )
                    }
                }
                Text(b.label, color = Color.White, fontSize = 11.sp)
            }
        }
    }
}
