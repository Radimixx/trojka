package cz.radimixx.trojka.game

/**
 * Katalog 30 typů karet. Symbol je zatím emoji (zástupná grafika),
 * [tint] je barva "hrany" karty (ARGB), která pomáhá rozlišit typy i na malých kartách.
 * Při výměně za vlastní grafiku stačí přidat pole s ID drawable a v TileView ho vykreslit.
 */
enum class TileType(val symbol: String, val tint: Long) {
    APPLE("🍎", 0xFFE53935),
    LEMON("🍋", 0xFFFDD835),
    GRAPES("🍇", 0xFF8E24AA),
    STRAWBERRY("🍓", 0xFFD81B60),
    CHERRY("🍒", 0xFFC62828),
    PEACH("🍑", 0xFFFF8A65),
    PINEAPPLE("🍍", 0xFFFFB300),
    KIWI("🥝", 0xFF7CB342),
    CARROT("🥕", 0xFFFB8C00),
    CORN("🌽", 0xFFFFCA28),
    MUSHROOM("🍄", 0xFFB71C1C),
    CACTUS("🌵", 0xFF2E7D32),
    SUNFLOWER("🌻", 0xFFF9A825),
    BLOSSOM("🌸", 0xFFF48FB1),
    CLOVER("🍀", 0xFF43A047),
    MOON("🌙", 0xFF5C6BC0),
    STAR("⭐", 0xFFFFC107),
    SUN("🌞", 0xFFFF9800),
    BOLT("⚡", 0xFFFFEB3B),
    FIRE("🔥", 0xFFF4511E),
    DROP("💧", 0xFF1E88E5),
    SNOWMAN("⛄", 0xFF4FC3F7),
    GEM("💎", 0xFF00ACC1),
    BELL("🔔", 0xFFFFD54F),
    BALLOON("🎈", 0xFFE53935),
    GIFT("🎁", 0xFFAB47BC),
    DICE("🎲", 0xFF546E7A),
    PUZZLE("🧩", 0xFF26A69A),
    FISH("🐟", 0xFF29B6F6),
    BUTTERFLY("🦋", 0xFF3949AB);

    companion object {
        const val COUNT = 30
    }
}
