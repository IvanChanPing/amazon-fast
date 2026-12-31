package com.amazonfast.app

import android.content.SharedPreferences
import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Base64
import android.webkit.CookieManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONArray
import org.json.JSONObject

/** One colour spot on a card: `c` = colour as the page writes it, `asin` = the product in that colour (empty = not known), `photo` = for patterns. */
data class Dot(val c: String, val name: String, val asin: String, val photo: String = "", val on: Boolean = false)
data class Item(
    val asin: String, val title: String, val price: String, val rating: String, val reviews: String, val bought: String,
    val delivery: String, val badge: String, val photo: String, val sponsored: Boolean, val typical: String = "",
    val off: String = "", val color: String = "", val dots: List<Dot> = emptyList(), val add: Boolean = false, // "-33%", chosen colour, colour dots, has its own Add to cart (stores only)
    val brand: String = "", // only where Amazon writes it apart from the title
    val deal: String = "", val ends: Long = 0, // "Limited time deal"; when the deal is over, if Amazon says so. `off` is "22% off" then
)
/** One tile of a store. `shape` = width : height, 0 = not known. `goods` = a product with its price under it, `half` = two stand side by side. */
data class Spot(val half: Boolean, val goods: Boolean, val photo: String, val shape: Float, val url: String, val name: String, val words: String, val price: String, val film: String)
/** One block of a store page: tiles, row (to swipe), grid (two side by side), one (a single wide card) or doors (small pictures with a name under them, on the deals page). */
data class Block2(val kind: String, val title: String, val url: String, val spots: List<Spot>, val items: List<Item>)
/** A brand's store page or a best seller list. `menu` = all its pages as a tree, `you` = address of the tab "For You", `left` = places Amazon fills only when they come into view. */
data class Shelves(val title: String, val brand: String, val hero: String, val heroShape: Float, val menu: Filter?, val you: String, val parts: List<Block2>, val left: Int, val done: Boolean, val tabs: List<Filter> = emptyList()) // tabs = the groups of the deals page
/** One picture on the home page that leads somewhere, and the card it stands in; `big` = the tall pictures at the top. */
/** One thing to tap in a section of the home page. `shape` = width : height of its picture, `off` = "25% off", `light` = its words are white. */
data class Way(val name: String, val url: String, val photo: String, val price: String, val sub: String = "", val off: String = "", val shape: Float = 1f, val light: Boolean = false)
/** One section of the home page, told by what is in it (Home.kt draws it). `sign` = small picture such as "Join Prime", `ends` = when a countdown is over. */
data class Card(
    val big: Boolean, val title: String, val sub: String, val light: Boolean, val url: String, val ad: Boolean, val items: List<Way>,
    val photo: String = "", val sign: String = "", val film: String = "", val note: String = "", val ground: String = "", val ends: Long = 0, val foot: Way? = null, val under: String = "",
    val loops: Int = 0, val end: String = "", // how often the film runs (0 = for ever) and the picture that stays after it
) {
    val face get() = photo.ifEmpty { ground }
    val key = "$title ${photo.ifEmpty { items.firstOrNull()?.run { photo.ifEmpty { url } } ?: url }}"
}
/** How far the film of a big picture has got. It goes on from there when its picture is in front again, and after its last round it stays at its end, as on Amazon's page. */
class Run {
    var at = 0 // ms
    var rounds = 0
    var half by mutableStateOf(false) // past its middle: time to have the picture ready that stays
    var over by mutableStateOf(false)
    private var since = 0L
    private var free = 0L

    fun starts() { since = SystemClock.uptimeMillis() }

    /** One round is over, or it was stopped. */
    fun rests() {
        if (since > 0) free = SystemClock.uptimeMillis() + 500
        since = 0
    }

    /** The row waits for a running film: until its round is over and half a second longer, 9 s at most. Seen on Amazon's page: only for films with a number of rounds. */
    fun holds(): Boolean {
        val now = SystemClock.uptimeMillis()
        return (since > 0 && now - since < 9000) || now < free
    }

    fun again(loops: Int) {
        at = 0
        rounds = (loops - 1).coerceAtLeast(0)
        half = false
        over = false
    }
}
/** A round button above the results; `options` empty = one tap does it. */
data class Filter(val name: String, val url: String, val on: Boolean, val options: List<Filter>)
/** One thing Amazon recognised in a photo: where (0..1 of width and height) and the products that look like it, best first. */
class Found(val box: Rect, val asins: List<String>)
/** What Amazon suggests while typing, with a small picture. */
data class Hint(val words: String, val photo: String)
/** Where photos stand in a page: the whole box, and the part of it that the list or the bar does not cut off. One object for each place. */
class Place {
    var box = Rect.Zero
    var seen = Rect.Zero
}
/** The full-screen photo viewer: which photos, which one, and the place in the page the tapped photo comes from and goes back to. */
class Zoom(val photos: List<String>, start: Int, val from: Place) {
    var at by mutableIntStateOf(start)
    var open by mutableStateOf(true) // false = it is on its way back into the page
    var there by mutableStateOf(false) // the viewer really has the photo to draw; until then the page keeps its own
}
/** The quick look (QuickLook.kt): which product it shows now and what its card already knew. `open` = false while it goes down again. */
class Quick(val from: Item) {
    var asin by mutableStateOf(from.asin)
    var open by mutableStateOf(true)
}
/** One colour or size. `note` = what Amazon writes instead of a price, "2 options from $20.32"; `was` = old price, `deal` = "Limited time", `day` = "Sat, Jan 2" behind the prime sign. */
data class Option(
    val asin: String, val label: String, val photo: String, val on: Boolean, val note: String,
    val price: String = "", val was: String = "", val deal: String = "", val day: String = "", val prime: Boolean = false,
)
/**
 * What stands round the price on Amazon's page. `deal` = "Limited time deal", `before` = "List Price" or "Typical price" and `why` = Amazon's explanation of it,
 * `keep` = "Customers usually keep this item.", `low` = "365-day low price", `lines` = the delivery lines in pieces with "b" for bold and "g" for green,
 * `fast` = "Two-Day" behind the prime sign, `leaf` = "Shorter shipping distance" with its explanation, `late` = "Add to Saturday's delivery",
 * `guide` = there is a size guide, `finder` = there is "Find your size".
 */
data class Terms(
    val deal: String, val before: String, val why: String, val keep: String, val low: String, val lines: List<List<Pair<String, String>>>, val prime: Boolean, val fast: String,
    val leaf: String, val leafSays: String, val late: String, val guide: Boolean, val finder: Boolean,
)
/** The low panel from below with an explanation by Amazon (InfoPanel in QuickLook.kt). `leaf` = with the green leaf in front of its heading. */
class Info(val title: String, val text: String, val leaf: Boolean = false) {
    var open by mutableStateOf(true)
}
data class Film(val title: String, val url: String, val photo: String, val long: String)
data class Choice(val name: String, val now: String, val options: List<Option>)
data class Product(
    val title: String, val brand: String, val price: String, val typical: String, val savings: String, val rating: String, val reviews: String,
    val availability: String, val delivery: String, val photos: List<String>, val choices: List<Choice>,
    val canAdd: Boolean, val top: Boolean, val done: Boolean, val parts: List<Part>, val related: List<Others>, val opinions: Opinions?,
    val badge: String, val films: List<Film>, val path: List<Filter>, val brandUrl: String,
    val early: Boolean, val gone: Boolean, // not out yet, to be ordered in advance; not to be had now
    val offers: String, // only other sellers have it: "1 option from $18.90"
    val most: Int, // so many of it can go into the cart at once
    val others: String, // others sell it too: "New (2) from $21.58"
    val terms: Terms,
)
/** One seller in the list of all sellers. `n` = its place in Amazon's list, `state` = New or Used, `say` = "95% positive ...", `can` = has an Add to Cart button. */
data class Offer(
    val n: Int, val state: String, val note: String, val price: String, val delivery: String, val from: String, val by: String, val rating: String, val say: String,
    val can: Boolean, val added: Boolean, val failed: Boolean,
)
/** The sheet with all sellers of one product (Sellers.kt). `list` is null until Amazon has sent it. */
class Market(val asin: String, val title: String) {
    var open by mutableStateOf(true)
    var list by mutableStateOf<List<Offer>?>(null)
    var say by mutableStateOf("") // what Amazon writes when there is nobody
    var more by mutableStateOf(false)
    var note by mutableStateOf("")
    var added by mutableStateOf<Set<String>>(emptySet())
    fun tag(o: Offer) = "$asin ${o.by} ${o.state} ${o.price}" // not its place: Amazon may send the list in another order next time
}

/** One line of a product part: h heading, p text, li point, row name (a) + value (b), img picture address. */
data class Block(val k: String, val a: String, val b: String)
data class Part(val id: String, val title: String, val blocks: List<Block>)
/** A row of other products; `ad` = Amazon marks it as sponsored, and so do we. */
data class Others(val title: String, val ad: Boolean, val items: List<Item>)
data class Topic(val name: String, val count: String, val mood: String)
data class Review(val name: String, val stars: String, val title: String, val date: String, val body: String, val verified: Boolean, val photos: List<String>)
/** `signIn` = Amazon shows the single reviews only after signing in. */
data class Opinions(val signIn: Boolean,val rating: String, val total: String, val say: String, val topics: List<Topic>, val bars: List<Pair<String, Int>>, val list: List<Review>)
/** One line of the cart with all that Amazon writes there. `was` = "Typical price: $23.98", `day` = the bold part of `delivery`, `few` = the stock line is a warning, `tick` = its tick box (null = it has none). */
data class CartItem(
    val id: String, val asin: String, val title: String, val price: String, val quantity: String, val photo: String,
    val facts: List<String> = emptyList(), val deal: String = "", val off: String = "", val was: String = "", val unit: String = "", val prime: Boolean = false, val delivery: String = "", val day: String = "",
    val returns: String = "", val stock: String = "", val few: Boolean = false, val options: List<String> = emptyList(), val save: Boolean = false, val tick: Boolean? = null,
    val group: String = "", val by: String = "",
)
/** A heading between the products when the cart is sorted by category or delivery. `on` = its tick box, which stands for all products under it (null = it has none). */
data class CartGroup(val id: String, val name: String, val count: String, val on: Boolean?)
/** `gift` = the tick at "Send as a gift" (null = not offered), `hint` = what is missing for free delivery, `more` = rows of other products under the cart. */
data class Cart(val items: List<CartItem>, val subtotal: String, val checkout: Boolean, val saved: List<CartItem> = emptyList(), val gift: Boolean? = null, val hint: String = "", val more: List<Others> = emptyList(),
    val select: String = "", val sorts: List<Filter> = emptyList(), val groups: List<CartGroup> = emptyList(), val notes: List<String> = emptyList(), val buying: Int? = null, // buying = how many things are ticked, if not all of them are; select = "all" or "none": what Amazon's link does now; sorts = the ways to sort
)
internal const val GIFT = "gift" // stands in `busy` while Amazon notes the gift tick

