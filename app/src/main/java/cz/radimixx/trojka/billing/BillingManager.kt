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
import com.android.billingclient.api.acknowledgePurchase
import com.android.billingclient.api.consumePurchase
import com.android.billingclient.api.queryProductDetails
import com.android.billingclient.api.queryPurchasesAsync
import cz.radimixx.trojka.data.Progress
import cz.radimixx.trojka.game.Booster
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * Produkty v Google Play Console (Monetizace > Produkty v aplikaci) musí mít stejná ID.
 * Spotřební (consumable) se po připsání "spotřebují", aby šly koupit znovu;
 * startovní balíček je jednorázový (acknowledge, nekonzumuje se).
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
    BOOSTER_PACK("booster_pack", "Balíček pomocníků", "3× každý pomocník", true, 0, 3),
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

class BillingManager(
    context: Context,
    private val scope: CoroutineScope,
    private val progress: Progress,
) : PurchasesUpdatedListener {

    private val client: BillingClient = BillingClient.newBuilder(context)
        .setListener(this)
        .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
        .build()

    private val _status = MutableStateFlow<BillingStatus>(BillingStatus.Connecting)
    val status: StateFlow<BillingStatus> = _status

    private val _products = MutableStateFlow<Map<String, ProductDetails>>(emptyMap())
    val products: StateFlow<Map<String, ProductDetails>> = _products

    /** Krátká zpráva pro UI po nákupu ("Připsáno: 500 mincí"). */
    val lastMessage = MutableStateFlow<String?>(null)

    fun start() {
        if (client.isReady) return
        _status.value = BillingStatus.Connecting
        client.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(result: BillingResult) {
                if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                    scope.launch {
                        queryProducts()
                        restorePurchases()
                    }
                } else {
                    _status.value = BillingStatus.Unavailable(describe(result))
                }
            }

            override fun onBillingServiceDisconnected() {
                _status.value = BillingStatus.Unavailable("Spojení s Google Play bylo přerušeno.")
            }
        })
    }

    fun end() {
        if (client.isReady) client.endConnection()
    }

    private suspend fun queryProducts() {
        val params = QueryProductDetailsParams.newBuilder()
            .setProductList(
                ShopProduct.entries.map {
                    QueryProductDetailsParams.Product.newBuilder()
                        .setProductId(it.productId)
                        .setProductType(BillingClient.ProductType.INAPP)
                        .build()
                }
            ).build()
        val result = client.queryProductDetails(params)
        val list = result.productDetailsList.orEmpty()
        _products.value = list.associateBy { it.productId }
        _status.value = if (list.isEmpty()) {
            BillingStatus.Unavailable("Produkty nejsou v Google Play dostupné (aplikace musí být nainstalovaná z Google Play, např. přes interní testování).")
        } else BillingStatus.Ready
    }

    /** Doručí nákupy, které nebyly připsány (pád aplikace, odložená platba). */
    private suspend fun restorePurchases() {
        val params = QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.INAPP).build()
        val result = client.queryPurchasesAsync(params)
        result.purchasesList.forEach { handlePurchase(it) }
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
            BillingClient.BillingResponseCode.OK -> purchases?.forEach { p -> scope.launch { handlePurchase(p) } }
            BillingClient.BillingResponseCode.USER_CANCELED -> lastMessage.value = "Nákup zrušen."
            BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> scope.launch { restorePurchases() }
            else -> lastMessage.value = "Nákup se nepovedl: ${describe(result)}"
        }
    }

    private suspend fun handlePurchase(purchase: Purchase) {
        if (purchase.purchaseState == Purchase.PurchaseState.PENDING) {
            lastMessage.value = "Platba čeká na dokončení, připíšeme ji automaticky."
            return
        }
        if (purchase.purchaseState != Purchase.PurchaseState.PURCHASED) return
        val products = purchase.products.mapNotNull { ShopProduct.byId(it) }
        if (products.isEmpty()) return

        val consumable = products.all { it.consumable }
        val ok = if (consumable) {
            val r = client.consumePurchase(ConsumeParams.newBuilder().setPurchaseToken(purchase.purchaseToken).build())
            r.billingResult.responseCode == BillingClient.BillingResponseCode.OK
        } else if (!purchase.isAcknowledged) {
            val r = client.acknowledgePurchase(
                AcknowledgePurchaseParams.newBuilder().setPurchaseToken(purchase.purchaseToken).build()
            )
            r.responseCode == BillingClient.BillingResponseCode.OK
        } else true

        if (!ok || progress.isPurchaseGranted(purchase.purchaseToken)) return
        products.forEach { grant(it, purchase.quantity.coerceAtLeast(1)) }
        progress.markPurchaseGranted(purchase.purchaseToken)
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
