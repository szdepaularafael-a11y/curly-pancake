package x.nexus
import android.content.Context
import android.graphics.drawable.*
import android.view.Gravity
import android.widget.*

val PURPLE = 0xFF8B35FF.toInt(); val RED = 0xFFFF294D.toInt(); val BLUE = 0xFF168BFF.toInt()
val BLACK = 0xFF08070D.toInt(); val WHITE = 0xFFF3F2FF.toInt()

fun Context.dp(v: Int) = (v * resources.displayMetrics.density).toInt()
fun Context.box(vararg colors: Int, radius: Int = 16) = GradientDrawable(GradientDrawable.Orientation.TL_BR, colors)
  .apply { cornerRadius = dp(radius).toFloat(); setStroke(dp(1), 0x888B35FF.toInt()) }
fun Context.chip(s: String, action: () -> Unit) = TextView(this).apply {
  text = s; setTextColor(WHITE); textSize = 13f; gravity = Gravity.CENTER; setPadding(dp(14), dp(11), dp(14), dp(11))
  background = box(0xF02A1350.toInt(), 0xF0120C20.toInt()); setOnClickListener { action() } }
fun LinearLayout.slider(name: String, max: Int, start: Int, change: (Int) -> Unit): SeekBar {
  val label = TextView(context).apply { text = "$name   $start"; setTextColor(WHITE) }
  addView(label)
  val bar = SeekBar(context).apply {
    this.max = max; progress = start
    progressTintList = android.content.res.ColorStateList.valueOf(PURPLE)
    thumbTintList = android.content.res.ColorStateList.valueOf(WHITE)
    setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
      override fun onProgressChanged(s: SeekBar, p: Int, user: Boolean) { if (user) { label.text = "$name   $p"; change(p) } }
      override fun onStartTrackingTouch(s: SeekBar) {}
      override fun onStopTrackingTouch(s: SeekBar) {}
    })
  }
  addView(bar, LinearLayout.LayoutParams(-1, context.dp(36)))
  return bar
}