/** Which screen is on top. Every one put on the stack is one Back. */
sealed class Page(val key: String) {
    data object Home : Page("home")
    data object Typing : Page("typing")
    data object Menu : Page("menu")
    data class Results(val list: Listing) : Page("results${list.n}")
    data class Store(val url: String, val name: String, val n: Int) : Page("store$n")
    data object Lens : Page("lens") // searching with a photo or a barcode
    data class Detail(val asin: String, val from: Item?, val n: Int, val fly: String = "") : Page("detail$n")
    data object InCart : Page("cart")
    data object Account : Page("account")
    data class Web(val engine: Engine, val title: String, val why: String) : Page("web$why")
}

/** One list of results with all that belongs to it. Every results page on the stack has its own, so a brand's list on top of a product leaves the list below as it was. */
/** A film ad over the results: silent until the person wants the sound, with the product it is for. */
data class AdFilm(val url: String, val photo: String, val sound: Boolean, val item: Item)

class Listing(val n: Int) {
    var film by mutableStateOf<AdFilm?>(null)
    var query by mutableStateOf("")
    var label by mutableStateOf("") // stands in the search field instead of the words, after a photo search
    val items = mutableStateListOf<Item>()
    var searching by mutableStateOf(false)
    var note by mutableStateOf("")
    var filters by mutableStateOf<List<Filter>>(emptyList())
    var ideas by mutableStateOf<List<Filter>>(emptyList())
    var grid by mutableStateOf(false)
    var panel by mutableStateOf<List<Filter>>(emptyList())
    var total by mutableStateOf("")
    var marks by mutableStateOf<Set<String>>(emptySet()) // the filters that are chosen, as "p_123:3271"; with "Show results" they become `done`
    var done by mutableStateOf<Set<String>>(emptySet()) // the filters of the results on screen
    var root = "" // the words that were searched for, before a filter such as "Women's" changed them
    var extra: Set<String> = emptySet() // what Amazon itself adds to every address of this list, a department for example
    var form = "" // one of Amazon's own addresses on the page, the pattern for ours
    var raw: List<Filter> = emptyList()
    val groups = HashMap<String, String>() // Amazon's number of a filter's group, by its key
    var nothing by mutableStateOf(false)
    var asked = "" // address of the search on screen
    var words = "" // search words in the address that is loading; Amazon's page must say the same ones
    var next = ""
    var pageNo = 1
    var firstSeen = false
    var shopAll = false // one of Amazon's "Shop all" pages: other filter addresses, and more products come by moving the page down
    var stuck = 0 // how often moving down brought nothing
}

private const val HOME = "https://www.amazon.com"
private val PART = Regex(",(?=[\\w-]+:)")
private val ONE = setOf("s", "k", "n", "p_36", "p_72", "p_90", "p_n_date") // order, words, department, price, stars, delivery day, age: only one at a time
private val OURS = setOf("k", "s", "rh", "rnid", "page", "qid", "ref", "ds", "dib", "dib_tag", "crid", "sprefix") // written anew or left out in an address of ours

private fun words(url: String) = Uri.parse(url).let { if (it.isHierarchical) it.getQueryParameter("k") ?: "" else "" }

/** The filters in a search address, one by one. Amazon writes rh=p_36:1000-1500,p_123:3271|110955 - a comma between groups, a line between choices of one group. */
private fun choices(url: String): Set<String> {
    val u = Uri.parse(url)
    if (!u.isHierarchical) return emptySet()
    val out = LinkedHashSet<String>()
    u.getQueryParameter("rh")?.split(PART)?.forEach { p ->
        val key = p.substringBefore(':')
        if (key == "n") out.add(p) else p.substringAfter(':', "").split('|').forEach { if (it.isNotEmpty()) out.add("$key:$it") }
    }
    u.getQueryParameter("s")?.let { if (it.isNotEmpty()) out.add("s:$it") }
    return out
}

private fun leaves(all: List<Filter>): List<Filter> = all.flatMap { if (it.options.isEmpty()) listOf(it) else leaves(it.options) }
private fun Filter.parts() = url.split("\n")
private val PAGE_ID = Regex("page/([0-9A-Fa-f-]{36})")
private val BROWSE = Regex("^(/[^/]+)?/b(/|$)") // "Shop all ..." pages: mostly a list of products like search results, sometimes only pictures
private const val MORE = "#more"
/** Keep shopping for, Lists, Buy Again: the person's own pages beside the cart, drawn by the store screen under the cart's tabs. */
internal val MINE = Regex("^/mh(/|$)|^/hz/wishlist(/|$)|^/(gp/)?buyagain(/|$)")
private val SHELF = Regex("^/stores/.*page/|^/gp/(bestsellers|new-releases|movers-and-shakers|most-wished-for|most-gifted)(/|$)|/zgbs(/|$)|^/(gp/goldbox|goldbox|deals|events|coupons)(/|$)")
/** Two addresses of the same store page: Amazon writes it with and without the brand's name. */
internal fun samePage(a: String, b: String) = PAGE_ID.find(a)?.groupValues?.get(1).let { if (it != null) it == PAGE_ID.find(b)?.groupValues?.get(1) else a.trimEnd('/') == b.trimEnd('/') }
private const val CART = "$HOME/gp/aw/c"
private const val ORDERS = "$HOME/gp/css/order-history"
private val LINK = Regex("amazon\\.com/.*(?:dp|gp/product|gp/aw/d)/([A-Z0-9]{10})|^(B0[A-Z0-9]{8})$")
private fun JSONArray?.objects(): List<JSONObject> = if (this == null) emptyList() else (0 until length()).map { getJSONObject(it) }
private fun JSONObject.words(name: String) = optJSONArray(name).let { a -> List(a?.length() ?: 0) { a!!.optString(it) } }
private fun JSONObject.dots() = optJSONArray("dots").objects().map { Dot(it.optString("c"), it.optString("name"), it.optString("asin"), it.optString("photo"), it.optBoolean("on")) }
private fun JSONArray?.strings(): List<String> = if (this == null) emptyList() else (0 until length()).map { getString(it) }

/** Everything the screens show, filled by the unseen Amazon pages. Main thread only. `onWeb` brings a real page to the front, or none. */
class Shop(private val kept: SharedPreferences, make: (String, (Engine, JSONObject) -> Unit, (Engine, String) -> Unit) -> Engine, private val onWeb: (Engine?) -> Unit) {
    private val main = Handler(Looper.getMainLooper())
    val stack = mutableStateListOf<Page>(Page.Home)
    val top get() = stack.last()

    /** Something else is on the screen: the pages whose buttons can be pressed there stay awake, all others may rest. */
    fun looking() {
        detail.needed = top is Page.Detail || quick?.open == true || market?.open == true
        basket.needed = top == Page.InCart
    }
    var query: String
        get() = list.query
        private set(v) { list.query = v }
    var list by mutableStateOf(Listing(0)) // the list the person works with now
        private set
    val items get() = list.items
    var searching: Boolean
        get() = list.searching
        private set(v) { list.searching = v }
    var note: String
        get() = list.note
        private set(v) { list.note = v }
    val products = mutableStateMapOf<String, Product>()
    var productNote by mutableStateOf("")
        private set
    var cart by mutableStateOf<Cart?>(null)
        private set
    var cartNote by mutableStateOf("")
        private set
    var count by mutableStateOf<Int?>(null)
        private set
    var busy by mutableStateOf("") // product being added, or cart line being changed
        private set
    var added by mutableStateOf("") // product that was just added
        private set
    var addedNote by mutableStateOf("") // "3 added to cart", counted by Amazon's own cart number
        private set
    val amounts = mutableStateMapOf<String, Int>() // chosen quantity by product, only where it is more than one
    var signedIn by mutableStateOf<Boolean?>(null)
        private set
    var hello by mutableStateOf("") // first name, as Amazon greets; shown on the You page, never in the log
        private set

    var cards by mutableStateOf<List<Card>?>(null) // the home page
    var shops by mutableStateOf<List<Way>>(emptyList()) // the row of links at its top
    var joinUrl by mutableStateOf("") // "Create an account"
    private var homeLeft = ""
        private set
    var homeNote by mutableStateOf("")
        private set
    var typed by mutableStateOf("") // what stands in the search field while typing
        private set
    var hints by mutableStateOf<List<Hint>>(emptyList())
        private set
    var recent by mutableStateOf(kept.getString("recent", "")!!.split("\n").filter { it.isNotEmpty() }) // stays on this phone, never in the log
        private set
    var filters: List<Filter>
        get() = list.filters
        private set(v) { list.filters = v }
    var ideas: List<Filter>
        get() = list.ideas
        private set(v) { list.ideas = v }
    var grid: Boolean
        get() = list.grid
        private set(v) { list.grid = v }
    var panel: List<Filter>
        get() = list.panel
        private set(v) { list.panel = v }
    var total: String
        get() = list.total
        private set(v) { list.total = v }
    var panelOpen by mutableStateOf(false)
    var drop by mutableStateOf("") // name of the one filter that is unrolled under its button
    var label: String
        get() = list.label
        private set(v) { list.label = v }
    var nothing: Boolean
        get() = list.nothing
        private set(v) { list.nothing = v }
    var menu by mutableStateOf(runCatching { JSONArray(kept.getString("menu", "[]")).objects().map(::filter) }.getOrDefault(emptyList())) // the website's departments, from last time until the new ones are there
        private set
    var menuNote by mutableStateOf("")
        private set
    var seen by mutableStateOf<ImageBitmap?>(null) // the photo to search with
        private set
    var found by mutableStateOf<List<Found>?>(null)
        private set
    var album by mutableStateOf<Album?>(null) // the sheet with the photos of the phone
    var lensBusy by mutableStateOf(false)
        private set
    var lensNote by mutableStateOf("")
        private set
    var zoom by mutableStateOf<Zoom?>(null)
    var quick by mutableStateOf<Quick?>(null)
    var market by mutableStateOf<Market?>(null)
    var info by mutableStateOf<Info?>(null)
    var barAway by mutableStateOf(false) // the product page puts Add to Cart where the bottom bar stands
    var tint by mutableStateOf<Color?>(null) // colour of the big picture on the home page; the top bar takes it on
    val runs = HashMap<String, Run>() // by the address of the film
    var rowOver by mutableStateOf(false) // the big pictures have gone round once, or a finger has touched them: they do not move by themselves any more
    var homeAway by mutableStateOf(false) // the coloured top of the home page is no longer behind the search field
    var homeDown by mutableStateOf(false) // the home page is being moved towards its end: shop buttons away, white veil behind the search field
    var film by mutableStateOf<Film?>(null) // product video that is playing
    val shelves = mutableStateMapOf<String, Shelves>() // store pages and best seller lists, by address
    var shelfNote by mutableStateOf("")
        private set
    var storeMenu by mutableStateOf(false) // the drawer with a store's pages is out
    var storeAt by mutableStateOf<List<Filter>>(emptyList()) // the branches of the store's menu that are open, outermost first
    var storeSearch by mutableStateOf(false) // the search field of a store is unrolled
    var tried by mutableStateOf("") // product that was last asked to go into the cart
        private set
    private var shelfWanted = ""
    private var lists = 0
    private var loadedFor: Listing? = null // the list the unseen search page is working for

