package cz.radimixx.trojka.billing

import android.app.Activity
import android.content.Context
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.ConsumeParams
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import cz.radimixx.trojka.data.Progress
import cz.radimixx.trojka.game.Booster
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * Produkty v Google Play Console (Monetizace > Produkty > Jednorázové produkty) musí mít stejná ID.
 * Spotřební se po připsání "spotřebují", aby šly koupit znovu; startovní balíček je jednorázový.
 * Doporučené ceny (CZK) jsou v PLAY_STORE.md.
 */
enum class ShopProduct(
    val productId: String,
    val title: String,
    val description: String,
    val consumable: Boolean,
    val coins: Int,
    val boostersEach: Int,
) {
    COINS_S("coins_500", "Hrst mincí", "500 mincí", true, 500, 0),
    COINS_M("coins_1500", "Měšec mincí", "1 500 mincí", true, 1500, 0),
    COINS_L("coins_4000", "Truhla mincí", "4 000 mincí", true, 4000, 0),
    BOOSTER_PACK("booster_pack", "Balíček pomocníků", "3× každý pomocník (15 ks)", true, 0, 3),
    STARTER("starter_pack", "Startovní balíček", "1 000 mincí + 5× každý pomocník (jen jednou)", false, 1000, 5);

    companion object {
        fun byId(id: String) = entries.firstOrNull { it.productId == id }
    }
}

sealed interface BillingStatus {
    data object Connecting : BillingStatus
    data object Ready : BillingStatus
    data class Unavailable(val message: String) : BillingStatus
}

/** Google Play Billing Library 8 (callback API, bez ktx). */
class BillingManager(
    context: Context,
    private val scope: CoroutineScope,
    private val progress: Progress,
) : PurchasesUpdatedListener {

    private val client: BillingClient = BillingClient.newBuilder(context)
        .setListener(this)
        .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
        .enableAutoServiceReconnection()
        .build()

    private val _status = MutableStateFlow<BillingStatus>(BillingStatus.Connecting)
    val status: StateFlow<BillingStatus> = _status

    private val _products = MutableStateFlow<Map<String, ProductDetails>>(emptyMap())
    val products: StateFlow<Map<String, ProductDetails>> = _products

    /** Krátká zpráva pro UI po nákupu ("Připsáno: …"). */
    val lastMessage = MutableStateFlow<String?>(null)

    fun start() {
        if (client.isReady) return
        _status.value = BillingStatus.Connecting
        client.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(result: BillingResult) {
                if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                    queryProducts()
                    restorePurchases()
                } else {
                    _status.value = BillingStatus.Unavailable(describe(result))
                }
            }

            override fun onBillingServiceDisconnected() {
                // Knihovna se díky enableAutoServiceReconnection() připojí znovu sama.
            }
        })
    }

    fun end() {
        if (client.isReady) client.endConnection()
    }

    private fun queryProducts() {
        val params = QueryProductDetailsParams.newBuilder()
            .setProductList(
                ShopProduct.entries.map {
                    QueryProductDetailsParams.Product.newBuilder()
                        .setProductId(it.productId)
                        .setProductType(BillingClient.ProductType.INAPP)
                        .build()
                }
            ).build()
        client.queryProductDetailsAsync(params) { result, details ->
            val list = details.productDetailsList
            scope.launch {
                _products.value = list.associateBy { it.productId }
                _status.value = when {
                    result.responseCode != BillingClient.BillingResponseCode.OK -> BillingStatus.Unavailable(describe(result))
                    list.isEmpty() -> BillingStatus.Unavailable(
                        "Produkty zatím nejsou v Google Play dostupné (aplikace musí být nainstalovaná z Google Play)."
                    )
                    else -> BillingStatus.Ready
                }
            }
        }
    }

    /** Doručí nákupy, které nebyly připsány (pád aplikace, odložená platba). */
    private fun restorePurchases() {
        val params = QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.INAPP).build()
        client.queryPurchasesAsync(params) { result, purchases ->
            if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                purchases.forEach { handlePurchase(it) }
            }
        }
    }

    fun launchPurchase(activity: Activity, product: ShopProduct): Boolean {
        val details = _products.value[product.productId] ?: return false
        if (!product.consumable && progress.hasOwned(product.productId)) return false
        val flowParams = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(
                listOf(BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(details).build())
            ).build()
        val r = client.launchBillingFlow(activity, flowParams)
        return r.responseCode == BillingClient.BillingResponseCode.OK
    }

    override fun onPurchasesUpdated(result: BillingResult, purchases: MutableList<Purchase>?) {
        when (result.responseCode) {
            BillingClient.BillingResponseCode.OK -> purchases?.forEach { handlePurchase(it) }
            BillingClient.BillingResponseCode.USER_CANCELED -> lastMessage.value = "Nákup zrušen."
            BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> restorePurchases()
            else -> lastMessage.value = "Nákup se nepovedl: ${describe(result)}"
        }
    }

    private fun handlePurchase(purchase: Purchase) {
        if (purchase.purchaseState == Purchase.PurchaseState.PENDING) {
            lastMessage.value = "Platba čeká na dokončení, připíšeme ji automaticky."
            return
        }
        if (purchase.purchaseState != Purchase.PurchaseState.PURCHASED) return
        val products = purchase.products.mapNotNull { ShopProduct.byId(it) }
        if (products.isEmpty()) return

        val onDone: (Boolean) -> Unit = { ok ->
            scope.launch {
                if (ok && !progress.isPurchaseGranted(purchase.purchaseToken)) {
                    products.forEach { grant(it, purchase.quantity.coerceAtLeast(1)) }
                    progress.markPurchaseGranted(purchase.purchaseToken)
                }
            }
        }
        if (products.all { it.consumable }) {
            client.consumeAsync(ConsumeParams.newBuilder().setPurchaseToken(purchase.purchaseToken).build()) { r, _ ->
                onDone(r.responseCode == BillingClient.BillingResponseCode.OK)
            }
        } else if (!purchase.isAcknowledged) {
            client.acknowledgePurchase(
                AcknowledgePurchaseParams.newBuilder().setPurchaseToken(purchase.purchaseToken).build()
            ) { r -> onDone(r.responseCode == BillingClient.BillingResponseCode.OK) }
        } else {
            onDone(true)
        }
    }

    private fun grant(product: ShopProduct, quantity: Int) {
        if (!product.consumable) {
            if (progress.hasOwned(product.productId)) return
            progress.setOwned(product.productId)
        }
        if (product.coins > 0) progress.addCoins(product.coins * quantity)
        if (product.boostersEach > 0) Booster.entries.forEach { progress.addBooster(it, product.boostersEach * quantity) }
        lastMessage.value = "Připsáno: ${product.title}. Díky!"
    }

    private fun describe(r: BillingResult): String =
        r.debugMessage.ifBlank { "kód ${r.responseCode}" }
}
