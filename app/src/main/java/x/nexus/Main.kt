package x.nexus
import android.app.Activity
import android.content.Intent
import android.graphics.*
import android.media.MediaPlayer
import android.net.Uri
import android.os.*
import android.view.*
import android.widget.*

class Main : Activity() {
  private lateinit var engine: Engine
  private lateinit var controls: LinearLayout
  private var player: MediaPlayer? = null
  private var surface: Surface? = null
  private val prefs by lazy { getSharedPreferences("core", MODE_PRIVATE) }
  private val handler = Handler(Looper.getMainLooper())
  private val names = listOf("Saturação" to 350, "Cores vivas" to 100, "Contraste" to 180, "Brilho" to 145, "Matiz" to 70,
    "Temperatura" to 100, "Nitidez" to 100, "Redução de ruído" to 100, "Bloom" to 100, "Vinheta" to 100, "Grão" to 100,
    "Linhas CRT" to 100, "Vermelho" to 200, "Verde" to 200, "Azul" to 200, "Proteger pele" to 100)
  private val looks = linkedMapOf(
    "Original" to intArrayOf(100,0,100,100,35,50,0,0,0,0,0,0,100,100,100,0),
    "Ultra cor" to intArrayOf(240,40,122,108,35,50,45,0,30,0,0,0,100,100,100,50),
    "Cinema" to intArrayOf(135,20,122,100,32,58,30,25,25,50,15,0,105,100,95,70),
    "Anime" to intArrayOf(190,35,118,108,35,46,60,35,40,0,0,0,100,100,108,0),
    "Neon" to intArrayOf(250,30,130,104,23,42,40,0,80,35,0,0,105,95,120,0),
    "Estourado" to intArrayOf(350,60,150,125,35,50,70,0,70,0,0,0,100,100,100,0),
    "Retrô" to intArrayOf(130,0,115,100,35,62,10,0,20,50,40,60,100,100,100,0))