    private var signInUrl = ""
    private var asked: String
        get() = list.asked
        set(v) { list.asked = v }
    private var menuAt = 0L
    private var photoNo = 0
    private var photoAt = 0L
    private var toSend = "" // the photo, waiting for Amazon's photo search page
    private var photo: (() -> Bitmap)? = null
    private var next: String
        get() = list.next
        set(v) { list.next = v }
    private var pageNo: Int
        get() = list.pageNo
        set(v) { list.pageNo = v }
    private var firstSeen: Boolean
        get() = list.firstSeen
        set(v) { list.firstSeen = v }
    private var wanted = "" // the product the detail page was asked for
    private var addWanted = "" // add this one as soon as its page is there
    private var opened = 0
    private var checkoutWanted = false
    private var leftCart = false
    private var sawSignIn = false
    private var stepSeen = ""
    private var belowSeen = ""
    private val shapesSeen = HashSet<String>()

    private val front = make("home", ::onState, ::onProblem)
    private val results = make("search", ::onState, ::onProblem)
    private val detail = make("product", ::onState, ::onProblem)
    private val basket = make("cart", ::onState, ::onProblem)
    private val account by lazy { make("account", ::onState, ::onProblem) }
    private val lens by lazy { make("photo", ::onState, ::onProblem) }
    private val mall by lazy { make("store", ::onState, ::onProblem) }

    init {
        front.load("$HOME/")
        main.postDelayed({ if (basket.startedAt == 0L) loadCart() }, 3000) // after the home page, so that both share one session
    }

    private fun now() = SystemClock.uptimeMillis()
    private fun since(e: Engine) = now() - e.startedAt
    private fun kindOf(e: Engine) = e.last?.optString("t") ?: ""

    // ---- what the person does ----

    fun search(q: String) {
        if (q.isBlank()) return
        LINK.find(q.trim())?.let { m -> // a pasted Amazon link or product number opens that product
            open(m.groupValues.drop(1).first { it.isNotEmpty() })
            return
        }
        remember(q.trim())
        go("$HOME/s?k=${Uri.encode(q.trim())}", true)
    }

    /** Any search address of Amazon: a filter, a suggestion, a picture on the home page. `anew` = from the start, not a filter on this list.
     *  `called` = what the search field says instead of the words; such a list lies on top of the page it came from. */
    fun go(url: String, anew: Boolean = false, called: String = "", over: Boolean = called.isNotEmpty(), keep: Boolean = false) {
        if (anew) list = Listing(++lists)
        if (!keep) { // other words or another start: no choice of before is left
            list.root = words(url)
            list.marks = choices(url)
        }
        list.done = list.marks
        list.raw = emptyList()
        asked = url
        nothing = false
        query = Uri.parse(url).getQueryParameter("k") ?: query
        items.clear()
        list.film = null
        next = ""
        pageNo = 1
        note = ""
        searching = true
        firstSeen = false
        if (anew) {
            label = called
            panel = emptyList()
            total = ""
            panelOpen = false
            drop = ""
            filters = emptyList()
            ideas = emptyList()
        }
        if (anew) {
            if (!over) while (stack.size > 1) stack.removeAt(stack.lastIndex)
            stack.add(Page.Results(list))
        }
        load(url)
    }

    private fun load(url: String) {
        list.words = Uri.parse(url).getQueryParameter("k") ?: ""
        loadedFor = list
        results.load(url)
    }

    fun isOn(f: Filter): Boolean = if (f.options.isEmpty()) f.url.isNotEmpty() && list.marks.containsAll(f.parts()) else f.options.any(::isOn)

    /** How many filters are chosen: the number on the button with the sliders. */
    fun chosen() = leaves(filters + panel).filter(::isOn).distinctBy { it.url }.size

    val changed get() = list.marks != list.done

    /** A tap on a choice only marks it, or takes the mark away. Nothing loads before "Show results". */
    fun pick(f: Filter, group: List<Filter> = emptyList()) {
        val parts = f.parts()
        val key = parts.last().substringBefore(':')
        list.marks = if (isOn(f)) list.marks - parts.toSet() else {
            val out = if (list.shopAll) (if (parts.last().endsWith("|false")) list.marks.filter { it.startsWith("$key:") }.toSet() else emptySet()) else if (key == "n") leaves(group).flatMap { it.parts() }.toSet() else if (key in ONE) list.marks.filter { it.startsWith("$key:") }.toSet() else emptySet()
            list.marks - out + parts
        }
    }

    fun clear(group: List<Filter>) {
        list.marks = list.marks - leaves(group).flatMap { it.parts() }.toSet()
    }

    /** "Show results": all marked choices together in one address. */
    fun show() {
        drop = ""
        panelOpen = false
        if (!changed) return
        Diag.note("filters: results asked with ${list.marks.size}, groups ${list.marks.map { it.substringBefore(':') }.distinct()}")
        go(address(), keep = true)
    }

    /** Closed without "Show results": the marks are again those of the results on screen. */
    fun closeFilters() {
        drop = ""
        panelOpen = false
        list.marks = list.done
    }

    /** A "Shop all" address with these choices. A mark is written by engine.js as "group:value|kind of group|kind of value|several allowed". */
    private fun shopAddress(): String {
        val u = Uri.parse(asked)
        val chosen = JSONArray()
        list.marks.forEach { m ->
            val rest = m.substringAfter(':').split('|')
            if (rest.size >= 4) chosen.put(JSONObject().put("rid", m.substringBefore(':')).put("ridType", rest[rest.size - 3]).put("value", rest.dropLast(3).joinToString("|")).put("type", rest[rest.size - 2]))
        }
        val own = u.queryParameterNames.filter { it != "enabledRefinements" && it != "_encoding" && !it.startsWith("pf_rd") && !it.startsWith("pd_rd") }.map { "$it=" + Uri.encode(u.getQueryParameter(it) ?: "") }
        return HOME + (u.path ?: "/b/") + "?" + (listOf("_encoding=UTF8") + own + ("enabledRefinements=" + Uri.encode(chosen.toString()))).joinToString("&")
    }

    private fun address(): String {
        if (list.shopAll) return shopAddress()
        val from = Uri.parse(list.form.ifEmpty { asked })
        val all = list.extra + list.marks
        val query = ArrayList<String>()
        (all.firstOrNull { it.startsWith("k:") }?.drop(2) ?: list.root).let { if (it.isNotEmpty()) query += "k=" + Uri.encode(it) }
        from.queryParameterNames.filter { it !in OURS }.forEach { n -> query += from.getQueryParameter(n).let { if (it.isNullOrEmpty()) Uri.encode(n) else Uri.encode(n) + "=" + Uri.encode(it) } }
        val rest = all.filter { !it.startsWith("k:") && !it.startsWith("s:") }
        val rh = rest.filter { it.startsWith("n:") } + rest.filter { !it.startsWith("n:") }.groupBy({ it.substringBefore(':') }, { it.substringAfter(':') }).map { (key, them) -> key + ":" + them.joinToString("|") }
        if (rh.isNotEmpty()) query += "rh=" + Uri.encode(rh.joinToString(","))
        all.firstOrNull { it.startsWith("s:") }?.let { query += "s=" + Uri.encode(it.drop(2)) }
        rest.lastOrNull()?.let { list.groups[it.substringBefore(':')] }?.let { query += "rnid=$it" }
        return HOME + (from.path ?: "/s") + "?" + query.joinToString("&")
    }

    /**
     * Amazon gives every choice as a whole address: the filters of now plus this one, or, for a chosen one, minus this one. What differs from the
     * filters of now is the choice itself, and that is what stands in `url` from here on.
     */
    private fun named(all: List<Filter>): List<Filter> {
        val every = leaves(all).filter { it.url.isNotEmpty() }
        val same = every.filter { words(it.url).equals(list.words, true) }
        val sets = same.associate { it.url to choices(it.url) }
        val often = sets.values.flatten().groupingBy { it }.eachCount().filterValues { sets.size >= 8 && it * 2 > sets.size }.keys
        val base = choices(asked) + often
        if (sets.size >= 8 || list.form.isEmpty()) {
            list.extra = base - list.done
            same.firstOrNull()?.let { list.form = it.url }
        }
        fun one(f: Filter): Filter? {
            if (f.options.isNotEmpty()) return f.options.mapNotNull(::one).let { if (it.isEmpty()) null else f.copy(options = it) }
            val has = sets[f.url]
            val id = if (has == null) words(f.url).let { if (it.isEmpty()) emptySet() else setOf("k:$it") } else (has - base).ifEmpty { base - has }
            if (id.isEmpty()) return null
            if (has != null) Uri.parse(f.url).getQueryParameter("rnid")?.let { list.groups[id.last().substringBefore(':')] = it }
            return f.copy(url = id.joinToString("\n"))
        }
        return all.mapNotNull(::one)
    }

    /** Amazon leaves choices out once a filter is on, sometimes even the chosen one. A group with something chosen in it keeps all it had. */
    private fun keep(old: List<Filter>, new: List<Filter>): List<Filter> {
        fun held(f: Filter): Boolean = if (f.options.isEmpty()) f.url.isNotEmpty() && (list.marks.containsAll(f.parts()) || list.done.containsAll(f.parts())) else f.options.any(::held)
        fun same(a: Filter, b: Filter) = a.name == b.name && (a.name.isNotEmpty() || leaves(a.options).any { x -> leaves(b.options).any { it.url == x.url } })
        val out = new.map { n ->
            val o = old.firstOrNull { same(it, n) }
            if (o == null || !held(o)) n
            else if (o.options.any { it.options.isNotEmpty() }) o.copy(options = keep(o.options, n.options))
            else o.copy(options = o.options + n.options.filter { x -> o.options.none { it.url == x.url || it.name == x.name } })
        }.toMutableList()
        old.forEachIndexed { i, o -> if (held(o) && new.none { same(it, o) }) out.add(i.coerceAtMost(out.size), o) }
        return out
    }

    /** After a failure: the same search once more. */
    fun retry() = go(asked, keep = true)

    private fun remember(words: String) {
        recent = (listOf(words) + recent.filter { !it.equals(words, true) }).take(12)
        kept.edit().putString("recent", recent.joinToString("\n")).apply()
    }

    fun forget(words: String) {
        recent = recent - words
        kept.edit().putString("recent", recent.joinToString("\n")).apply()
    }

    fun startTyping() {
        typing(if (top is Page.Results && label.isEmpty()) query else "")
        closeFilters()
        stack.add(Page.Typing)
    }

    private var typedNo = 0
    private val asker = java.util.concurrent.Executors.newSingleThreadExecutor()

    /** Asks Amazon for suggestions a moment after the last letter. Only the newest answer counts. */
    fun typing(words: String) {
        typed = words
        val no = ++typedNo
        if (words.isBlank()) {
            hints = emptyList()
            return
        }
        main.postDelayed({
            if (no == typedNo) asker.execute {
                val got = runCatching { suggestions(words) }.onFailure { Diag.note("suggestions: ${it.javaClass.simpleName}") }.getOrNull()
                main.post { if (no == typedNo && got != null) hints = got }
            }
        }, 60)
    }

