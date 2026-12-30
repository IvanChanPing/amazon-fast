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

data class Item(
    val asin: String, val title: String, val price: String, val rating: String, val reviews: String, val bought: String,
    val delivery: String, val badge: String, val photo: String, val sponsored: Boolean, val typical: String = "",
    val off: String = "", val color: String = "", val dots: List<String> = emptyList(), val add: Boolean = false, // only on cards in a store: "-33%", chosen colour, colour dots, has its own Add to cart
)
/** One tile of a store. `shape` = width : height, 0 = not known. `goods` = a product with its price under it, `half` = two stand side by side. */
data class Spot(val half: Boolean, val goods: Boolean, val photo: String, val shape: Float, val url: String, val name: String, val words: String, val price: String, val film: String)
/** One block of a store page: tiles, row (to swipe), grid (two side by side) or one (a single wide card). */
data class Block2(val kind: String, val title: String, val url: String, val spots: List<Spot>, val items: List<Item>)
/** A brand's store page or a best seller list. `menu` = all its pages as a tree, `you` = address of the tab "For You", `left` = places Amazon fills only when they come into view. */
data class Shelves(val title: String, val brand: String, val hero: String, val heroShape: Float, val menu: Filter?, val you: String, val parts: List<Block2>, val left: Int, val done: Boolean)
/** One picture on the home page that leads somewhere, and the card it stands in; `big` = the tall pictures at the top. */
data class Way(val name: String, val url: String, val photo: String, val price: String)
data class Card(val big: Boolean, val title: String, val sub: String, val light: Boolean, val url: String, val ad: Boolean, val items: List<Way>)
/** A round button above the results; `options` empty = one tap does it. */
data class Filter(val name: String, val url: String, val on: Boolean, val options: List<Filter>)
/** One thing Amazon recognised in a photo: where (0..1 of width and height) and the products that look like it, best first. */
class Found(val box: Rect, val asins: List<String>)
/** What Amazon suggests while typing, with a small picture. */
data class Hint(val words: String, val photo: String)
/** The full-screen photo viewer: which photos, which one, and where on the screen the tapped photo stood. */
class Zoom(val photos: List<String>, start: Int, val from: Rect) {
    var at by mutableIntStateOf(start)
    var open by mutableStateOf(true) // false = it is on its way back into the page
}
/** `note` = what Amazon writes under a size, "2 options from $20.32". */
data class Option(val asin: String, val label: String, val photo: String, val on: Boolean, val note: String)
data class Film(val title: String, val url: String, val photo: String, val long: String)
data class Choice(val name: String, val now: String, val options: List<Option>)
data class Product(
    val title: String, val brand: String, val price: String, val typical: String, val savings: String, val rating: String, val reviews: String,
    val availability: String, val delivery: String, val photos: List<String>, val choices: List<Choice>,
    val canAdd: Boolean, val top: Boolean, val done: Boolean, val parts: List<Part>, val related: List<Others>, val opinions: Opinions?,
    val badge: String, val films: List<Film>, val path: List<Filter>, val brandUrl: String,
)

/** One line of a product part: h heading, p text, li point, row name (a) + value (b), img picture address. */
data class Block(val k: String, val a: String, val b: String)
data class Part(val id: String, val title: String, val blocks: List<Block>)
/** A row of other products; `ad` = Amazon marks it as sponsored, and so do we. */
data class Others(val title: String, val ad: Boolean, val items: List<Item>)
data class Topic(val name: String, val count: String, val mood: String)
data class Review(val name: String, val stars: String, val title: String, val date: String, val body: String, val verified: Boolean, val photos: List<String>)
/** `signIn` = Amazon shows the single reviews only after signing in. */
data class Opinions(val signIn: Boolean,val rating: String, val total: String, val say: String, val topics: List<Topic>, val bars: List<Pair<String, Int>>, val list: List<Review>)
data class CartItem(val id: String, val asin: String, val title: String, val price: String, val quantity: String, val photo: String)
data class Cart(val items: List<CartItem>, val subtotal: String, val checkout: Boolean)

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
class Listing(val n: Int) {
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
    var picked by mutableStateOf("")
    var nothing by mutableStateOf(false)
    var asked = "" // address of the search on screen
    var words = "" // search words in the address that is loading; Amazon's page must say the same ones
    var next = ""
    var pageNo = 1
    var firstSeen = false
}

