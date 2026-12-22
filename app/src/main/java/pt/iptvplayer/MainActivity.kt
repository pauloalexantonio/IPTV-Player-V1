package pt.iptvplayer

import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.URL

data class Source(val name: String, val isFile: Boolean, val value: String)

class MainActivity : AppCompatActivity() {

    private lateinit var player: ExoPlayer
    private lateinit var adapter: ChannelAdapter
    private lateinit var recycler: RecyclerView
    private lateinit var leftPanel: View
    private lateinit var nowPlaying: TextView
    private lateinit var btnLists: Button
    private lateinit var prefs: SharedPreferences

    private var all: List<Channel> = emptyList()
    private var shown: List<Channel> = emptyList()
    private var current = -1
    private var onlyFavs = false
    private var favs: MutableSet<String> = mutableSetOf()
    private var sources = mutableListOf<Source>()
    private var pendingName = ""

    private val picker =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            uri?.let { onFilePicked(it) }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        prefs = getSharedPreferences("iptv", MODE_PRIVATE)
        favs = prefs.getStringSet("favs", emptySet())!!.toMutableSet()

        leftPanel = findViewById(R.id.leftPanel)
        nowPlaying = findViewById(R.id.nowPlaying)
        recycler = findViewById(R.id.recycler)
        btnLists = findViewById(R.id.btnLoad)