    private fun suggestions(words: String): List<Hint> {
        val c = URL("https://completion.amazon.com/api/2017/suggestions?limit=11&prefix=${Uri.encode(words)}&suggestion-type=KEYWORD&page-type=Gateway&alias=aps&site-variant=mobile&version=3&event=onkeypress&lop=en_US&mid=ATVPDKIKX0DER&plain-mid=1&client-info=search-ui").openConnection() as HttpURLConnection
        c.connectTimeout = 4000
        c.readTimeout = 4000
        val o = JSONObject(c.inputStream.use { it.readBytes().decodeToString() })
        return o.optJSONArray("suggestions").objects().filter { it.optString("value").isNotEmpty() }.map {
            Hint(it.getString("value"), it.optJSONObject("complementaryInfo")?.optJSONObject("THUMBNAIL_IMAGE")?.optString("value") ?: "")
        }
    }

    /** Any address that was tapped: products, lists, stores and best sellers open in our screens, anything else is Amazon's own page. */
    fun follow(url: String, name: String) {
        val whole = if (url.startsWith("/")) HOME + url else url
        val asin = LINK.find(whole)?.groupValues?.drop(1)?.firstOrNull { it.isNotEmpty() }
        val u = Uri.parse(whole)
        val path = if (u.host == "www.amazon.com") u.path ?: "" else ""
        when {
            asin != null -> open(asin)
            path.trimEnd('/') == "/s" || path.startsWith("/s/") -> go(whole, true, if (u.getQueryParameter("k") == null) name else "", over = true)
            path.isNotEmpty() && u.getQueryParameter("field-lbr_brands_browse-bin") != null -> go(whole, true, name.ifEmpty { "Brand" })
            SHELF.containsMatchIn(path) || MINE.containsMatchIn(path) -> visit(whole, name)
            BROWSE.containsMatchIn(path) -> go(whole, true, name.ifEmpty { "Shop all" })
            else -> page(name.ifEmpty { "Amazon" }, whole)
        }
    }

    /** The line with the brand on a product page: "Visit the X Store" is a store, "Brand: X" a list. Without an address: this brand's things ("p_89" is Amazon's own name for the brand). */
    fun brand(line: String, url: String) {
        val name = line.removePrefix("Brand: ").removePrefix("Visit the ").removeSuffix(" Store")
        if (url.isNotEmpty()) follow(url, name) else go("$HOME/s?k=${Uri.encode(name)}&rh=${Uri.encode("p_89:$name")}", true, name)
    }

    // ---- stores and best seller lists ----

    private fun visit(url: String, name: String) {
        closeStoreParts()
        stack.add(Page.Store(url, name, opened++))
        if (shelves[url]?.done != true) fetchShelf(url)
    }

    /** Another page of the same store: same screen, so its picture and its bar stay where they are. */
    fun turn(url: String) {
        val now = top as? Page.Store ?: return
        closeStoreParts()
        val you = shelves[now.url]?.you ?: ""
        if (now.url == url || (samePage(now.url, url) && url != you && now.url != you)) return // "For You" may have the same page number as "Home"
        stack[stack.lastIndex] = Page.Store(url, now.name, now.n)
        if (shelves[url]?.done != true) fetchShelf(url)
    }

    /** One of the tabs over the cart. They take each other's place, so that Back leads to where the person came from. */
    fun cartTab(name: String, path: String) {
        if (path.isEmpty()) {
            if (stack.size > 1 && stack[stack.lastIndex - 1] == Page.InCart) stack.removeAt(stack.lastIndex) else openCart()
            return
        }
        val url = HOME + path
        closeStoreParts()
        if (isMine(top)) stack[stack.lastIndex] = Page.Store(url, name, opened++) else stack.add(Page.Store(url, name, opened++))
        if (path.startsWith("/mh") || signedIn != false) fetchShelf(url)
    }

    fun isMine(p: Page) = p is Page.Store && MINE.containsMatchIn(Uri.parse(p.url).path ?: "")

    private fun closeStoreParts() {
        storeMenu = false
        storeSearch = false
    }

    fun fetchShelf(url: String) {
        shelfNote = ""
        shelfWanted = url
        mall.load(url)
    }

    /** Only in this brand's things; "p_89" is Amazon's own name for the brand in a search address. */
    fun searchBrand(words: String, brand: String) {
        if (words.isBlank()) return
        closeStoreParts()
        go("$HOME/s?k=${Uri.encode(words.trim())}&rh=${Uri.encode("p_89:$brand")}", true, over = true)
    }

    /** The person went down to this part (0..1) of our store page, so Amazon's page may fill what stands there. */
    fun shelfSeen(url: String, part: Float) {
        if (shelfWanted == url && kindOf(mall) == "shelf") mall.reveal(part)
        else if ((shelves[url]?.left ?: 0) > 0 && shelfWanted != url) fetchShelf(url)
    }

    private fun gotShelf(o: JSONObject) {
        val url = shelfWanted
        if (url.isEmpty()) return
        fun shape(x: JSONObject, name: String) = x.optDouble(name, 0.0).toFloat()
        val got = Shelves(
            o.optString("title"), o.optString("brand"), o.optString("hero"), shape(o, "heroShape"), o.optJSONObject("menu")?.let(::filter), o.optString("you"),
            o.optJSONArray("parts").objects().map { p ->
                Block2(
                    p.optString("kind"), p.optString("title"), p.optString("url"),
                    p.optJSONArray("spots").objects().map { Spot(it.optBoolean("half"), it.optBoolean("goods"), it.optString("photo"), shape(it, "shape"), it.optString("url"), it.optString("name"), it.optString("words"), it.optString("price"), it.optString("film")) },
                    p.optJSONArray("items").objects().map {
                        Item(
                            it.getString("asin"), it.optString("title"), it.optString("price"), it.optString("rating"), it.optString("reviews"), it.optString("bought"), it.optString("delivery"), it.optString("badge"), it.optString("photo"), false,
                            typical = it.optString("typical"), off = it.optString("off"), color = it.optString("color"), dots = it.dots(), add = it.optBoolean("add"), deal = it.optString("deal"), ends = it.optLong("ends"),
                        )
                    },
                )
            },
            o.optInt("left"), o.optString("ready") == "complete", o.optJSONArray("tabs").objects().map(::filter),
        )
        val before = shelves[url]
        if (got.parts.isEmpty()) {
            if (got.done) main.postDelayed({ if (shelfWanted == url && shelves[url] == null) shelfNote = "The page arrived, but nothing was found on it." }, 6000) // Amazon fills these pages a moment later
            return
        }
        if (before?.done == true && !got.done) return // loaded again: keep the full page on screen until the new one is whole
        shelfNote = ""
        shelves[url] = if (got.tabs.isNotEmpty()) got.copy(parts = woven(joined(before?.parts ?: emptyList(), got.parts))) else got
        if (before == null || (got.done && !before.done) || got.left != before.left) { // kinds and numbers only, no names
            Diag.note("store: ${got.parts.size} blocks ${got.parts.groupingBy { it.kind }.eachCount()}, ${got.parts.sumOf { it.items.size + it.spots.size }} things, ${got.left} places still empty, for you ${got.you.isNotEmpty()}, complete ${got.done}, after ${since(mall)} ms, blocks ${o.optJSONArray("kinds")}")
        }
    }

    /** The deals grid only grows: read again from the start, for example after coming back, it keeps the deals that had been loaded further down. */
    private fun joined(old: List<Block2>, new: List<Block2>) = new.map { p ->
        val had = if (p.kind == "grid") old.filter { it.kind == "grid" }.flatMap { it.items } else emptyList()
        if (had.isEmpty()) p else {
            val now = p.items.associateBy { it.asin }
            val there = had.mapTo(HashSet()) { it.asin }
            p.copy(items = had.map { now[it.asin] ?: it } + p.items.filter { it.asin !in there })
        }
    }

    /** The deals page has several rows and one endless grid: after the first row (the featured deals) six deals of the grid stand between two rows, as on Amazon's page. */
    private fun woven(parts: List<Block2>): List<Block2> {
        val grid = parts.firstOrNull { it.kind == "grid" } ?: return parts
        val rows = parts.filter { it.kind == "row" }
        val out = parts.filter { it.kind == "doors" } + rows.take(1)
        val rest = grid.items.chunked(6)
        val mixed = rows.drop(1).flatMapIndexed { n, row -> listOfNotNull(rest.getOrNull(n)?.let { grid.copy(items = it) }, row) }
        return out + mixed + grid.copy(items = rest.drop((rows.size - 1).coerceAtLeast(0)).flatten()).let { if (it.items.isEmpty()) emptyList() else listOf(it) }
    }

    /** One of Amazon's own pages that we have no screen for. */
    fun page(title: String, url: String) {
        showWeb(account, title, "page")
        account.load(if (url.startsWith("/")) HOME + url else url)
    }

    /** The bottom bar. Home goes back to the start; the others lie on top of it. */
    fun tab(p: Page) {
        quick?.open = false
        if (p == Page.Home) {
            if (top == Page.Home && (cards == null || homeNote.isNotEmpty())) reloadHome()
            while (stack.size > 1) stack.removeAt(stack.lastIndex)
        } else if (top != p) {
            while (stack.size > 1) stack.removeAt(stack.lastIndex)
            if (p == Page.InCart) openCart() else stack.add(p)
        }
    }

    /** The website's departments for the Menu tab, at most once in ten minutes. */
    fun askMenu() {
        if (menuAt != 0L && now() - menuAt < 600_000 && menuNote.isEmpty()) return
        val at = now()
        menuAt = at
        menuNote = ""
        fun failed(why: String) {
            Diag.note("menu: $why")
            menuAt = 0
            if (menu.isEmpty()) menuNote = "MORE DEPARTMENTS DID NOT LOAD."
        }
        front.run("window.fastMenu?fastMenu():''") { ok -> if (!ok) failed("the home page is not there yet") }
        main.postDelayed({ if (menuAt == at) failed("no answer in 12 s") }, 12_000)
    }

    private fun gotMenu(o: JSONObject) {
        val all = o.optJSONArray("groups")
        if (all == null || all.length() == 0) {
            Diag.note("menu: nothing came, ${o.optString("fail")}")
            return
        }
        Diag.note("menu: ${all.length()} departments after ${now() - menuAt} ms")
        menuAt = now()
        menuNote = ""
        menu = all.objects().map(::filter)
        kept.edit().putString("menu", all.toString()).apply()
    }

    // ---- searching with a photo ----

    fun openLens() {
        while (stack.size > 1 && (top == Page.Typing || top is Page.Results || top == Page.Lens)) stack.removeAt(stack.lastIndex)
        closeFilters()
        seen = null
        found = null
        lensNote = ""
        lensBusy = false
        photoNo++
        stack.add(Page.Lens)
        if (lens.startedAt == 0L || since(lens) > 1_200_000) lens.load("$HOME/stylesnap") // fetched while the person is still choosing a photo
    }