private const val HOME = "https://www.amazon.com"
private val PAGE_ID = Regex("page/([0-9A-Fa-f-]{36})")
private val SHELF = Regex("^/stores/.*page/|^/gp/(bestsellers|new-releases|movers-and-shakers|most-wished-for|most-gifted)(/|$)|/zgbs(/|$)")
/** Two addresses of the same store page: Amazon writes it with and without the brand's name. */
internal fun samePage(a: String, b: String) = PAGE_ID.find(a)?.groupValues?.get(1).let { if (it != null) it == PAGE_ID.find(b)?.groupValues?.get(1) else a.trimEnd('/') == b.trimEnd('/') }
private const val CART = "$HOME/gp/aw/c"
private const val ORDERS = "$HOME/gp/css/order-history"
private val LINK = Regex("amazon\\.com/.*(?:dp|gp/product|gp/aw/d)/([A-Z0-9]{10})|^(B0[A-Z0-9]{8})$")
private fun JSONArray?.objects(): List<JSONObject> = if (this == null) emptyList() else (0 until length()).map { getJSONObject(it) }
private fun JSONArray?.strings(): List<String> = if (this == null) emptyList() else (0 until length()).map { getString(it) }

/** Everything the screens show, filled by the unseen Amazon pages. Main thread only. `onWeb` brings a real page to the front, or none. */
class Shop(private val kept: SharedPreferences, make: (String, (Engine, JSONObject) -> Unit, (Engine, String) -> Unit) -> Engine, private val onWeb: (Engine?) -> Unit) {
    private val main = Handler(Looper.getMainLooper())
    val stack = mutableStateListOf<Page>(Page.Home)
    val top get() = stack.last()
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
    var signedIn by mutableStateOf<Boolean?>(null)
        private set
    var hello by mutableStateOf("") // first name, as Amazon greets; shown on the You page, never in the log
        private set

