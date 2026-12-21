package app.rustplayer

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.os.*
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.*

class MainActivity : Activity() {
    private val purple = Color.parseColor("#7C1CFF")
    private val gray = Color.parseColor("#1D1B26")
    private lateinit var store: Store
    private var all = listOf<Track>()
    private var shown = listOf<Track>()
    private var tab = "Library"
    private var filter: String? = null // selected playlist or folder
    private var sort = 0
    private var artFor: String? = null
    private val ui = Handler(Looper.getMainLooper())
    private lateinit var search: EditText
    private lateinit var rows: ListView
    private lateinit var art: ImageView
    private lateinit var now: TextView
    private lateinit var seek: SeekBar
    private lateinit var play: Button

    private fun round(color: Int) = GradientDrawable().apply { setColor(color); cornerRadius = 40f }
    private fun button(label: String, onClick: () -> Unit) = Button(this).apply {
        text = label; isAllCaps = false; setTextColor(Color.WHITE); background = round(gray); setOnClickListener { onClick() }
    }
    private fun row(vararg v: View) = LinearLayout(this).apply { v.forEach { addView(it, LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(4, 4, 4, 4) }) } }
    private fun send(action: String, extra: Intent.() -> Unit = {}) {
        startForegroundService(Intent(this, PlayerService::class.java).setAction(action).apply(extra))
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        store = Store(this)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; fitsSystemWindows = true; setBackgroundColor(Color.parseColor("#09080F")) }
        val tabs = LinearLayout(this)
        for (name in listOf("Playing", "Library", "Favorites", "History", "Playlists", "Folders")) {
            tabs.addView(button(name) { tab = name; filter = null; render() })
        }
        search = EditText(this).apply {
            hint = "Search songs"; setTextColor(Color.WHITE); setHintTextColor(Color.GRAY); isSingleLine = true
            addTextChangedListener(object : TextWatcher {
                override fun afterTextChanged(s: Editable?) = render()
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            })
        }
        rows = ListView(this)
        art = ImageView(this).apply { scaleType = ImageView.ScaleType.FIT_CENTER; background = round(gray) }
        now = TextView(this).apply { setTextColor(Color.WHITE); gravity = Gravity.CENTER; textSize = 16f }
        seek = SeekBar(this).apply {
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar, p: Int, user: Boolean) {}
                override fun onStartTrackingTouch(s: SeekBar) {}
                override fun onStopTrackingTouch(s: SeekBar) = send("seek") { putExtra("ms", s.progress) }
            })
        }
        play = button("▶") { send("toggle") }.apply { background = round(purple) }
        root.addView(HorizontalScrollView(this).apply { addView(tabs) })
        root.addView(row(search, button("Import") { pick() }, button("Settings") { settings() }))
        root.addView(art, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(rows, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(now)
        root.addView(seek)
        root.addView(row(button("🔀") { store.prefs.edit().putBoolean("shuffle", !store.prefs.getBoolean("shuffle", false)).apply() },
            button("⏮") { send("previous") }, play, button("⏭") { send("next") },
            button("🔁") { store.prefs.edit().putInt("repeat", (store.prefs.getInt("repeat", 0) + 1) % 3).apply() }))
        val audio = getSystemService(AudioManager::class.java)
        root.addView(SeekBar(this).apply {
            max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            progress = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
            contentDescription = "Volume"
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar, p: Int, user: Boolean) { if (user) audio.setStreamVolume(AudioManager.STREAM_MUSIC, p, 0) }
                override fun onStartTrackingTouch(s: SeekBar) {}
                override fun onStopTrackingTouch(s: SeekBar) {}
            })
        })
        setContentView(root)
        val permissions = if (Build.VERSION.SDK_INT >= 33) arrayOf("android.permission.READ_MEDIA_AUDIO", "android.permission.POST_NOTIFICATIONS")
            else arrayOf("android.permission.READ_EXTERNAL_STORAGE")
        requestPermissions(permissions, 1)
        render(); reload()
    }

    private fun reload() { Thread { val found = store.scan(); ui.post { all = found; render() } }.start() }
    override fun onRequestPermissionsResult(code: Int, p: Array<out String>, r: IntArray) = reload()

    private fun pick() = startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).setType("audio/*")
        .addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true), 2)

    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        if (res != RESULT_OK || data == null) return
        val clip = data.clipData
        val uris = if (clip != null) List(clip.itemCount) { clip.getItemAt(it).uri } else listOfNotNull(data.data)
        uris.forEach { contentResolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        store.save("imported", (store.list("imported") + uris.map { it.toString() }).distinct())
        reload()
    }

    private fun render() {
        art.visibility = if (tab == "Playing") View.VISIBLE else View.GONE
        rows.visibility = if (tab == "Playing") View.GONE else View.VISIBLE
        val lists = store.playlists()
        if (filter == null && (tab == "Playlists" || tab == "Folders")) {
            shown = listOf()
            val names = if (tab == "Folders") all.map { it.folder }.distinct().sorted() else lists.keys().asSequence().toList()
            fill(names)
            rows.setOnItemClickListener { _, _, i, _ -> filter = names[i]; render() }
            rows.setOnItemLongClickListener { _, _, i, _ -> if (tab == "Playlists") { lists.remove(names[i]); store.savePlaylists(lists); render() }; true }
            return
        }
        val byUri = all.associateBy { it.uri }
        val source = when (tab) {
            "Favorites" -> store.list("favorites").mapNotNull { byUri[it] }
            "History" -> store.list("history").mapNotNull { byUri[it] }
            "Playlists" -> lists.optJSONArray(filter ?: "")?.let { a -> (0 until a.length()).mapNotNull { byUri[a.getString(it)] } } ?: listOf()
            "Folders" -> all.filter { it.folder == filter }
            else -> all
        }
        val q = search.text.toString()
        shown = source.filter { "${it.title} ${it.artist} ${it.album}".contains(q, true) }
        if (tab != "History") shown = shown.sortedBy { listOf(it.title, it.artist, it.album)[sort].lowercase() }
        fill(shown.map { "${it.title}\n${it.artist} · ${it.album} · ${time(it.ms)}" })
        rows.setOnItemClickListener { _, _, i, _ -> store.save("queue", shown.map { it.uri }); send("play") { putExtra("index", i) } }
        rows.setOnItemLongClickListener { _, _, i, _ -> menu(shown[i]); true }
    }

    private fun fill(items: List<String>) {
        rows.adapter = object : ArrayAdapter<String>(this, android.R.layout.simple_list_item_1, items) {
            override fun getView(i: Int, v: View?, p: android.view.ViewGroup) = (super.getView(i, v, p) as TextView).apply { setTextColor(Color.WHITE) }
        }
    }

    private fun menu(t: Track) {
        val lists = store.playlists()
        val names = lists.keys().asSequence().toList()
        val options = listOf("Toggle favorite", "New playlist with this song") + names.map { "Add to or remove from $it" }
        AlertDialog.Builder(this).setTitle(t.title).setItems(options.toTypedArray()) { _, i ->
            if (i == 0) {
                val f = store.list("favorites")
                if (!f.remove(t.uri)) f.add(t.uri)
                store.save("favorites", f); render()
            } else if (i == 1) {
                val input = EditText(this)
                AlertDialog.Builder(this).setTitle("Playlist name").setView(input).setPositiveButton("Create") { _, _ ->
                    val n = input.text.toString().trim()
                    if (n.isNotEmpty() && !lists.has(n)) { lists.put(n, org.json.JSONArray(listOf(t.uri))); store.savePlaylists(lists); render() }
                }.show()
            } else {
                val a = lists.getJSONArray(names[i - 2])
                val items = MutableList(a.length()) { a.getString(it) }
                if (!items.remove(t.uri)) items.add(t.uri)
                lists.put(names[i - 2], org.json.JSONArray(items)); store.savePlaylists(lists); render()
            }
        }.show()
    }

    private fun settings() = AlertDialog.Builder(this).setTitle("Sort songs by")
        .setItems(arrayOf("Title", "Artist", "Album", "Rescan library", "Clear history")) { _, i ->
            when (i) { 3 -> reload(); 4 -> { store.save("history", listOf()); render() }
                else -> { sort = i; store.prefs.edit().putInt("sort", i).apply(); render() } }
        }.show()

    private fun time(ms: Long) = "%d:%02d".format(ms / 60000, ms / 1000 % 60)

    private val tick = object : Runnable {
        override fun run() {
            val t = PlayerService.track
            val mode = listOf("Repeat off", "Repeat all", "Repeat one")[store.prefs.getInt("repeat", 0)]
            val shuffle = if (store.prefs.getBoolean("shuffle", false)) "Shuffle on" else "Shuffle off"
            now.text = "${t?.title ?: "Nothing playing"}\n${t?.artist ?: ""}\n${time(PlayerService.position.toLong())} / ${time(t?.ms ?: 0)}   $shuffle, $mode"
            seek.max = t?.ms?.toInt() ?: 0
            if (!seek.isPressed) seek.progress = PlayerService.position
            play.text = if (PlayerService.playing) "⏸" else "▶"
            if (t?.uri != artFor) {
                artFor = t?.uri
                val bytes = t?.let { store.art(it.uri) }
                art.setImageBitmap(bytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size) })
                art.alpha = 0f; art.animate().alpha(1f).setDuration(400)
            }
            ui.postDelayed(this, 500)
        }
    }
    override fun onResume() { super.onResume(); sort = store.prefs.getInt("sort", 0); ui.post(tick) }
    override fun onPause() { super.onPause(); ui.removeCallbacks(tick) }
}