    /** `read` opens the photo; it runs off the drawing thread. */
    fun look(read: () -> Bitmap) {
        val no = ++photoNo
        photo = read
        seen = null
        found = null
        lensNote = ""
        lensBusy = true
        toSend = ""
        photoAt = now()
        asker.execute {
            val got = runCatching {
                val b = read()
                val out = ByteArrayOutputStream()
                b.compress(Bitmap.CompressFormat.JPEG, 85, out)
                b.asImageBitmap() to Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
            }
            main.post {
                if (no != photoNo) return@post
                got.onSuccess { (picture, text) ->
                    seen = picture
                    toSend = text
                    sendPhoto()
                }.onFailure { lensFailed("This picture could not be opened.", "not opened, ${it.javaClass.simpleName}") }
            }
        }
        main.postDelayed({ if (no == photoNo && lensBusy) lensFailed("Amazon did not answer within 25 seconds.", "no answer in 25 s") }, 25_000)
    }

    fun lookAgain() {
        val p = photo
        lens.load("$HOME/stylesnap")
        if (p != null) look(p) else lensNote = ""
    }

    private fun lensFailed(text: String, why: String) {
        lensBusy = false
        toSend = ""
        lensNote = text
        Diag.note("photo search: $why")
    }

    /** Hands the photo over as soon as Amazon's photo search page is there. */
    private fun sendPhoto() {
        val page = lens.last
        if (toSend.isEmpty() || page?.optString("ready") != "complete" || !page.optString("path").startsWith("/stylesnap")) return
        val text = toSend
        toSend = ""
        lens.run("window.fastPhoto?fastPhoto('$text'):''") { ok -> if (!ok) lensFailed("Amazon's photo search page did not take the picture.", "page has no fastPhoto") }
    }

    // ---- where to deliver (Place.kt) ----
    var place by mutableStateOf("") // as Amazon's page says it: "New York 10001"
    var placing by mutableStateOf(false) // the window is open
    var placeBusy by mutableStateOf(false)
    var placeNote by mutableStateOf("")

    fun deliverTo(zip: String) {
        if (placeBusy || zip.length != 5 || !zip.all { it in '0'..'9' }) return
        placeBusy = true
        placeNote = ""
        val at = now()
        front.run("window.fastPlace?fastPlace('$zip'):''") { ok -> if (!ok) placeFailed("the home page has no key for it yet") }
        main.postDelayed({ if (placeBusy && now() - at >= 15_000) placeFailed("no answer in 15 s") }, 15_100)
    }

    private fun placeFailed(why: String) {
        placeBusy = false
        placeNote = "Amazon did not take this ZIP code. Please check it and try again."
        Diag.note("place: failed, $why")
    }

    private fun gotPlace(o: JSONObject) {
        if (!placeBusy) return
        if (!o.optBoolean("ok")) return placeFailed(o.optString("fail").ifEmpty { "refused" })
        placeBusy = false
        placing = false
        place = o.optString("to")
        Diag.note("place: changed")
        products.clear() // prices and delivery days of the old place
        shelves.clear()
        reloadHome()
        loadCart()
    }

    private fun gotPhoto(o: JSONObject) {
        if (!lensBusy) return
        val things = o.optJSONArray("things").objects().map { t ->
            val b = t.getJSONArray("box")
            Found(Rect(b.getDouble(0).toFloat(), b.getDouble(1).toFloat(), b.getDouble(2).toFloat(), b.getDouble(3).toFloat()), t.optJSONArray("asins").strings())
        }
        if (things.isEmpty()) {
            val why = o.optString("fail")
            lensFailed(if (why.isEmpty()) "Amazon does not know anything in this picture. Try one with the product larger in it." else "Amazon's photo search answered with a failure ($why).", "nothing, $why")
            return
        }
        Diag.note("photo search: ${things.size} things, products ${things.map { it.asins.size }}, after ${now() - photoAt} ms")
        lensBusy = false
        found = things
        if (things.distinctBy { it.asins }.size == 1) choose(things[0]) // only one thing in it: straight to the products
    }

    fun choose(f: Found) = go("$HOME/s?k=" + f.asins.joinToString("%7C"), true, "Photo search")

    fun barcode(digits: String) {
        Diag.note("barcode: read, ${digits.length} digits")
        search(digits)
    }

    fun noBarcode(why: Exception) {
        Diag.note("barcode: $why".take(200))
        lensNote = "The barcode window of Google Play services did not open. It is fetched on first use, so try once more in a minute."
    }

    /** The person is near the end of what our home page has: let Amazon's page go on. `big` = the same for the row of big pictures. */
    fun homeSeen() {
        if (kindOf(front) == "home" && (top as? Page.Web)?.engine !== front) front.reveal(1f)
    }

    private var bigAsked = 0L to 0 // which home page, and how many big pictures it had when it was asked for more
    private var bigTimes = 0

    /** The row goes round for ever by itself. The page is asked twice for more than it has, then not again until there are more. */
    fun bigSeen(n: Int) {
        if (kindOf(front) != "home" || (top as? Page.Web)?.engine === front) return
        val ask = front.startedAt to n
        bigTimes = if (ask == bigAsked) bigTimes + 1 else 1
        bigAsked = ask
        if (bigTimes <= 2) front.swipe(n)
    }

    fun reloadHome() {
        runs.clear()
        rowOver = false
        homeNote = ""
        front.load("$HOME/")
    }

    fun more() {
        if (searching || next.isEmpty()) return
        if (next == MORE) { // the page fetches them itself when it is moved down
            val at = list
            val had = items.size
            next = ""
            searching = true
            results.reveal(1f)
            main.postDelayed({
                if (list === at && searching && items.size == had) {
                    at.stuck++
                    searching = false
                }
            }, 9000)
            return
        }
        val url = next
        next = ""
        searching = true
        firstSeen = false
        pageNo = Uri.parse(url).getQueryParameter("page")?.toIntOrNull() ?: (pageNo + 1)
        load(url)
    }

    /** `fly` = name of the photo that was tapped; the same photo then flies into the product page. */
    fun open(asin: String, from: Item? = null, fly: String = "") {
        quick?.open = false
        queue.clear() // colours still waiting on cards may not take this page away; the card asks again when it is back on screen
        stack.add(Page.Detail(asin, from, opened++, fly))
        if (products[asin]?.done != true) fetch(asin) else productNote = ""
    }

    /** The eye button: a short look at a product without leaving the list. */
    fun glance(i: Item) {
        val q = Quick(i)
        quick = q
        glance(q, i.asin)
    }

    /** The same sheet with another colour or size. */
    fun glance(q: Quick, asin: String) {
        q.asin = asin
        queue.clear()
        if (products[asin]?.done != true) fetch(asin) else productNote = ""
    }

    private val queue = ArrayDeque<String>()
    private val serve = Runnable { serveNext() }

    /** Another colour was tapped on a card: its product is read unseen, one after the other, and never while the page is busy with something else. */
    fun peek(asin: String) {
        if (products[asin]?.done == true || (wanted == asin && productNote.isEmpty())) return
        queue.remove(asin)
        queue.addLast(asin)
        serveNext()
    }

    private fun serveNext() {
        main.removeCallbacks(serve)
        while (queue.isNotEmpty() && products[queue.first()]?.done == true) queue.removeFirst()
        if (queue.isEmpty()) return
        val working = wanted.isNotEmpty() && products[wanted]?.done != true && productNote.isEmpty() && since(detail) < 12_000
        if (!working && busy.isEmpty() && !detail.shown) {
            Diag.note("colour on a card: ${queue.size} waiting")
            fetch(queue.removeFirst())
        }
        if (queue.isNotEmpty()) main.postDelayed(serve, 250)
    }

    /** This product was asked for last and did not come. */
    fun failed(asin: String) = productNote.isNotEmpty() && wanted == asin

    private var toShow = false

    /** Not out yet: Amazon's own page, with its pre-order button in view. It may buy at once, so only the person presses it. */
    fun preorder(asin: String) = atAmazon(asin, "Pre-order", "preorder")

    /** Only other sellers have it: Amazon's own page, with their offers in view. */
    fun offers(asin: String) = atAmazon(asin, "Other sellers", "offers")

    private fun atAmazon(asin: String, title: String, why: String) {
        Diag.note("$why: Amazon's page opened")
        showWeb(detail, title, why)
        if (wanted == asin && kindOf(detail) == "product") detail.press("show") {} else {
            toShow = true
            fetch(asin)
        }
    }

    // ---- other sellers ----

    /** Opens our list of all sellers. Amazon's page opens its own one unseen; if it has no such link, the address of that list is loaded. */
    fun sellers(asin: String) {
        val m = Market(asin, products[asin]?.title ?: "")
        market = m
        val at = now()
        fun load() = loadSellers(asin)
        // The page reports only what changes. If the list is still open in it from last time, nothing new would come: so first what it said last.
        if (wanted == asin) detail.last?.optJSONObject("sellers")?.let { gotSellers(asin, it) }
        if (wanted == asin && kindOf(detail) == "product") detail.press("sellers") { ok ->
            Diag.note("sellers: link pressed = $ok")
            if (!ok) load()
        } else load()
        main.postDelayed({
            if (market === m && m.list == null && m.note.isEmpty()) {
                m.note = "Amazon did not send the list within 20 seconds."
                Diag.note("sellers: nothing after ${now() - at} ms")
            }
        }, 20_000)
    }

    private fun loadSellers(asin: String) {
        productNote = ""
        added = ""
        wanted = asin
        detail.load("$HOME/dp/$asin/ref=olp-opf-redir?aod=1")
    }

    private fun gotSellers(asin: String, o: JSONObject) {
        val m = market ?: return
        if (m.asin != asin) return
        val got = o.optJSONArray("offers").objects().map {
            Offer(
                it.getInt("n"), it.optString("state"), it.optString("note"), it.optString("price"), it.optString("delivery"), it.optString("from"), it.optString("by"), it.optString("rating"), it.optString("say"),
                it.optBoolean("can"), it.optBoolean("added"), it.optBoolean("failed"),
            )
        }
        if (got.size != m.list?.size) { // numbers only, no names
            Diag.note("sellers: ${got.size} read of ${o.optInt("total")}, with button ${got.count { it.can }}, seller named ${got.count { it.by.isNotEmpty() }}, rated ${got.count { it.rating.isNotEmpty() }}, more ${o.optBoolean("more")}")
            m.note = ""
        }
        m.say = o.optString("say")
        m.more = o.optBoolean("more")
        m.added += got.filter { it.added }.map(m::tag)
        m.list = got
    }

    fun moreSellers() = detail.press("moreSellers") { ok -> Diag.note("sellers: more pressed = $ok") }