    var cards by mutableStateOf<List<Card>?>(null) // the home page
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
    var picked: String
        get() = list.picked
        private set(v) { list.picked = v }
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
    var lensBusy by mutableStateOf(false)
        private set
    var lensNote by mutableStateOf("")
        private set
    var zoom by mutableStateOf<Zoom?>(null)
    var barAway by mutableStateOf(false) // the product page puts Add to Cart where the bottom bar stands
    var tint by mutableStateOf<Color?>(null) // colour of the big picture on the home page; the top bar takes it on
    var homeDown by mutableStateOf(false) // the home page is being moved towards its end: shop buttons away, white veil behind the search field
    var film by mutableStateOf<Film?>(null) // product video that is playing
    val shelves = mutableStateMapOf<String, Shelves>() // store pages and best seller lists, by address
    var shelfNote by mutableStateOf("")
        private set
    var storeMenu by mutableStateOf(false) // the list of a store's pages is unrolled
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
    fun go(url: String, anew: Boolean = false, called: String = "", over: Boolean = called.isNotEmpty()) {
        if (anew) list = Listing(++lists)
        asked = url
        nothing = false
        query = Uri.parse(url).getQueryParameter("k") ?: query
        items.clear()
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
            picked = ""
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

    /** A choice in a filter; the panel stays open and shows the new state when it is there. */
    fun pick(f: Filter) {
        picked = f.url
        go(f.url)
    }

    /** After a failure: the same search once more. */
    fun retry() = go(asked)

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
        panelOpen = false
        drop = ""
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
            path.trimEnd('/') == "/s" -> go(whole, true, if (u.getQueryParameter("k") == null) name else "", over = true)
            path.isNotEmpty() && u.getQueryParameter("field-lbr_brands_browse-bin") != null -> go(whole, true, name.ifEmpty { "Brand" })
            SHELF.containsMatchIn(path) -> visit(whole, name)
            else -> page(name.ifEmpty { "Amazon" }, whole)
        }
    }

    /** The line with the brand on a product page: "Visit the X Store" is a store, "Brand: X" a list. */
    fun brand(p: Product) = follow(p.brandUrl, p.brand.removePrefix("Brand: ").removePrefix("Visit the ").removeSuffix(" Store"))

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
                            off = it.optString("off"), color = it.optString("color"), dots = it.optJSONArray("dots").strings(), add = it.optBoolean("add"),
                        )
                    },
                )
            },
            o.optInt("left"), o.optString("ready") == "complete",
        )
        val before = shelves[url]
        if (got.parts.isEmpty()) {
            if (got.done) main.postDelayed({ if (shelfWanted == url && shelves[url] == null) shelfNote = "The page arrived, but nothing was found on it." }, 6000) // Amazon fills these pages a moment later
            return
        }
        if (before?.done == true && !got.done) return // loaded again: keep the full page on screen until the new one is whole
        shelfNote = ""
        shelves[url] = got
        if (before == null || (got.done && !before.done) || got.left != before.left) { // kinds and numbers only, no names
            Diag.note("store: ${got.parts.size} blocks ${got.parts.groupingBy { it.kind }.eachCount()}, ${got.parts.sumOf { it.items.size + it.spots.size }} things, ${got.left} places still empty, for you ${got.you.isNotEmpty()}, complete ${got.done}, after ${since(mall)} ms, blocks ${o.optJSONArray("kinds")}")
        }
    }

    /** One of Amazon's own pages that we have no screen for. */
    fun page(title: String, url: String) {
        showWeb(account, title, "page")
        account.load(if (url.startsWith("/")) HOME + url else url)
    }

    /** The bottom bar. Home goes back to the start; the others lie on top of it. */
    fun tab(p: Page) {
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
        panelOpen = false
        drop = ""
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

    fun reloadHome() {
        homeNote = ""
        front.load("$HOME/")
    }

    fun more() {
        if (searching || next.isEmpty()) return
        val url = next
        next = ""
        searching = true
        firstSeen = false
        pageNo = Uri.parse(url).getQueryParameter("page")?.toIntOrNull() ?: (pageNo + 1)
        load(url)
    }

    /** `fly` = name of the photo that was tapped; the same photo then flies into the product page. */
    fun open(asin: String, from: Item? = null, fly: String = "") {
        stack.add(Page.Detail(asin, from, opened++, fly))
        if (products[asin]?.done != true) fetch(asin)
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

    fun add(asin: String) {
        if (busy.isNotEmpty()) return
        busy = asin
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
        detail.press("add") { ok ->
            if (!ok) {
                busy = ""
                productNote = "Add to cart: the button was not found on Amazon's page."
                Diag.note("add: no button")
            } else {
                watch(asin) {
                    val done = (count ?: 0) > before
                    if (done) {
                        Diag.note("add: OK in ${now() - at} ms, count $before -> $count")
                        busy = ""
                        added = asin
                        if (kindOf(detail) != "product") wanted = "" // the page moved on, so the next add loads it again
                        loadCart()
                    }
                    done
                }
            }
        }
    }

    fun change(line: CartItem, what: String) {
        if (busy.isNotEmpty()) return
        busy = line.id
        cartNote = ""
        fun lines() = cart?.items?.map { it.id to it.quantity }
        val before = lines()
        val at = now()
        basket.press(what, line.id) { ok ->
            if (!ok) {
                busy = ""
                cartNote = "Change \"$what\": the button was not found on Amazon's page."
                Diag.note("cart $what: no button")
            } else {
                watch(line.id) {
                    val done = lines() != before
                    if (done) {
                        busy = ""
                        Diag.note("cart $what: OK in ${now() - at} ms")
                    }
                    done
                }
            }
        }
        main.postDelayed({
            if (busy == line.id) {
                busy = ""
                Diag.note("cart $what: no answer in 12 s")
                loadCart()
                cartNote = "Change \"$what\": Amazon did not confirm it within 12 seconds."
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
        if (top == Page.InCart) return
        stack.add(Page.InCart)
        if (kindOf(basket) != "cart") loadCart()
    }

    fun loadCart() {
        cartNote = ""
        basket.load(CART)
    }

    fun checkout() {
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
    fun productFallback() = fallback(detail, "PRODUCT PAGE FAILED IN OUR APP")
    fun cartFallback() = fallback(basket, "CART FAILED IN OUR APP")
    fun storeFallback() = fallback(mall, "STORE PAGE FAILED IN OUR APP")
    private fun fallback(e: Engine, title: String) {
        Diag.note("${e.name}: FAILED, person goes on with Amazon's page")
        showWeb(e, title, "fallback")
    }

    private fun showWeb(e: Engine, title: String, why: String) {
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
        loadCart()
        if (w.why == "check" && w.engine !== basket && w.engine.last?.optBoolean("robot") == true) {
            onProblem(w.engine, "Amazon's check was closed before it was passed, so the page did not come.")
        }
    }

    /** False = nothing left to go back to, so the app may close. */
    fun back(): Boolean {
        if (film != null) {
            film = null
            return true
        }
        zoom?.let {
            it.open = false
            return true
        }
        if (panelOpen || drop.isNotEmpty()) {
            panelOpen = false
            drop = ""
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
                if (searching && loadedFor !== list) go(asked) // it was left before it had arrived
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
                picked = ""
                note = text
            }
            detail -> {
                productNote = text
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
        }
        if (o.has("count")) count = o.getInt("count")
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
            e === results && searching && open?.engine !== e && complete -> between(e, o)
            e === front && t == "home" -> gotHome(o)
            e === front && complete && cards == null && open?.engine !== e -> between(e, o)
            e === detail && t == "product" -> gotProduct(o)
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
            open != null && open.engine === e && o.has("parts") -> steps(o) // names of the page's parts, to build our own screen for it later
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

    private fun gotResults(o: JSONObject) {
        if (loadedFor !== list || !o.optString("query").equals(list.words, ignoreCase = true) || o.optInt("page", 1) != pageNo) return
        val have = items.mapTo(HashSet()) { it.asin }
        val fresh = o.optJSONArray("items").objects().filter { have.add(it.getString("asin")) }.map {
            Item(
                it.getString("asin"), it.optString("title"), it.optString("price"), it.optString("rating"), it.optString("reviews"), it.optString("bought"),
                it.optString("delivery"), it.optString("badge"), it.optString("photo"), it.optBoolean("sponsored"), it.optString("typical"),
            )
        }
        if (fresh.isNotEmpty() && !firstSeen) {
            firstSeen = true
            Diag.note("search page $pageNo: first ${fresh.size} on screen after ${since(results)} ms")
        }
        if (fresh.isNotEmpty()) note = "" // it came after all, so no red box any more
        grid = o.optBoolean("grid")
        val buttons = o.optJSONArray("filters").objects().map(::filter)
        if (buttons.isNotEmpty()) filters = buttons
        val more = o.optJSONArray("ideas").objects().map(::filter)
        if (more.isNotEmpty()) ideas = more
        val rows = o.optJSONArray("panel").objects().map(::filter)
        if (rows.isNotEmpty()) {
            panel = rows
            total = o.optString("total")
            Diag.note("filters: ${rows.size} names, ${rows.sumOf { r -> r.options.sumOf { it.options.size } }} choices")
        }
        items.addAll(fresh)
        if (o.optString("ready") == "loading") return
        next = o.optString("next")
        if (searching) {
            searching = false
            picked = ""
            Diag.note("search page $pageNo: text complete after ${since(results)} ms, ${items.size} in list, priced ${items.count { it.price.isNotEmpty() }}, more = ${next.isNotEmpty()}")
        }
        nothing = items.isEmpty() && o.optBoolean("none")
        if (items.isEmpty() && !nothing && o.optString("ready") == "complete") note = "The page arrived, but no products were found on it."
    }

    private fun filter(o: JSONObject): Filter = Filter(o.optString("name"), o.optString("url"), o.optBoolean("on"), o.optJSONArray("options").objects().map(::filter))

    private fun gotHome(o: JSONObject) {
        val got = o.optJSONArray("cards").objects().map { c ->
            Card(
                c.optBoolean("big"), c.optString("title"), c.optString("sub"), c.optBoolean("light"), c.optString("url"), c.optBoolean("ad"),
                c.optJSONArray("items").objects().map { Way(it.optString("name"), it.optString("url"), it.optString("photo"), it.optString("price")) },
            )
        }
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
        val p = Product(
            o.optString("title"), o.optString("brand"), o.optString("price"), o.optString("typical"), o.optString("savings"), o.optString("rating"),
            o.optString("reviews"), o.optString("availability"), o.optString("delivery"), o.optJSONArray("photos").strings(),
            o.optJSONArray("choices").objects().map { c ->
                Choice(c.optString("name"), c.optString("now"), c.optJSONArray("options").objects().map { Option(it.getString("asin"), it.optString("label"), it.optString("photo"), it.optBoolean("on"), it.optString("note")) })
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
            o.optJSONArray("trail").objects().map(::filter), o.optString("brandUrl"),
        )
        val before = products[asin]
        if (before?.done == true && !p.done && addWanted.isEmpty()) return // loaded again after signing in: keep the full page on screen until the new one is whole
        products[asin] = p
        if (p.canAdd && before?.canAdd != true && busy.isEmpty()) productNote = "" // it came after all, so no red box any more
        if (p.canAdd && before?.canAdd != true) Diag.note("product: price and Add to cart after ${since(detail)} ms")
        if (p.done && before?.done != true) {
            Diag.note("product: text complete after ${since(detail)} ms, photos ${p.photos.size}, price ${p.price.isNotEmpty()}, add ${p.canAdd}")
        }
        // Names of the parts and counts only, no text: shows which parts this kind of product has and what came late.
        val below = "parts ${p.parts.map { it.id }}, rows ${p.related.map { it.items.size }}, reviews ${p.opinions?.list?.size}, only signed in ${p.opinions?.signIn}, review parts ${o.optJSONObject("opinions")?.optJSONArray("hooks")}, summary ${p.opinions?.say?.isNotEmpty()}"
        if (p.done && below != belowSeen) {
            belowSeen = below
            Diag.note("product: after ${since(detail)} ms $below")
        }
        if (p.choices != before?.choices && p.choices.isNotEmpty()) Diag.note("product: choices ${p.choices.map { it.options.size }}")
        if (addWanted == asin && p.canAdd && p.top) {
            addWanted = ""
            pressAdd(asin)
        }
    }

    private fun gotCart(o: JSONObject) {
        if (o.optString("ready") == "loading") return
        val c = Cart(
            o.optJSONArray("items").objects().map {
                CartItem(it.getString("id"), it.getString("asin"), it.optString("title"), it.optString("price"), it.optString("quantity"), it.optString("photo"))
            }.distinctBy { it.id },
            o.optString("subtotal"), o.optBoolean("checkout"),
        )
        if (cart != c) Diag.note("cart: ${c.items.size} lines, count $count, checkout button ${c.checkout}, after ${since(basket)} ms")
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