        player = ExoPlayer.Builder(this).build()
        findViewById<PlayerView>(R.id.player).player = player
        player.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                toast("Erro ao reproduzir este canal")
            }
        })

        adapter = ChannelAdapter(::play, ::toggleFav) { favs.contains(it.url) }
        recycler.layoutManager = LinearLayoutManager(this)
        recycler.adapter = adapter

        btnLists.setOnClickListener { showSources() }
        findViewById<Button>(R.id.btnFavs).setOnClickListener {
            onlyFavs = !onlyFavs
            refresh()
        }
        findViewById<Button>(R.id.btnFull).setOnClickListener {
            leftPanel.visibility = View.GONE
        }

        readSources()
        val active = prefs.getString("active", null)
        val s = sources.firstOrNull { it.value == active }
        when {
            s != null -> activate(s)
            sources.isNotEmpty() -> showSources()
            else -> showAdd()
        }
    }

    // ---------- Listas guardadas ----------

    private fun readSources() {
        sources.clear()
        val json = prefs.getString("sources", null)
        if (json != null) {
            val arr = JSONArray(json)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                sources += Source(o.getString("n"), o.getBoolean("f"), o.getString("v"))
            }
        } else {
            // migra o URL único da versão anterior
            prefs.getString("url", null)?.let {
                sources += Source("Lista 1", false, it)
                prefs.edit().putString("active", it).apply()
                writeSources()
            }
        }
    }

    private fun writeSources() {
        val arr = JSONArray()
        sources.forEach {
            arr.put(JSONObject().put("n", it.name).put("f", it.isFile).put("v", it.value))
        }
        prefs.edit().putString("sources", arr.toString()).apply()
    }

    private fun addSource(s: Source) {
        sources.removeAll { it.value == s.value }
        sources += s
        writeSources()
        activate(s)
    }

    private fun activate(s: Source) {
        prefs.edit().putString("active", s.value).apply()
        btnLists.text = "Listas: ${s.name}"
        if (s.isFile) loadFromFile(Uri.parse(s.value)) else loadFromUrl(s.value)
    }

    private fun showSources() {
        val items = sources.map { (if (it.isFile) "📁 " else "🌐 ") + it.name } + "➕ Adicionar lista"
        val dlg = AlertDialog.Builder(this)
            .setTitle("Listas (OK longo para apagar)")
            .setItems(items.toTypedArray()) { _, i ->
                if (i == sources.size) showAdd() else activate(sources[i])
            }
            .setNegativeButton("Fechar", null)
            .create()
        dlg.show()
        dlg.listView.setOnItemLongClickListener { _, _, pos, _ ->
            if (pos < sources.size) confirmDelete(sources[pos], dlg)
            true
        }
    }

    private fun confirmDelete(s: Source, parent: AlertDialog) {
        AlertDialog.Builder(this)
            .setTitle("Apagar \"${s.name}\"?")
            .setPositiveButton("Apagar") { _, _ ->
                sources.remove(s)
                writeSources()
                if (prefs.getString("active", null) == s.value) {
                    prefs.edit().remove("active").apply()
                    all = emptyList()
                    btnLists.text = getString(R.string.load_list)
                    refresh()
                }
                parent.dismiss()
                showSources()
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun showAdd() {
        val pad = (16 * resources.displayMetrics.density).toInt()
        val nameIn = EditText(this).apply { hint = "Nome (ex.: Desporto)"; setSingleLine() }
        val urlIn = EditText(this).apply { hint = getString(R.string.url_hint); setSingleLine() }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad / 2, pad, 0)
            addView(nameIn)
            addView(urlIn)
        }
        AlertDialog.Builder(this)
            .setTitle("Adicionar lista M3U")
            .setView(box)
            .setPositiveButton("Guardar URL") { _, _ ->
                val url = urlIn.text.toString().trim()
                if (url.isEmpty()) {
                    toast("Falta o URL")
                } else {
                    val name = nameIn.text.toString().trim().ifEmpty { "Lista ${sources.size + 1}" }
                    addSource(Source(name, false, url))
                }
            }
            .setNeutralButton("Escolher ficheiro") { _, _ ->
                pendingName = nameIn.text.toString().trim()
                picker.launch(arrayOf("*/*"))
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun onFilePicked(uri: Uri) {
        try {
            contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: Exception) { }
        val name = pendingName.ifEmpty {
            uri.lastPathSegment?.substringAfterLast('/')?.substringBeforeLast('.') ?: "Ficheiro"
        }
        addSource(Source(name, true, uri.toString()))
    }

    // ---------- Carregar canais ----------

    private fun loadFromUrl(url: String) {
        lifecycleScope.launch {
            try {
                val text = withContext(Dispatchers.IO) {
                    val c = URL(url).openConnection()
                    c.connectTimeout = 15000
                    c.readTimeout = 30000
                    c.getInputStream().bufferedReader().use { it.readText() }
                }
                setChannels(text)
            } catch (e: Exception) {
                toast("Não foi possível carregar a lista")
            }
        }
    }

    private fun loadFromFile(uri: Uri) {
        lifecycleScope.launch {
            try {
                val text = withContext(Dispatchers.IO) {
                    contentResolver.openInputStream(uri)!!.bufferedReader().use { it.readText() }
                }
                setChannels(text)
            } catch (e: Exception) {
                toast("Não foi possível ler o ficheiro")
            }
        }
    }

    private fun setChannels(text: String) {
        all = M3uParser.parse(text)
        toast(if (all.isEmpty()) "A lista não tem canais" else "${all.size} canais")
        current = -1
        refresh()
    }

    private fun refresh() {
        shown = if (onlyFavs) all.filter { favs.contains(it.url) } else all
        adapter.submit(shown)
    }

    private fun toggleFav(c: Channel) {
        if (!favs.remove(c.url)) favs.add(c.url)
        prefs.edit().putStringSet("favs", favs).apply()
        refresh()
    }

    // ---------- Reprodução ----------

    private fun play(c: Channel) {
        current = shown.indexOf(c)
        player.setMediaItem(MediaItem.fromUri(c.url))
        player.prepare()
        player.playWhenReady = true
        nowPlaying.text = c.name
        nowPlaying.visibility = View.VISIBLE
        nowPlaying.removeCallbacks(hideTitle)
        nowPlaying.postDelayed(hideTitle, 4000)
    }

    private val hideTitle = Runnable { nowPlaying.visibility = View.GONE }

    private fun zap(delta: Int) {
        if (shown.isEmpty()) return
        val next = ((if (current < 0) 0 else current) + delta + shown.size) % shown.size
        play(shown[next])
        recycler.scrollToPosition(next)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        return when (keyCode) {
            KeyEvent.KEYCODE_CHANNEL_UP, KeyEvent.KEYCODE_PAGE_UP -> { zap(1); true }
            KeyEvent.KEYCODE_CHANNEL_DOWN, KeyEvent.KEYCODE_PAGE_DOWN -> { zap(-1); true }
            KeyEvent.KEYCODE_MENU -> { showSources(); true }
            else -> super.onKeyDown(keyCode, event)
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (leftPanel.visibility == View.GONE) leftPanel.visibility = View.VISIBLE
        else super.onBackPressed()
    }

    override fun onStop() {
        super.onStop()
        player.pause()
    }

    override fun onDestroy() {
        super.onDestroy()
        player.release()
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
}