    /**
     * Puts this seller's offer into the cart: the same button in Amazon's own list is pressed. That button leads Amazon's page on to the cart, so for the
     * next seller the list is loaded once more first, and this very seller is looked for in it.
     */
    fun addOffer(m: Market, o: Offer) {
        if (busy.isNotEmpty()) return
        val tag = m.tag(o)
        busy = tag
        m.note = ""
        val before = count ?: 0
        val at = now()
        fun failed(why: String) {
            busy = ""
            m.note = why
            Diag.note("sellers: not added, $why")
        }
        fun press(n: Int) = detail.press("offer", n.toString()) { ok ->
            if (!ok) failed("The button of this seller was not found on Amazon's page.") else watch(tag) {
                val now = m.list?.firstOrNull { m.tag(it) == tag }
                val done = (count ?: 0) > before || now?.added == true
                if (done) {
                    Diag.note("sellers: added in ${now() - at} ms, count $before -> $count, Amazon says added ${now?.added}")
                    busy = ""
                    m.added += tag
                    if (kindOf(detail) != "product") wanted = ""
                    loadCart()
                } else if (now?.failed == true) failed("Amazon did not put it into the cart.")
                done || busy != tag
            }
        }
        fun open() = wanted == m.asin && kindOf(detail) == "product" && (detail.last?.optJSONObject("sellers")?.optJSONArray("offers")?.length() ?: 0) > 0
        fun waitForList() {
            if (busy != tag) return
            val there = if (open()) m.list?.firstOrNull { m.tag(it) == tag } else null // the list may arrive in parts
            if (there == null) main.postDelayed({ waitForList() }, 200) else press(there.n)
        }
        if (!open()) loadSellers(m.asin)
        waitForList()
        main.postDelayed({ if (busy == tag) failed("Amazon did not confirm it within 20 seconds.") }, 20_000)
    }

    /** Another colour or size: same screen, other product. Title and photo stay until the new ones are there. */
    fun choose(asin: String) {
        val now = top as? Page.Detail ?: return
        stack[stack.lastIndex] = Page.Detail(asin, null, now.n, now.fly)
        if (products[asin]?.done != true) fetch(asin)
    }

    private fun fetch(asin: String) {
        productNote = ""
        added = ""
        wanted = asin
        detail.load("$HOME/dp/$asin")
    }

    private var many = 1 // quantity that is being added

    fun add(asin: String, amount: Int = 1) {
        if (busy.isNotEmpty()) return
        busy = asin
        many = amount
        tried = asin
        added = ""
        productNote = ""
        if (wanted == asin && kindOf(detail) == "product") {
            pressAdd(asin)
        } else {
            addWanted = asin
            fetch(asin)
        }
        main.postDelayed({
            if (busy == asin) {
                busy = ""
                addWanted = ""
                Diag.note("add: no answer in 20 s")
                productNote = "Add to cart: Amazon did not confirm it within 20 seconds."
            }
        }, 20_000)
    }

    private fun pressAdd(asin: String) {
        val before = count ?: 0
        val at = now()
        detail.press("add", many.toString()) { ok ->
            if (!ok) {
                busy = ""
                productNote = "Add to cart: the button was not found on Amazon's page."
                Diag.note("add: no button")
            } else {
                watch(asin) {
                    val done = (count ?: 0) > before
                    if (done) {
                        Diag.note("add: OK in ${now() - at} ms, asked for $many, count $before -> $count")
                        val came = (count ?: 0) - before
                        addedNote = if (came < many) "Amazon added only $came of $many" else if (came > 1) "$came added to cart" else "Added to cart"
                        amounts.remove(asin)
                        busy = ""
                        added = asin
                        out -= asin // just added: to be bought
                        if (kindOf(detail) != "product") wanted = "" // the page moved on, so the next add loads it again
                        loadCart()
                    }
                    done
                }
            }
        }
    }

    fun change(line: CartItem, what: String) {
        if (what == "tick" && ownTicks) return untick(if (line.asin in out) out - line.asin else out + line.asin)
        if (what == "back") out -= line.asin // moved to the cart again: to be bought
        press(line.id, what)
    }

    // ---- our own tick boxes ----
    // Amazon's cart page does not always have tick boxes and "Select all". Then we keep them here: `out` holds the products without a tick. Amazon's checkout
    // always takes the whole cart, so checkout() first moves those to "Saved for later" with Amazon's own button.
    private var out = emptySet<String>() // by product and not by line: a line may get another number when the cart loads again
    private var ownTicks = false
    private var sent: Cart? = null // the cart as Amazon sent it

    private fun untick(now: Set<String>) {
        if (busy.isNotEmpty()) return
        out = now
        cartNote = ""
        cart = sent?.let(::ticked)
    }

    private fun ticked(c: Cart): Cart {
        ownTicks = c.items.isNotEmpty() && c.select.isEmpty() && c.items.all { it.tick == null }
        if (!ownTicks) return c
        val lines = c.items.map { it.copy(tick = it.asin !in out) }
        val take = lines.filter { it.tick == true }
        if (take.size == lines.size) return c.copy(items = lines, select = "none")
        val cents = take.map { i -> Regex("^\\$([\\d,]+)\\.(\\d\\d)$").find(i.price)?.let { (it.groupValues[1].replace(",", "") + it.groupValues[2]).toLong() * (i.quantity.toIntOrNull() ?: return@let null) } }
        return c.copy(
            items = lines, select = "all", hint = "", buying = take.sumOf { it.quantity.toIntOrNull() ?: 1 }, // Amazon's hint and sum are about the whole cart
            subtotal = if (null in cents) "" else String.format(java.util.Locale.US, "$%,.2f", cents.sumOf { it ?: 0L } / 100.0),
        )
    }

    /** Moves the products without a tick to "Saved for later", one after the other, then goes on to checkout. Stops if anything is not as expected. */
    private fun setAside(keep: Set<String>) {
        val lines = cart?.items ?: return
        val next = lines.firstOrNull { it.asin in out }
        if (next != null) {
            press(next.id, "save") { ok ->
                if (ok) setAside(keep) else {
                    cartNote = "Checkout was stopped: a product without a tick could not be moved to \"Saved for later\"."
                }
            }
        } else if (lines.mapTo(HashSet()) { it.asin } != keep) {
            cartNote = "Checkout was stopped: the cart has changed in the meantime. Please look at it again."
            Diag.note("checkout: stopped, cart is not the ticked one, ${lines.size} lines instead of ${keep.size}")
        } else goCheckout()
    }

    fun gift() = press(GIFT, GIFT)

    fun selectAll() {
        if (!ownTicks) return press("all", "all")
        val all = cart?.items?.map { it.asin }?.toSet() ?: return
        untick(if (all.any { it in out }) out - all else out + all)
    }

    fun group(id: String) = press(id, "group")

    var sorting by mutableStateOf(false) // the small window "Sort" stands over the cart

    fun sort(name: String) {
        sorting = false
        if (cart?.sorts?.any { it.on && it.name == name } != true) press(name, "sort")
    }

    /** Presses a button of Amazon's cart and waits until the cart really has changed. */
    private fun press(id: String, what: String, then: (Boolean) -> Unit = {}) {
        if (busy.isNotEmpty()) return
        busy = id
        cartNote = ""
        fun lines() = cart?.let { c -> listOf(c.items.map { Triple(it.id, it.quantity, it.tick) }, c.saved.map { it.id }, c.gift, c.select, c.sorts, c.groups) }
        val before = lines()
        val at = now()
        basket.press(what, id) { ok ->
            if (!ok) {
                busy = ""
                cartNote = "Change \"$what\": the button was not found on Amazon's page."
                Diag.note("cart $what: no button")
                then(false)
            } else {
                watch(id) {
                    val done = if (what == "save") cart?.items?.none { it.id == id } == true else lines() != before
                    if (done) {
                        busy = ""
                        Diag.note("cart $what: OK in ${now() - at} ms")
                        then(true)
                    }
                    done
                }
            }
        }
        main.postDelayed({
            if (busy == id) {
                busy = ""
                Diag.note("cart $what: no answer in 12 s")
                loadCart()
                cartNote = "Change \"$what\": Amazon did not confirm it within 12 seconds."
                then(false)
            }
        }, 12_000)
    }

    /** Looks twice a second whether the page has done what was pressed. */
    private fun watch(what: String, done: () -> Boolean) {
        if (busy != what || done()) return
        detail.lookAgain()
        basket.lookAgain()
        main.postDelayed({ watch(what, done) }, 500)
    }

    fun openCart() {
        quick?.open = false
        market?.open = false
        if (top == Page.InCart) return
        stack.add(Page.InCart)
        if (kindOf(basket) != "cart") loadCart()
    }

    /** The person is near the end of the cart: let Amazon's page fetch its rows of other products. */
    fun cartSeen() {
        if (kindOf(basket) == "cart" && (top as? Page.Web)?.engine !== basket) basket.reveal(1f)
    }

    fun loadCart() {
        cartNote = ""
        basket.load(CART)
    }

    fun checkout() {
        val lines = cart?.items ?: emptyList()
        val aside = if (ownTicks) lines.filter { it.asin in out } else emptyList()
        if (aside.isEmpty()) return goCheckout()
        if (busy.isNotEmpty() || aside.size == lines.size) return
        Diag.note("checkout: ${aside.size} of ${lines.size} lines without a tick go to saved for later first")
        if (kindOf(basket) != "cart") {
            loadCart()
            cartNote = "The cart was loaded again. Please press checkout once more."
        } else if (aside.any { !it.save }) cartNote = "Checkout was stopped: Amazon has no \"Save for later\" for a product without a tick. Please delete it or tick it."
        else setAside(lines.filter { it.asin !in out }.mapTo(HashSet()) { it.asin })
    }

    private fun goCheckout() {
        leftCart = false
        showWeb(basket, "Checkout", "checkout")
        Diag.note("checkout: opened, signed in = $signedIn")
        if (kindOf(basket) == "cart") {
            pressCheckout()
        } else {
            checkoutWanted = true
            loadCart()
        }
    }

    private fun pressCheckout() {
        checkoutWanted = false
        basket.press("checkout") { ok -> Diag.note("checkout: pressed = $ok") }
    }

    fun signIn() {
        sawSignIn = false
        showWeb(account, "Sign in", "signin")
        account.load(signInUrl.ifEmpty { ORDERS })
    }

    fun join() {
        sawSignIn = false
        showWeb(account, "Create an account", "signin")
        account.load(joinUrl)
    }

    fun orders() {
        showWeb(account, "Your orders", "orders")
        account.load(ORDERS)
    }

    fun allReviews(asin: String) {
        showWeb(account, "Customer reviews", "reviews")
        account.load("$HOME/product-reviews/$asin")
    }

    /** The person went down to this part (0..1) of our product page, so Amazon's page may load what stands there. */
    fun seen(asin: String, part: Float) {
        if (wanted == asin && kindOf(detail) == "product") detail.reveal(part)
    }

    /** After a failure: load the product page again. */
    fun again(asin: String) = fetch(asin)

    // Only after one of our screens failed, so that the rest can still be tested: Amazon's page under a red banner that says so.
    fun homeFallback() = fallback(front, "HOME FAILED IN OUR APP")
    fun searchFallback() = fallback(results, "SEARCH FAILED IN OUR APP")
    fun productFallback(asin: String) {
        if (wanted != asin || kindOf(detail) != "product") fetch(asin) // the unseen page may stand at another product by now
        fallback(detail, "PRODUCT PAGE FAILED IN OUR APP")
    }
    fun cartFallback() = fallback(basket, "CART FAILED IN OUR APP")
    fun storeFallback() = fallback(mall, "STORE PAGE FAILED IN OUR APP")
    private fun fallback(e: Engine, title: String) {
        Diag.note("${e.name}: FAILED, person goes on with Amazon's page")
        showWeb(e, title, "fallback")
    }