  override fun onCreate(b: Bundle?) {
    super.onCreate(b)
    val root = FrameLayout(this).apply { setBackgroundColor(BLACK) }
    engine = Engine(this, { surface = it; player?.setSurface(it) }) { toast("Falha no shader: $it") }
    load(prefs.getString("now", null) ?: looks["Ultra cor"]!!.joinToString(","))
    root.addView(engine)
    engine.photo(demo())

    val top = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(dp(14), dp(34), dp(14), 0) }
    top.addView(TextView(this).apply { text = "PRISMA X"; textSize = 22f; setTextColor(WHITE) }, LinearLayout.LayoutParams(0, -2, 1f))
    top.addView(chip("Abrir vídeo ou foto") {
      startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
        .putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("video/*", "image/*")), 1) })
    root.addView(top, FrameLayout.LayoutParams(-1, -2, Gravity.TOP))

    controls = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(10), dp(16), dp(30)) }
    val panel = ScrollView(this).apply { addView(controls); background = box(0xDD1D0F33.toInt(), 0xE608070D.toInt(), radius = 24); visibility = View.GONE }
    root.addView(panel, FrameLayout.LayoutParams(-1, resources.displayMetrics.heightPixels * 48 / 100, Gravity.BOTTOM))
    show()

    val orb = ImageView(this).apply { setImageResource(R.drawable.icon); background = box(BLACK, BLACK, radius = 32); clipToOutline = true
      setOnClickListener { panel.visibility = if (panel.visibility == View.GONE) View.VISIBLE else View.GONE } }
    root.addView(orb, FrameLayout.LayoutParams(dp(58), dp(58), Gravity.END or Gravity.CENTER_VERTICAL).apply { rightMargin = dp(10) })
    engine.setOnClickListener { player?.let { if (it.isPlaying) it.pause() else it.start() } }
    setContentView(root)
  }

  private fun load(text: String) {
    val v = text.split(",").mapNotNull { it.toIntOrNull() }
    if (v.size == 16) v.forEachIndexed { i, n -> engine.values[i] = n.toFloat() }
  }
  private fun now() = engine.values.joinToString(",") { it.toInt().toString() }
  private fun save() { prefs.edit().putString("now", now()).apply(); engine.requestRender() }

  private fun show() {
    controls.removeAllViews()
    val row = LinearLayout(this)
    looks.forEach { (name, v) -> row.addView(chip(name) { load(v.joinToString(",")); save(); show() }) }
    controls.addView(HorizontalScrollView(this).apply { addView(row) })
    val mine = LinearLayout(this)
    mine.addView(chip("Salvar o meu") { prefs.edit().putString("mine", now()).apply(); toast("Perfil salvo") })
    mine.addView(chip("Usar o meu") { prefs.getString("mine", null)?.let { load(it); save(); show() } })
    mine.addView(chip("Pausar / tocar") { engine.performClick() })
    controls.addView(HorizontalScrollView(this).apply { addView(mine) })
    controls.slider("Antes e depois", 100, (engine.split * 100).toInt()) { engine.split = it / 100f; engine.requestRender() }
    player?.let { p ->
      val bar = controls.slider("Posição do vídeo (s)", maxOf(p.duration / 1000, 1), p.currentPosition / 1000) { p.seekTo(it * 1000) }
      handler.removeCallbacksAndMessages(null)
      handler.post(object : Runnable { override fun run() {
        if (player === p) { bar.progress = p.currentPosition / 1000; handler.postDelayed(this, 500) } } })
    }
    names.forEachIndexed { i, (name, max) -> controls.slider(name, max, engine.values[i].toInt()) { engine.values[i] = it.toFloat(); save() } }
  }

  override fun onActivityResult(req: Int, res: Int, data: Intent?) {
    val uri = data?.data ?: return
    try {
      release()
      if (contentResolver.getType(uri)?.startsWith("video") == true) play(uri) else {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) }
        var s = 1
        while (maxOf(o.outWidth, o.outHeight) / s > 2048) s *= 2
        contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = s }) }
          ?.let { engine.photo(it) }
        show()
      }
    } catch (e: Exception) { toast("Não consegui abrir o arquivo") }
  }

  private fun play(uri: Uri) {
    player = MediaPlayer().apply {
      setDataSource(this@Main, uri)
      surface?.let { setSurface(it) }
      isLooping = true
      setOnVideoSizeChangedListener { _, w, h -> engine.size(w, h) }
      setOnPreparedListener { engine.movie(); it.start(); show() }
      setOnErrorListener { _, _, _ -> toast("Esse vídeo não pôde ser reproduzido"); true }
      prepareAsync()
    }
  }

  private fun release() { handler.removeCallbacksAndMessages(null); player?.release(); player = null }
  private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

  private fun demo(): Bitmap {
    val b = Bitmap.createBitmap(720, 1280, Bitmap.Config.ARGB_8888); val c = Canvas(b); val p = Paint(Paint.ANTI_ALIAS_FLAG)
    p.shader = LinearGradient(0f, 0f, 0f, 1280f, intArrayOf(0xFF1B2A55.toInt(), 0xFF8A5A9E.toInt(), 0xFFD8957A.toInt()), null, Shader.TileMode.CLAMP)
    c.drawPaint(p); p.shader = null
    p.color = 0xFFFFE0A0.toInt(); c.drawCircle(360f, 640f, 130f, p)
    for (i in 0..11) {
      val x = i * 62f; val y = 760f + i * 97 % 260
      p.color = 0xFF1C1830.toInt(); c.drawRect(x, y, x + 54, 1280f, p)
      p.color = if (i % 2 == 0) 0xFF5AA0C0.toInt() else 0xFFC0607A.toInt()
      for (k in 0..6) c.drawRect(x + 12, y + 20 + k * 44, x + 28, y + 34 + k * 44, p)
    }
    return b
  }

  override fun onPause() { super.onPause(); player?.pause(); engine.onPause() }
  override fun onResume() { super.onResume(); engine.onResume() }
  override fun onDestroy() { release(); super.onDestroy() }
}
