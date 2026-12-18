# Trojka 🍎🍎🍎

Vrstvená puzzle hra pro Android ve stylu „najdi 3 stejné karty“ (Tile Match / Triple Tile).
Kotlin + Jetpack Compose, Google Play Billing.

**Stažení APK:** každý push do `main` sestaví APK a vydá ho v [Releases](../../releases/latest).

## 1. Proč Kotlin + Compose a ne Unity

| | Compose | Unity |
|---|---|---|
| 2D karty, max. ~200 objektů na obrazovce | bohatě stačí (každá karta = lehký composable s GPU vrstvou) | zbytečně silný engine |
| Plynulé animace přesunu | `animateOffsetAsState` + pružiny, 60/120 fps | Animator/DOTween |
| Velikost APK | ~6–8 MB | 25–40 MB (runtime) |
| Google Play Billing | oficiální `billing-ktx`, přímo | plugin Unity IAP (další vrstva) |
| Testování logiky | čistý Kotlin, JUnit v CI | Play Mode testy |
| Tvoje dosavadní projekty (Fíbí, MaBri, SortDesk) | stejný stack a build | nový nástroj |

Unity by dávalo smysl až pro 3D, částicové efekty ve velkém nebo vydání i na iOS z jednoho kódu.

## 2. Datový model a generátor

- `TileType` – enum 30 typů (emoji jako zástupná grafika + barva hrany).
- `Tile(id, type, x, y, layer, rotation)` – karta je natočený obdélník 1 × 1,2 jednotky.
- **Překrytí:** `BoardIndex` jednou spočítá, které karty z vyšších vrstev překrývají danou kartu o víc než 3 % plochy (přesný průnik polygonů, funguje i pro natočené karty). Karta je volná, když žádná z nich už neleží na ploše.
- **Hit-test viditelné části:** ťuknutí vrátí nejvrchnější kartu, jejíž polygon obsahuje bod. Ťuk na viditelný okraj spodní karty ji proto zasáhne správně.
- **Layouty:** Pyramida, Kříž, Diamant, Rám (mřížka v půlbuňkách, každá vrstva posunutá o půl karty, takže ze spodní karty zůstanou vidět ~¾), Hromada (rozházené natočené karty), boční „hromádky“ (z karty je vidět jen proužek) a slepé zóny (horní vrstva přesně nad spodní).
- **Obtížnost (`LevelSpec.forLevel`)**: roste počet vrstev, velikost plochy, počet aktivních typů (5 → 30 kolem levelu 40), náklon karet, hromádky, slepé zóny, časový limit (každý 3. level od 10.) a hlavně „prokládání“ trojic.

### Garance řešitelnosti
1. Počet karet se ořízne na násobek 3.
2. Z grafu blokování se vybere náhodné platné pořadí odebírání (vždy karta, nad kterou nic neleží; graf je acyklický, takže pořadí existuje vždy).
3. Symboly se přiřadí po trojicích podél tohoto pořadí tak, aby zásobník při sledování plánu nikdy neměl víc než 6 karet (max. 3 rozpracované trojice).

Kdo by táhl přesně podle plánu, vždy vyhraje. CI test přehraje plán všech levelů 1–80 přes skutečný engine. Shuffle používá stejný algoritmus pro zbývající karty a karty v zásobníku bere jako rozpracované trojice, takže po zamíchání zase existuje vítězná cesta.

## 3. Herní smyčka
`GameEngine` (čistý Kotlin): ťuk → hit-test → kontrola volnosti → vložení do zásobníku vedle stejného typu → odstranění trojic (kombo do 4 s, ×1 až ×5) → výhra (prázdná plocha) / prohra (plný zásobník nebo čas). UI vykresluje všechny karty v jedné smyčce s klíčem `id`, takže přelet plocha → zásobník, návrat při Undo i mizení trojice jsou plynulé animace stejného objektu.

## 4. Monetizace bez pay-to-win
- Každý level jde dohrát bez pomocníků (garantuje generátor, ověřuje CI).
- Start: 200 mincí + 3× každý pomocník, denní dárek, odměna 25–45 mincí za level.
- 3 hvězdy jen bez pomocníků, takže placená pomoc nedá „lepší“ výsledek.
- +1 slot max. 1× za level, cena záchrany roste (150, 300, …).
- Google Play produkty: `coins_500`, `coins_1500`, `coins_4000`, `booster_pack` (spotřební), `starter_pack` (jednorázový). Nákupy se konzumují / potvrzují a tokeny se ukládají kvůli dvojímu připsání; nevyřízené nákupy se doručí při dalším spuštění.
- Do produkce: přidat ověření nákupů na serveru (Google Play Developer API).

## Struktura
```
game/     TileType, Geometry, Tile, BoardIndex, LevelSpec, Layouts, LevelGenerator, GameEngine
data/     Progress (uložený postup), Economy (ceny, odměny)
billing/  BillingManager (Google Play Billing 7)
ui/       GameViewModel, GameScreen, TileView, MenuScreen, ShopScreen
test/     GeneratorTest (řešitelnost, Shuffle, Undo/Magnet, hit-test, geometrie)
```

## Nákupy v praxi
APK z GitHubu nákupy neumí (Google Play je povolí jen u aplikace nainstalované z Play). Pro test: nahrát release AAB do **interního testování** v Play Console, založit produkty se stejnými ID a přidat licenční testery.