    /** Things only Amazon's own page can do (its lists, "Find your size", adding to a delivery that is on its way): shown there, the person presses. */
    fun onAmazon(asin: String, title: String) {
        if (wanted != asin || kindOf(detail) != "product") fetch(asin)
        showWeb(detail, title, "product")
    }

    /** The heart: Amazon keeps lists only for people who are signed in. */
    fun heart(asin: String) = if (signedIn == true) onAmazon(asin, "Add to your list") else signIn()

    private fun showWeb(e: Engine, title: String, why: String) {
        info?.open = false
        quick?.open = false
        market?.open = false
        stack.add(Page.Web(e, title, why))
        e.show(true)
        onWeb(e)
    }

    fun closeWeb() {
        val w = top as? Page.Web ?: return
        Diag.note("${w.why}: closed at ${kindOf(w.engine)}")
        stack.removeAt(stack.lastIndex)
        w.engine.show(false)
        onWeb(null)
        CookieManager.getInstance().flush()
        checkoutWanted = false
        if (w.engine === detail && (kindOf(detail) != "product" || detail.last?.optString("asin") != wanted)) wanted = "" // the person went on to another page in there
        loadCart()
        if (w.why == "check" && w.engine !== basket && w.engine.last?.optBoolean("robot") == true) {
            onProblem(w.engine, "Amazon's check was closed before it was passed, so the page did not come.")
        }
    }

    /** False = nothing left to go back to, so the app may close. */
    fun back(): Boolean {
        if (sorting) {
            sorting = false
            return true
        }
        if (placing) {
            placing = false
            return true
        }
        info?.let {
            if (it.open) {
                it.open = false
                return true
            }
        }
        if (film != null) {
            film = null
            return true
        }
        zoom?.let {
            it.open = false
            return true
        }
        album?.let {
            if (it.open) {
                if (it.full) it.full = false else it.open = false
                return true
            }
        }
        market?.let {
            if (it.open) {
                it.open = false
                return true
            }
        }
        quick?.let {
            if (it.open) {
                it.open = false
                return true
            }
        }
        if (panelOpen || drop.isNotEmpty()) {
            closeFilters()
            return true
        }
        if (storeMenu || storeSearch) {
            closeStoreParts()
            return true
        }
        val w = top
        if (w is Page.Web) {
            if (!w.engine.back()) closeWeb()
            return true
        }
        if (stack.size == 1) return false
        stack.removeAt(stack.lastIndex)
        added = ""
        productNote = ""
        (stack.lastOrNull { it is Page.Results } as? Page.Results)?.let { below ->
            if (below.list !== list) {
                list = below.list
                if (searching && loadedFor !== list) go(asked, keep = true) // it was left before it had arrived
            }
        }
        (top as? Page.Store)?.let { if (shelves[it.url]?.done != true && shelfWanted != it.url) fetchShelf(it.url) }
        return true
    }

    // ---- what the pages say ----

    private fun onProblem(e: Engine, text: String) {
        when (e) {
            front -> if (cards == null) homeNote = text
            results -> if (loadedFor === list) {
                searching = false
                note = text
            }
            detail -> {
                productNote = text
                market?.let { if (it.list == null) it.note = text }
                if (addWanted.isNotEmpty()) busy = ""
                addWanted = ""
            }
            basket -> {
                cart = null
                cartNote = text
            }
            else -> if (e.name == "photo" && lensBusy) lensFailed(text, "page failed") else if (e.name == "store" && shelves[shelfWanted] == null) shelfNote = text // by name: asking for `lens` would make the page
        }
    }

    private fun onState(e: Engine, o: JSONObject) {
        when (o.optString("t")) {
            "menu" -> return gotMenu(o)
            "photo" -> return gotPhoto(o)
            "place" -> return gotPlace(o)
        }
        if (o.has("count")) count = o.getInt("count")
        if (e === front && o.has("to") && !placeBusy) place = // only the home page names the town too
             o.getString("to") // never in the log
        if (o.has("signedIn")) {
            val yes = o.getBoolean("signedIn")
            if (signedIn != yes) Diag.note("signed in = $yes")
            signedIn = yes
            hello = if (yes) o.optString("hello") else ""
            if (o.optString("signInUrl").isNotEmpty()) signInUrl = o.getString("signInUrl")
        }
        if (o.optBoolean("robot")) {
            robot(e, o)
            return
        }
        val status = o.optInt("status")
        if (status >= 400) {
            if (o.optString("ready") == "complete") onProblem(e, "Amazon refused this page just now (error $status).")
            return
        }
        val t = o.optString("t")
        val open = top as? Page.Web
        val complete = o.optString("ready") == "complete"
        if (open != null && open.why == "check" && open.engine === e) {
            Diag.note("robot check passed")
            closeWeb()
        }
        when {
            e.name == "photo" && open?.engine !== e -> if (complete) sendPhoto()
            e.name == "store" && open?.engine !== e -> if (t == "shelf") gotShelf(o) else if (complete && shelves[shelfWanted]?.done != true) between(e, o)
            e === results && t == "product" && open?.why == "fallback" -> { // a product tapped on Amazon's own search page: back to our screens
                val asin = o.optString("asin")
                if (asin.isNotEmpty()) {
                    closeWeb()
                    open(asin)
                }
            }
            e === results && t == "search" -> gotResults(o)
            e === mall && t == "signin" && open?.engine !== e -> shelfNote = "Amazon asks to sign in first."
            e === results && searching && open?.engine !== e && complete && (t == "other" || t == "shelf") && BROWSE.containsMatchIn(Uri.parse(asked).path ?: "") -> noList(t)
            e === results && searching && open?.engine !== e && complete -> between(e, o)
            e === front && t == "home" -> gotHome(o)
            e === front && complete && cards == null && open?.engine !== e -> between(e, o)
            e === detail && t == "product" -> if (open?.engine !== e) gotProduct(o) else if (toShow && complete) { // shown to the person: it may be another product by now
                toShow = false
                detail.press("show") {}
            }
            e === detail && complete && open?.engine !== e && busy.isEmpty() && wanted.isNotEmpty() && products[wanted]?.done != true -> between(e, o)
            e === basket && t == "cart" -> gotCart(o)
            e === basket && t == "other" && complete && cart == null && open?.engine !== e -> between(e, o)
            e === basket && t == "checkout" -> {
                leftCart = true
                steps(o)
            }
            e === basket && t == "signin" -> {
                if (!leftCart) Diag.note("checkout: Amazon asks to sign in first")
                leftCart = true
            }
            open?.why == "signin" && open.engine === e -> {
                if (t == "signin") {
                    if (!sawSignIn) Diag.note("sign-in page shown after ${since(e)} ms")
                    sawSignIn = true
                } else if (sawSignIn) {
                    Diag.note("sign-in: left the sign-in page to $t")
                    closeWeb()
                    reloadHome() // Amazon shows this person's own home page now
                    val here = (top as? Page.Detail)?.asin
                    products.keys.filter { it != here }.forEach { products.remove(it) } // Amazon shows more now, reviews for example
                    if (here != null) fetch(here)
                }
            }
            open != null && open.engine === e && t != "product" && t != "shelf" && o.has("parts") -> steps(o) // names of the page's parts, to build our own screen for it later
        }
    }

    /** Amazon put another page in between (its browser check on the very first visit). Ask once more; a second time is a failure, said out loud. */
    private fun between(e: Engine, o: JSONObject) {
        if (e.repeat()) {
            Diag.note("${e.name}: ${o.optString("path")} came in between, asked once more")
        } else {
            onProblem(e, "Amazon opened a different page instead of this one, twice in a row.")
        }
    }

    /** A "Shop all" address that turned out to have no list of products: a store page opens in our store screen, anything else as Amazon's own page. */
    private fun noList(t: String) {
        val url = asked
        val name = label
        Diag.note("shop all: no list there, but $t")
        searching = false
        if (top is Page.Results) stack.removeAt(stack.lastIndex)
        if (t == "shelf") visit(url, name) else page(name, url)
    }

    private fun resultOf(o: JSONObject) = Item(
        o.getString("asin"), o.optString("title"), o.optString("price"), o.optString("rating"), o.optString("reviews"), o.optString("bought"),
        o.optString("delivery"), o.optString("badge"), o.optString("photo"), o.optBoolean("sponsored"), o.optString("typical"),
        color = o.optString("color"), dots = o.dots(), brand = o.optString("brand"),
    )

    private fun gotResults(o: JSONObject) {
        if (loadedFor !== list || !o.optString("query").equals(list.words, ignoreCase = true) || o.optInt("page", 1) != pageNo) return
        val have = items.mapTo(HashSet()) { it.asin }
        val fresh = o.optJSONArray("items").objects().filter { have.add(it.getString("asin")) }.map(::resultOf)
        if (pageNo == 1 && list.film == null) o.optJSONObject("film")?.let {
            list.film = AdFilm(it.getString("url"), it.optString("photo"), it.optBoolean("sound"), resultOf(it.getJSONObject("item")))
            Diag.note("results: film ad after ${since(results)} ms, with sound ${it.optBoolean("sound")}")
        }
        if (fresh.isNotEmpty() && !firstSeen) {
            firstSeen = true
            Diag.note("search page $pageNo: first ${fresh.size} on screen after ${since(results)} ms")
        }
        if (fresh.isNotEmpty()) note = "" // it came after all, so no red box any more
        grid = o.optBoolean("grid")
        val buttons = o.optJSONArray("filters").objects().map(::filter)
        if (o.optBoolean("shopAll")) {
            if (!list.shopAll) Diag.note("shop all: our own list, ${buttons.size} buttons, ${o.optInt("all")} products")
            list.shopAll = true
            filters = buttons
            panel = o.optJSONArray("panel").objects().map(::filter)
            total = o.optString("total")
            if (list.marks == list.done) {
                list.done = leaves(buttons + panel).filter { it.on }.mapTo(LinkedHashSet()) { it.url }
                list.marks = list.done
            }
            if (searching && fresh.isEmpty() && items.isNotEmpty()) return // still waiting for the next ones
        } else if (buttons.isNotEmpty() && buttons != list.raw) {
            list.raw = buttons
            filters = keep(filters, named(buttons))
        }
        val more = o.optJSONArray("ideas").objects().map(::filter)
        if (more.isNotEmpty()) ideas = more
        val rows = o.optJSONArray("panel").objects().map(::filter)
        if (rows.isNotEmpty() && !list.shopAll) {
            val now = named(rows)
            val there = leaves(now).flatMapTo(HashSet()) { it.parts() }
            panel = keep(panel, now)
            total = o.optString("total")
            Diag.note("filters: ${rows.size} names, ${leaves(rows).size} choices, ${list.done.size} chosen, of these ${list.done.count { it in there }} still in Amazon's list, shown as chosen ${chosen()}")
        }
        items.addAll(fresh)
        if (o.optString("ready") == "loading") return
        next = o.optString("next").let { if (it == MORE && list.stuck > 1) "" else it }
        if (searching) {
            searching = false
            Diag.note("search page $pageNo: text complete after ${since(results)} ms, ${items.size} in list, priced ${items.count { it.price.isNotEmpty() }}, more = ${next.isNotEmpty()}")
        }
        nothing = items.isEmpty() && o.optBoolean("none")
        if (items.isEmpty() && !nothing && o.optString("ready") == "complete") note = "The page arrived, but no products were found on it."
    }

    private fun filter(o: JSONObject): Filter = Filter(o.optString("name"), o.optString("url"), o.optBoolean("on"), o.optJSONArray("options").objects().map(::filter))

    private fun way(o: JSONObject) = Way(
        o.optString("name"), o.optString("url"), o.optString("photo"), o.optString("price"), o.optString("sub"), o.optString("off"), o.optDouble("shape", 1.0).toFloat(), o.optBoolean("light"),
    )

    private fun gotHome(o: JSONObject) {
        val got = o.optJSONArray("cards").objects().map { c ->
            Card(
                c.optBoolean("big"), c.optString("title"), c.optString("sub"), c.optBoolean("light"), c.optString("url"), c.optBoolean("ad"),
                c.optJSONArray("items").objects().map(::way), c.optString("photo"), c.optString("sign"), c.optString("film"), c.optString("note"), c.optString("ground"), c.optLong("ends"),
                c.optJSONObject("foot")?.let(::way), c.optString("under"), c.optInt("loops"), c.optString("end"),
            )
        }.distinctBy { it.big to it.key }
        o.optJSONArray("links").objects().map(::way).let { if (it.isNotEmpty()) shops = it }
        o.optString("join").let { if (it.isNotEmpty()) joinUrl = it }
        val left = "${o.optJSONArray("left")}"
        if (left != homeLeft && left.length > 2) Diag.note("home: ${got.size} sections, not shown (Amazon's own names): ${left.take(300)}")
        homeLeft = left
        if (got.isNotEmpty()) {
            if (cards == null) Diag.note("home: first ${got.size} cards after ${since(front)} ms")
            homeNote = ""
            cards = got
        }
        if (o.optString("ready") != "complete") return
        if (got.isEmpty()) main.postDelayed({ if (cards == null && kindOf(front) == "home") homeNote = "The page arrived, but nothing was found on it." }, 5000) // Amazon may put a page in between and load the real one by itself
        Diag.note("home: complete after ${since(front)} ms, pictures per card ${got.map { it.items.size }}")
        if (basket.startedAt == 0L) loadCart()
    }

    private fun gotProduct(o: JSONObject) {
        val asin = wanted
        if (asin.isEmpty() || o.optString("title").isEmpty()) return
        o.optJSONObject("sellers")?.let { gotSellers(asin, it) }
        val p = Product(
            o.optString("title"), o.optString("brand"), o.optString("price"), o.optString("typical"), o.optString("savings"), o.optString("rating"),
            o.optString("reviews"), o.optString("availability"), o.optString("delivery"), o.optJSONArray("photos").strings(),
            o.optJSONArray("choices").objects().map { c ->
                Choice(c.optString("name"), c.optString("now"), c.optJSONArray("options").objects().map { Option(it.getString("asin"), it.optString("label"), it.optString("photo"), it.optBoolean("on"), it.optString("note"), it.optString("price"), it.optString("was"), it.optString("deal"), it.optString("day"), it.optBoolean("prime")) })
            },
            o.optBoolean("canAdd"), o.optBoolean("top"), o.optString("ready") != "loading",
            o.optJSONArray("parts").objects().map { x ->
                Part(x.optString("id"), x.optString("title"), x.optJSONArray("blocks").objects().map { Block(it.optString("k"), it.optString("a"), it.optString("b")) })
            },
            o.optJSONArray("related").objects().map { x ->
                Others(x.optString("title"), x.optBoolean("ad"), x.optJSONArray("items").objects().map {
                    Item(it.getString("asin"), it.optString("title"), it.optString("price"), it.optString("rating"), "", "", "", "", it.optString("photo"), x.optBoolean("ad"))
                })
            },
            o.optJSONObject("opinions")?.let { x ->
                Opinions(
                    x.optBoolean("signIn"), x.optString("rating"), x.optString("total"), x.optString("say"),
                    x.optJSONArray("topics").objects().map { Topic(it.optString("name"), it.optString("count"), it.optString("mood")) },
                    x.optJSONArray("bars").objects().map { it.optString("stars") to it.optInt("part") },
                    x.optJSONArray("list").objects().map {
                        Review(it.optString("name"), it.optString("stars"), it.optString("title"), it.optString("date"), it.optString("body"), it.optBoolean("verified"), it.optJSONArray("photos").strings())
                    },
                )
            },
            o.optString("badge"),
            o.optJSONArray("films").objects().map { Film(it.optString("title"), it.optString("url"), it.optString("photo"), it.optString("long")) },
            o.optJSONArray("trail").objects().map(::filter), o.optString("brandUrl"), o.optBoolean("early"), o.optBoolean("gone"), o.optString("offers"), o.optInt("most", 1), o.optString("others"),
            (o.optJSONObject("offer") ?: JSONObject()).let { x ->
                val lines = x.optJSONArray("when")
                Terms(
                    x.optString("deal"), x.optString("before"), x.optString("why"), x.optString("keep"), x.optString("low"),
                    (0 until (lines?.length() ?: 0)).map { n -> lines!!.getJSONArray(n).let { l -> (0 until l.length()).map { l.getJSONArray(it).let { w -> w.getString(0) to w.getString(1) } } } },
                    x.optBoolean("prime"), x.optString("fast"), x.optString("leaf"), x.optString("leafSays"), x.optString("late"), x.optBoolean("guide"), x.optBoolean("finder"),
                )
            },
        )
        // How Amazon builds parts we cannot show yet (price history, highlights ...): names of its pieces, no text. Each kind once for each start of the app.
        o.optJSONObject("shapes")?.let { x -> x.keys().forEach { k -> if (shapesSeen.add(k)) Diag.note("product: Amazon's page has a part \"$k\", built as ${x.optString(k)}") } }
        val before = products[asin]
        if (before?.done == true && !p.done && addWanted.isEmpty()) return // loaded again after signing in: keep the full page on screen until the new one is whole
        products[asin] = p
        if (p.canAdd && before?.canAdd != true && busy.isEmpty()) productNote = "" // it came after all, so no red box any more
        if (p.canAdd && before?.canAdd != true) Diag.note("product: price and Add to cart after ${since(detail)} ms")
        if (p.done && before?.done != true) {
            Diag.note("product: text complete after ${since(detail)} ms, photos ${p.photos.size}, price ${p.price.isNotEmpty()}, add ${p.canAdd}, brand from: ${o.optString("how")}${if (p.canAdd) "" else ", pre-order ${p.early}, not to be had ${p.gone}, other sellers ${p.offers.isNotEmpty()}, buttons ${o.optJSONArray("hooks")}"}")
        }
        // Names of the parts and counts only, no text: shows which parts this kind of product has and what came late.
        val below = "parts ${p.parts.map { it.id }}, rows ${p.related.map { it.items.size }}, reviews ${p.opinions?.list?.size}, only signed in ${p.opinions?.signIn}, review parts ${o.optJSONObject("opinions")?.optJSONArray("hooks")}, summary ${p.opinions?.say?.isNotEmpty()}"
        if (p.done && below != belowSeen) {
            belowSeen = below
            Diag.note("product: after ${since(detail)} ms $below")
        }
        if (p.choices != before?.choices && p.choices.isNotEmpty()) Diag.note("product: choices ${p.choices.map { it.options.size }}")
        if (addWanted == asin && p.done && !p.canAdd) { // said at once, not after 20 seconds
            addWanted = ""
            busy = ""
            productNote = if (p.early) "This is a pre-order. Open it to place the order." else if (p.offers.isNotEmpty()) "Only other sellers have it. Open it to see their prices." else if (p.gone) "Amazon does not have it at the moment." else "Amazon wants a size or color first. Open it to choose."
        }
        if (addWanted == asin && p.canAdd && p.top) {
            addWanted = ""
            pressAdd(asin)
        }
    }

    private fun cartLine(o: JSONObject) = CartItem(
        o.getString("id"), o.getString("asin"), o.optString("title"), o.optString("price"), o.optString("quantity"), o.optString("photo"),
        o.words("facts"), o.optString("deal"), o.optString("off"), o.optString("was"), o.optString("unit"), o.optBoolean("prime"), o.optString("delivery"), o.optString("day"),
        o.optString("returns"), o.optString("stock"), o.optBoolean("few"), o.words("options"), o.optBoolean("save"), o.opt("tick") as? Boolean, o.optString("group"), o.optString("by"),
    )

    private fun gotCart(o: JSONObject) {
        if (o.optString("ready") == "loading") return
        val whole = Cart(
            o.optJSONArray("items").objects().map(::cartLine).distinctBy { it.id },
            o.optString("subtotal"), o.optBoolean("checkout"), o.optJSONArray("saved").objects().map(::cartLine).distinctBy { it.id }, o.opt("gift") as? Boolean, o.optString("hint"),
            o.optJSONArray("more").objects().map { x ->
                Others(x.optString("title"), false, x.optJSONArray("items").objects().map { Item(it.getString("asin"), it.optString("title"), it.optString("price"), it.optString("rating"), it.optString("reviews"), "", "", "", it.optString("photo"), false) })
            }.distinctBy { it.title },
            o.optString("select"), o.optJSONArray("sorts").objects().map(::filter), o.optJSONArray("groups").objects().map { CartGroup(it.getString("id"), it.optString("name"), it.optString("count"), it.opt("on") as? Boolean) }.distinctBy { it.id }, o.words("notes").distinct(),
        )
        sent = whole
        val c = ticked(whole)
        if (cart != c) Diag.note("cart: ${c.items.size} lines, ${c.saved.size} saved, ${c.more.size} rows below, tick boxes ${c.items.count { it.tick != null }}, select ${c.select}, ways to sort ${c.sorts.size}${o.optString("sortKind").let { if (it.isEmpty()) "" else " (sort is $it)" }}, groups ${c.groups.size}, notes ${c.notes.size}, gift ${c.gift}, count $count, checkout button ${c.checkout}, after ${since(basket)} ms")
        if (cart == null) cartNote = "" // the cart itself had failed and is here now; a failed change stays visible
        cart = c
        if (checkoutWanted && c.checkout) {
            pressCheckout()
        } else if (leftCart && (top as? Page.Web)?.why == "checkout") { // came back from checkout to the cart
            leftCart = false
            closeWeb()
        }
    }

    private fun steps(o: JSONObject) {
        val parts = o.optJSONArray("parts") ?: return
        val step = o.optString("path") + parts.length()
        if (step == stepSeen) return
        stepSeen = step
        Diag.note("page ${o.optString("path")} parts $parts") // names of page parts only, see engine.js
    }

    private fun robot(e: Engine, o: JSONObject) {
        Diag.note("${e.name}: robot check on the page")
        // The page answers most checks by itself, as in any browser. Still there after 10 s = it wants the person, so show it.
        main.postDelayed({
            if (e.last === o && top !is Page.Web) {
                Diag.note("${e.name}: robot check shown to the person")
                showWeb(e, "Amazon's check", "check")
            }
        }, 10_000)
    }
}
