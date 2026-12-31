// Versões nativas e leves de componentes do React Bits (https://reactbits.dev), © 2026 David Haz,
// MIT + Commons Clause: ver LICENCA-REACTBITS.md. Uso dentro do app; não redistribuir os componentes à parte.
// Veio de controle/Bits.kt, mas agora é própria: lá as peças passaram para a biblioteca do Google, aqui o app fica sem ela para abrir rápido.
// Regra: desenho simples em Canvas e nenhum quadro gasto com o componente parado.
package br.kr.olho

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Resources
import android.graphics.*
import android.view.*
import android.view.animation.PathInterpolator
import android.widget.*
import kotlin.math.*

/** Cor com função: amarelo confirma, vermelho cancela, DESTAQUE diz qual computador está na mão. */
object Tom {
    const val FUNDO = 0xFF202B2F.toInt(); const val POCO = 0xFF151D20.toInt(); const val PLACA = 0xFF33434A.toInt(); const val TRILHO = 0xFF172023.toInt()
    const val LINHA = 0xFF43555D.toInt(); const val SOMBRA = 0xFF10171A.toInt(); const val TINTA = 0xFFF3F0E7.toInt(); const val APAGADO = 0xFFA9B6B7.toInt(); const val ESCURO = 0xFF141B1E.toInt()
    const val AMARELO = 0xFFF6C433.toInt(); const val VERDE = 0xFF45CF97.toInt(); const val AMBAR = 0xFFFFA94D.toInt(); const val VERMELHO = 0xFFFF7D66.toInt()
    const val MAC = 0xFFD9E0E3.toInt(); const val CACHY = 0xFF2ED1AE.toInt()
    var DESTAQUE = CACHY
}
private val D = Resources.getSystem().displayMetrics.density
val Int.dp get() = (this * D + .5f).toInt()
val Float.dp get() = this * D
val SAIDA = PathInterpolator(.23f, 1f, .32f, 1f)
fun animado() = ValueAnimator.areAnimatorsEnabled()
fun mistura(a: Int, b: Int, t: Float): Int {
    fun c(s: Int) = (((a shr s) and 255) + (((b shr s) and 255) - ((a shr s) and 255)) * t).toInt() shl s
    return c(24) or c(16) or c(8) or c(0)
}
private fun alfa(cor: Int, a: Float) = (cor and 0xFFFFFF) or ((a.coerceIn(0f, 1f) * 255).toInt() shl 24)
private fun suave(t: Float): Float { val x = t.coerceIn(0f, 1f); return x * x * x * (x * (x * 6 - 15) + 10) }

/** Chama [passo] a cada quadro enquanto ele devolver true; depois dorme. */
class Relogio(private val v: View, private val passo: (Float) -> Boolean) : Runnable {
    private var antes = 0L; private var vivo = false
    fun acorda() { if (!vivo) { vivo = true; antes = 0; v.postOnAnimation(this) } }
    override fun run() {
        if (!v.isAttachedToWindow || !v.isShown) { vivo = false; return }
        val t = System.nanoTime(); val dt = if (antes == 0L) .016f else ((t - antes) / 1e9f).coerceAtMost(.034f); antes = t
        if (passo(dt)) v.postOnAnimation(this) else vivo = false
        v.invalidate()
    }
}
class Mola(var x: Float, private val rigidez: Float, private val atrito: Float) {
    var alvo = x; var v = 0f
    fun anda(dt: Float): Boolean {
        repeat(2) { v += ((alvo - x) * rigidez - v * atrito) * dt / 2; x += v * dt / 2 }
        if (abs(alvo - x) < .002f && abs(v) < .02f) { x = alvo; v = 0f; return false }
        return true
    }
}

/** DotGrid: pontos que fogem do dedo, onda no toque e volta com mola. */
class DotGrid(private val v: View) {
    private val passo = 23f.dp; private var n = 0; private var w = 0; private var h = 0
    private var bx = FloatArray(0); private var by = bx; private var ox = bx; private var oy = bx; private var vx = bx; private var vy = bx
    private val faixas = 6; private var pts = Array(faixas) { FloatArray(0) }; private val qt = IntArray(faixas)
    private val tintas = Array(faixas) { Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND; val t = it / (faixas - 1f); strokeWidth = (3.2f + 3.6f * t).dp } }
    init { cores() }
    fun cores() = tintas.forEachIndexed { i, p -> p.color = mistura(0xFF2C3A40.toInt(), Tom.DESTAQUE, i / (faixas - 1f)) }
    private var dx = 0f; private var dy = 0f; private var fx = 0f; private var fy = 0f; private var presenca = 0f; var dentro = false
    private val ondas = ArrayList<FloatArray>()
    private val relogio = Relogio(v, ::anda)
    fun tamanho(lw: Int, lh: Int) {
        if (lw == w && lh == h || lw == 0 || lh == 0) return
        w = lw; h = lh; val c = (w / passo).toInt().coerceAtLeast(1); val l = (h / passo).toInt().coerceAtLeast(1); n = c * l
        bx = FloatArray(n) { (w - (c - 1) * passo) / 2 + it % c * passo }; by = FloatArray(n) { (h - (l - 1) * passo) / 2 + it / c * passo }
        ox = FloatArray(n); oy = FloatArray(n); vx = FloatArray(n); vy = FloatArray(n); pts = Array(faixas) { FloatArray(n * 2) }
    }
    fun dedo(x: Float, y: Float, mx: Float, my: Float) { dx = x; dy = y; fx += mx; fy += my; dentro = true; if (animado()) relogio.acorda() }
    fun onda(x: Float, y: Float) { if (animado()) { if (ondas.size < 3) ondas += floatArrayOf(x, y, 0f); relogio.acorda() } }
    private fun anda(dt: Float): Boolean {
        val r = 110f.dp; var mexe = false; presenca += ((if (dentro) 1f else 0f) - presenca) * (1 - exp(-dt / .12f))
        for (o in ondas) o[2] += dt * 620f.dp
        val vel = hypot(fx, fy).coerceAtMost(40f.dp)
        for (i in 0 until n) {
            var ax = -ox[i] * 170 - vx[i] * 13; var ay = -oy[i] * 170 - vy[i] * 13
            val ex = bx[i] + ox[i] - dx; val ey = by[i] + oy[i] - dy
            if (vel > 0 && abs(ex) < r && abs(ey) < r) { val d = hypot(ex, ey); if (d < r) { val f = suave(1 - d / r) * vel * 95; val k = if (d > 1) 1 / d else 0f; ax += f * ex * k; ay += f * ey * k } }
            for (o in ondas) { val px = bx[i] - o[0]; val py = by[i] - o[1]; val d = hypot(px, py); val u = (d - o[2]) / (30f.dp); if (abs(u) < 1.6f && d > 1) { val f = exp(-u * u) * (1 - o[2] / 330f.dp).coerceAtLeast(0f) * 2600f.dp; ax += f * px / d; ay += f * py / d } }
            vx[i] += ax * dt; vy[i] += ay * dt; ox[i] += vx[i] * dt; oy[i] += vy[i] * dt
            if (abs(ox[i]) + abs(oy[i]) > .25f || abs(vx[i]) + abs(vy[i]) > 4f) mexe = true
        }
        fx = 0f; fy = 0f; ondas.removeAll { it[2] > 340f.dp }
        if (!mexe && !dentro && presenca < .02f) { presenca = 0f; ox.fill(0f); oy.fill(0f); vx.fill(0f); vy.fill(0f) }
        // Com o dedo parado não há o que redesenhar: o próximo movimento acorda de novo.
        return mexe || ondas.isNotEmpty() || (if (dentro) presenca < .97f else presenca > 0)
    }
    fun desenha(c: Canvas) {
        qt.fill(0); val r = 120f.dp
        for (i in 0 until n) {
            val x = bx[i] + ox[i]; val y = by[i] + oy[i]; var e = (abs(ox[i]) + abs(oy[i])) / 16f.dp
            if (presenca > 0) { val d = hypot(x - dx, y - dy); if (d < r) e = max(e, suave(1 - d / r) * .8f * presenca) }
            val k = (e.coerceAtMost(1f) * (faixas - 1) + .5f).toInt(); pts[k][qt[k]++] = x; pts[k][qt[k]++] = y
        }
        for (k in 0 until faixas) if (qt[k] > 0) c.drawPoints(pts[k], 0, qt[k], tintas[k])
    }
}

/** ClickSpark: faíscas no ponto do toque. */
class ClickSpark(v: View) {
    private val f = ArrayList<FloatArray>(); private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Tom.TINTA; strokeWidth = 2f.dp; strokeCap = Paint.Cap.ROUND }
    private val relogio = Relogio(v) { dt -> f.forEach { it[2] += dt / .4f }; f.removeAll { it[2] >= 1 }; f.isNotEmpty() }
    fun solta(x: Float, y: Float) { if (animado() && f.size < 4) { f += floatArrayOf(x, y, 0f); relogio.acorda() } }
    fun desenha(c: Canvas) { for (s in f) { val e = s[2] * (2 - s[2]); val d = (10 + e * 22).dp; val l = 10 * (1 - e).dp; for (k in 0 until 8) { val a = k * PI.toFloat() / 4; val x = cos(a); val y = sin(a); c.drawLine(s[0] + d * x, s[1] + d * y, s[0] + (d + l) * x, s[1] + (d + l) * y, p) } } }
}

/** ShinyText enquanto [brilha] e DecryptedText a cada texto novo. */
@SuppressLint("AppCompatCustomView")
class TextoVivo(c: Context) : TextView(c) {
    var brilha = false; set(x) { field = x; if (x && animado()) relogio.acorda() else { paint.shader = null; invalidate() } }
    private var final = ""; private var t = 1f; private var luz = 0f; private val m = Matrix(); private var grad: LinearGradient? = null
    private val relogio = Relogio(this) { dt ->
        if (t < 1) { t += dt / .45f; val ate = (final.length * t).toInt(); super.setText(if (t >= 1) final else String(CharArray(final.length) { i -> if (i < ate || !final[i].isLetterOrDigit()) final[i] else "abcdefghkmnopqrstuvxz0123456789".random() })) }
        if (brilha) { luz = (luz + dt / 1.6f) % 1f; m.setTranslate((luz * 2.4f - .7f) * max(width, 1), 0f); val g = grad ?: LinearGradient(0f, 0f, 90f.dp, 0f, intArrayOf(currentTextColor, Tom.TINTA, currentTextColor), null, Shader.TileMode.CLAMP).also { grad = it }; g.setLocalMatrix(m); paint.shader = g }
        t < 1 || brilha
    }
    fun mostra(s: String) { if (s == final) return; final = s; contentDescription = s; if (animado() && isShown) { t = 0f; relogio.acorda() } else { t = 1f; text = s } }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); if (brilha) relogio.acorda() }
    override fun onVisibilityAggregated(v: Boolean) { super.onVisibilityAggregated(v); if (v && brilha && animado()) relogio.acorda(); if (!v && t < 1) { t = 1f; text = final } }
}

/** SignalOrb em miniatura: respira só enquanto trabalha. */
class SignalOrb(c: Context) : View(c) {
    private var cor = Tom.AMBAR; private var ativo = false; private var t = 0f; private val p = Paint(Paint.ANTI_ALIAS_FLAG); private var luz: RadialGradient? = null
    private val relogio = Relogio(this) { dt -> t += dt; ativo }
    fun estado(nova: Int, trabalha: Boolean) { cor = nova; ativo = trabalha && animado(); luz = null; if (ativo) relogio.acorda(); invalidate() }
    override fun onVisibilityAggregated(v: Boolean) { super.onVisibilityAggregated(v); if (v && ativo) relogio.acorda() }
    override fun onDraw(c: Canvas) {
        val r = min(width, height) / 2f; val s = if (ativo) .5f + .5f * sin(t * 5) else .6f
        p.shader = null; p.color = alfa(cor, .10f + .20f * s); c.drawCircle(width / 2f, height / 2f, r * (.72f + .28f * s), p)
        p.color = Color.BLACK; p.shader = luz ?: RadialGradient(width / 2f - r * .2f, height / 2f - r * .22f, r * .75f, intArrayOf(Color.WHITE, cor, mistura(cor, Color.BLACK, .55f)), floatArrayOf(0f, .45f, 1f), Shader.TileMode.CLAMP).also { luz = it }
        c.drawCircle(width / 2f, height / 2f, r * .55f, p)
    }
}

/** RubberSegment: a borda da frente corre e a de trás vem esticando. */
class RubberSegment(c: Context, itens: List<String>, private var atual: Int, private val icones: List<Int> = emptyList(), private val muda: (Int) -> Unit) : LinearLayout(c) {
    private val e = Mola(0f, 420f, 34f); private val d = Mola(0f, 420f, 34f); private val p = Paint(Paint.ANTI_ALIAS_FLAG); private var x0 = 0f; private var pega = false
    private val relogio = Relogio(this) { dt -> val a = e.anda(dt); val b = d.anda(dt); a || b }
    init {
        setWillNotDraw(false); setPadding(4.dp, 4.dp, 4.dp, 4.dp)
        itens.forEachIndexed { i, s -> addView(TextView(c).apply { text = s; textSize = 14f; typeface = Typeface.create("sans-serif-medium", 0); gravity = Gravity.CENTER; isSingleLine = true; setOnClickListener { vai(i, true) }
            icones.getOrNull(i)?.let { r -> setPadding(9.dp, 0, 7.dp, 0); compoundDrawablePadding = 1.dp; setCompoundDrawables(c.getDrawable(r)!!.mutate().apply { setBounds(0, 0, 17.dp, 17.dp) }, null, null, null) } }, LayoutParams(-2, -1, 1f)) }
        pinta()
    }
    private fun pinta() { for (i in 0 until childCount) (getChildAt(i) as TextView).apply { setTextColor(if (i == atual) Tom.ESCURO else Tom.APAGADO); isSelected = i == atual; if (icones.isNotEmpty()) compoundDrawables[0]?.setTint(currentTextColor) } }
    private fun vai(i: Int, avisa: Boolean) {
        val f = getChildAt(i); val direita = f.left > e.x; e.alvo = f.left.toFloat(); d.alvo = f.right.toFloat()
        if (animado()) { if (direita) d.v += 1500f.dp else e.v -= 1500f.dp; relogio.acorda() } else { e.x = e.alvo; d.x = d.alvo; invalidate() }
        val mudou = i != atual; atual = i; pinta(); if (mudou && avisa) { performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP); muda(i) }
    }
    override fun onLayout(m: Boolean, l: Int, t: Int, r: Int, b: Int) { super.onLayout(m, l, t, r, b); if (m) getChildAt(atual).let { e.x = it.left.toFloat(); e.alvo = e.x; d.x = it.right.toFloat(); d.alvo = d.x } }
    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) { x0 = ev.x; pega = ev.x in e.x..d.x }
        return pega && ev.actionMasked == MotionEvent.ACTION_MOVE && abs(ev.x - x0) > 8f.dp
    }
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(ev: MotionEvent): Boolean {
        val f = getChildAt(atual); val dx = ev.x - x0; val w = f.width; val l = f.left + dx; val min = paddingLeft.toFloat(); val max = (width - paddingRight - w).toFloat()
        when (ev.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                fun borr(o: Float) = o * w * .55f / (w + .55f * abs(o))
                e.x = if (l > max) max + borr(l - max) else l.coerceAtLeast(min); d.x = if (l < min) min + w - borr(min - l) else (l + w).coerceAtMost(max + w); e.v = 0f; d.v = 0f; invalidate() }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { val m = (e.x + d.x) / 2; vai((0 until childCount).minBy { abs((getChildAt(it).left + getChildAt(it).right) / 2 - m) }, true) }
        }
        return true
    }
    override fun onDraw(c: Canvas) {
        p.color = Tom.TRILHO; c.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), 14f.dp, 14f.dp, p)
        p.color = Tom.DESTAQUE; c.drawRoundRect(max(e.x, 3f.dp), paddingTop.toFloat(), min(d.x, width - 3f.dp), (height - paddingBottom).toFloat(), 10f.dp, 10f.dp, p)
    }
}

/** SquishSwitch: o botão estica com a velocidade. */
class SquishSwitch(c: Context, rotulo: String, private var ligado: Boolean, icone: Int = 0, private val muda: (Boolean) -> Unit) : LinearLayout(c) {
    private val m = Mola(if (ligado) 1f else 0f, 320f, 26f); private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val trilho = object : View(c) {
        override fun onDraw(k: Canvas) {
            val h = height.toFloat(); val i = 3f.dp; val t = h - 2 * i; val x = i + t / 2 + (width - 2 * i - t) * m.x; val s = 1 + min(.4f, abs(m.v) / 14f)
            p.color = mistura(Tom.LINHA, Tom.DESTAQUE, m.x.coerceIn(0f, 1f)); k.drawRoundRect(0f, 0f, width.toFloat(), h, h / 2, h / 2, p)
            p.color = mistura(Tom.APAGADO, Color.WHITE, m.x.coerceIn(0f, 1f)); val a = t / 2 * s; val b = t / 2 / s
            k.drawRoundRect((x - a).coerceAtLeast(1f.dp), h / 2 - b, (x + a).coerceAtMost(width - 1f.dp), h / 2 + b, b, b, p)
        }
    }
    private val relogio = Relogio(trilho) { m.anda(it) }
    init {
        gravity = Gravity.CENTER_VERTICAL; isClickable = true; isFocusable = true; contentDescription = rotulo; minimumHeight = 48.dp; estado()
        if (icone != 0) addView(ImageView(c).apply { setImageResource(icone); importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }, LayoutParams(20.dp, 20.dp).apply { marginEnd = 7.dp })
        else addView(TextView(c).apply { text = rotulo; textSize = 14f; setTextColor(Tom.TINTA); setPadding(0, 0, 8.dp, 0); importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }); addView(trilho, LayoutParams(44.dp, 24.dp))
        setOnClickListener { por(!ligado); performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP); muda(ligado) }
    }
    private fun estado() { stateDescription = if (ligado) "Ligado" else "Desligado" }
    fun por(x: Boolean) { ligado = x; estado(); m.alvo = if (x) 1f else 0f; if (animado() && isShown) relogio.acorda() else { m.x = m.alvo; trilho.invalidate() } }
}

/** Tecla física com BorderGlow: tem espessura, afunda ao apertar e o contorno acende em volta do dedo. */
@SuppressLint("AppCompatCustomView", "ClickableViewAccessibility")
open class Placa(c: Context, s: String, private val raio: Float = 12f.dp) : TextView(c) {
    var aceso = false; set(x) { field = x; pinta() }
    var cor = Tom.PLACA; set(x) { field = x; pinta() }
    /** Avisa quando o dedo desce e quando sobe. */
    var aoApertar: ((Boolean) -> Unit)? = null
    /** Dispara ao descer e repete enquanto segura, como num teclado. */
    var repete: (() -> Unit)? = null
    protected val p = Paint(Paint.ANTI_ALIAS_FLAG); private val borda = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2f.dp }
    private val m = Matrix(); private var brilho = 0f; private var preso = false
    private val relogio = Relogio(this) { dt -> brilho = (brilho + (if (preso) dt / .08f else -dt / .4f)).coerceIn(0f, 1f); if (preso) brilho < 1 else brilho > 0 }
    private val denovo = object : Runnable { override fun run() { repete?.invoke(); postDelayed(this, 55) } }
    init { text = s; textSize = 14f; gravity = Gravity.CENTER; isSingleLine = true; isClickable = true; isFocusable = true; setPadding(14.dp, 0, 14.dp, 4.dp); minWidth = 46.dp; minHeight = 48.dp; typeface = Typeface.create("sans-serif-medium", 0); pinta() }
    private fun face() = if (aceso) Tom.DESTAQUE else cor
    private fun pinta() { val clara = Color.luminance(face()) > .3f; setTextColor(if (clara) Tom.ESCURO else Tom.TINTA); invalidate() }
    fun icone(r: Int, lado: Int = 22, tinge: Boolean = false): Placa {
        val i = context.getDrawable(r)!!.mutate().apply { setBounds(0, 0, lado.dp, lado.dp); if (tinge) setTint(currentTextColor) }
        isSingleLine = false; maxLines = 2; textSize = 11.5f; setPadding(3.dp, 0, 3.dp, 0); compoundDrawablePadding = 3.dp; gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL; ladoIcone = lado
        if (text.isEmpty()) { compoundDrawablePadding = 0; minWidth = 0 }
        setCompoundDrawables(null, i, null, null); return this
    }
    private var ladoIcone = 0
    /** O TextView prende o ícone no topo: aqui ícone e nome ficam centralizados juntos. */
    private fun centraliza() { if (ladoIcone > 0) { val alto = ladoIcone.dp + if (text.isEmpty()) 0 else compoundDrawablePadding + lineCount * lineHeight; val y = ((height - 3.dp - alto) / 2).coerceAtLeast(0); if (y != paddingTop) post { setPadding(3.dp, y, 3.dp, 0) } } }
    override fun onLayout(m: Boolean, l: Int, t: Int, r: Int, b: Int) { super.onLayout(m, l, t, r, b); centraliza() }
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { preso = true; brilha(e); aoApertar?.invoke(true); repete?.let { it(); performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP); postDelayed(denovo, 380) } }
            MotionEvent.ACTION_MOVE -> if (preso) brilha(e)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> solta()
        }
        return super.onTouchEvent(e)
    }
    private fun brilha(e: MotionEvent) { m.setTranslate(e.x, e.y); invalidate(); relogio.acorda() }
    private fun solta() { if (!preso) return; preso = false; removeCallbacks(denovo); aoApertar?.invoke(false); invalidate(); relogio.acorda() }
    override fun onDetachedFromWindow() { solta(); super.onDetachedFromWindow() }
    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat(); val fundo = 3f.dp; val desce = if (preso) 2f.dp else 0f
        c.save()
        // Texto de uma linha centralizado rola por dentro: o desenho acompanha.
        c.translate(scrollX.toFloat(), 0f)
        p.shader = null; p.color = mistura(face(), Tom.SOMBRA, .62f); c.drawRoundRect(0f, desce, w, h, raio, raio, p)
        p.color = face(); c.drawRoundRect(0f, desce, w, h - fundo + desce, raio, raio, p)
        if (brilho > 0) { GLOW.setLocalMatrix(m); borda.shader = GLOW; borda.alpha = (brilho * 255).toInt(); c.drawRoundRect(1f.dp, 1f.dp + desce, w - 1f.dp, h - fundo + desce - 1f.dp, raio, raio, borda) }
        c.translate(-scrollX.toFloat(), desce); super.onDraw(c); c.restore()
    }
    companion object { private val GLOW = RadialGradient(0f, 0f, 80f.dp, intArrayOf(Color.WHITE, 0xB3FFFFFF.toInt(), 0x00FFFFFF), floatArrayOf(0f, .35f, 1f), Shader.TileMode.CLAMP) }
}

/** StarBorder: duas luzes percorrem o contorno do botão principal. */
class StarBorder(c: Context, s: String) : Placa(c, s, 16f.dp) {
    private var t = 0f; private val m = Matrix(); private val luz = RadialGradient(0f, 0f, 70f.dp, Tom.TINTA, alfa(Tom.TINTA, 0f), Shader.TileMode.CLAMP)
    private val anda = Relogio(this) { dt -> t = (t + dt / 3.2f) % 1f; true }
    init { cor = Tom.AMARELO; minHeight = 52.dp; setPadding(26.dp, 0, 26.dp, 4.dp) }
    override fun onVisibilityAggregated(v: Boolean) { super.onVisibilityAggregated(v); if (v && animado()) anda.acorda() }
    override fun onDraw(c: Canvas) {
        super.onDraw(c); val b = 1.5f.dp; val w = width.toFloat(); val h = height.toFloat(); val x = w * (.5f - .5f * cos(t * 2 * PI.toFloat()))
        c.save(); c.translate(scrollX.toFloat(), 0f)
        p.style = Paint.Style.STROKE; p.strokeWidth = b * 1.6f; p.color = Color.BLACK; p.shader = luz
        for ((px, py) in arrayOf(x to 0f, w - x to h)) { m.setTranslate(px, py); luz.setLocalMatrix(m); c.drawRoundRect(b, b, w - b, h - b, 16f.dp, 16f.dp, p) }
        p.style = Paint.Style.FILL; c.restore()
    }
}

/** Dock: os atalhos crescem perto do dedo. */
class Dock(c: Context) : HorizontalScrollView(c) {
    val fila = LinearLayout(c).apply { gravity = Gravity.CENTER_VERTICAL; clipChildren = false; clipToPadding = false }
    private var x = 0f; private var forca = 0f; private var dentro = false
    private val relogio = Relogio(this) { dt ->
        val k = 1 - exp(-dt / .06f); forca += ((if (dentro) 1f else 0f) - forca) * k; if (!dentro && forca < .01f) forca = 0f
        var mexe = false
        for (i in 0 until fila.childCount) { val f = fila.getChildAt(i); val d = abs(f.left + f.width / 2 - x - scrollX); val alvo = 1 + .13f * forca * suave(1 - d / 130f.dp); if (abs(alvo - f.scaleX) > .001f) mexe = true; f.scaleX = alvo; f.scaleY = alvo; f.translationY = -(alvo - 1) * 34f.dp }
        mexe || (!dentro && forca > 0)
    }
    init { isHorizontalScrollBarEnabled = false; clipToPadding = false; clipChildren = false; setPadding(10.dp, 6.dp, 10.dp, 0); addView(fila) }
    override fun dispatchTouchEvent(e: MotionEvent): Boolean { dentro = e.actionMasked != MotionEvent.ACTION_UP && e.actionMasked != MotionEvent.ACTION_CANCEL; x = e.x - paddingLeft; if (animado()) relogio.acorda(); return super.dispatchTouchEvent(e) }
}

/** ElasticSlider: passa do limite como elástico e volta. */
class ElasticSlider(c: Context, private val min: Float, private val max: Float, valor: Float, private val muda: (Float) -> Unit) : View(c) {
    private var v = (valor - min) / (max - min); private val sobra = Mola(0f, 380f, 18f); private val grosso = Mola(0f, 420f, 30f); private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val relogio = Relogio(this) { val a = sobra.anda(it); val b = grosso.anda(it); a || b }
    init { minimumHeight = 56.dp; contentDescription = "Velocidade do cursor" }
    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), 56.dp)
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val m = 22f.dp; val u = (e.x - m) / (width - 2 * m)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> { parent.requestDisallowInterceptTouchEvent(true); v = u.coerceIn(0f, 1f); val o = (u - v) * 2; sobra.x = o / (1 + abs(o)) * 16f.dp; sobra.alvo = sobra.x; sobra.v = 0f; grosso.alvo = 1f; muda(min + v * (max - min)) }
            else -> { sobra.alvo = 0f; grosso.alvo = 0f }
        }
        relogio.acorda(); invalidate(); return true
    }
    override fun onDraw(c: Canvas) {
        val m = 22f.dp; val y = height / 2f; val a = (3 + 3 * grosso.x).dp * (1 - abs(sobra.x) / 60f.dp); val e = m + min(0f, sobra.x); val d = width - m + max(0f, sobra.x)
        p.color = Tom.LINHA; c.drawRoundRect(e, y - a, d, y + a, a, a, p); p.color = Tom.DESTAQUE; val x = e + (d - e) * v; c.drawRoundRect(e, y - a, max(x, e + 2 * a), y + a, a, a, p)
        p.color = Color.WHITE; c.drawCircle(x, y, (9 + 2 * grosso.x).dp, p)
    }
}

/** AnimatedList / AnimatedContent: entrada em cascata, uma vez só. */
fun ViewGroup.entrar(passo: Long = 35) { if (!animado()) return; for (i in 0 until min(childCount, 10)) getChildAt(i).apply { alpha = 0f; translationY = 18f.dp; animate().alpha(1f).translationY(0f).setStartDelay(i * passo).setDuration(380).setInterpolator(SAIDA).start() } }

/** Painel que sobe de baixo, no lugar das janelas do sistema. */
@SuppressLint("ViewConstructor")
class Painel(private val raiz: FrameLayout, titulo: String, vararg itens: View) : FrameLayout(raiz.context) {
    private val coluna = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; setPadding(18.dp, 18.dp, 18.dp, 18.dp) }
    private val folha = ScrollView(context).apply { background = android.graphics.drawable.GradientDrawable().apply { setColor(Tom.FUNDO); cornerRadii = FloatArray(8) { if (it < 4) 24f.dp else 0f }; setStroke(1.dp, Tom.LINHA) }; isClickable = true; addView(coluna) }
    init {
        setBackgroundColor(0x99000000.toInt()); setOnClickListener { fechar() }
        coluna.addView(TextView(context).apply { text = titulo; textSize = 19f; setTextColor(Tom.TINTA); typeface = Typeface.create("sans-serif-medium", 0); setPadding(2.dp, 0, 0, 10.dp) })
        itens.forEach { coluna.addView(it, LinearLayout.LayoutParams(-1, -2).apply { topMargin = 8.dp }) }
        addView(folha, LayoutParams(min(if (raiz.width > 0) raiz.width else -1, 560.dp), -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)); raiz.addView(this, LayoutParams(-1, -1))
        if (animado()) { alpha = 0f; folha.translationY = 260f.dp; animate().alpha(1f).setDuration(160).start(); folha.animate().translationY(0f).setDuration(360).setInterpolator(SAIDA).start(); coluna.entrar() }
    }
    fun fechar() { context.getSystemService(android.view.inputmethod.InputMethodManager::class.java).hideSoftInputFromWindow(windowToken, 0); isClickable = false; animate().alpha(0f).setDuration(140).withEndAction { raiz.removeView(this) }.start() }
}

/** Rodinha do mouse: cilindro com ranhuras, um estalo por passo e embalo ao soltar. Toque = botão do meio. */
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
class Roda(c: Context, private val gira: (Int) -> Unit, private val meio: () -> Unit) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG); private var pos = 0f; private var resto = 0f; private var vel = 0f; private var y0 = 0f; private var andou = 0f; private var t0 = 0L; private var preso = false
    private val relogio = Relogio(this) { dt -> if (preso) false else { rola(vel * dt); vel *= exp(-dt * 3.2f); abs(vel) > 60f.dp } }
    init { contentDescription = "Rodinha do mouse"; isClickable = true }
    private fun rola(d: Float) { pos += d; resto += d; val passo = 17f.dp; while (abs(resto) >= passo) { val s = if (resto > 0) 1 else -1; gira(s); resto -= s * passo; if (preso || abs(vel) < 900f.dp) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) }; invalidate() }
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { preso = true; y0 = e.y; andou = 0f; vel = 0f; t0 = e.eventTime; invalidate() }
            MotionEvent.ACTION_MOVE -> { val d = e.y - y0; val dt = (e.eventTime - t0).coerceAtLeast(1) / 1000f; y0 = e.y; t0 = e.eventTime; andou += abs(d); vel = vel * .6f + d / dt * .4f; if (andou > 5f.dp) rola(d) }
            MotionEvent.ACTION_UP -> { preso = false; if (andou < 5f.dp) { performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP); meio() } else if (e.eventTime - t0 < 60 && abs(vel) > 250f.dp && animado()) relogio.acorda(); invalidate() }
            MotionEvent.ACTION_CANCEL -> { preso = false; invalidate() }
        }
        return true
    }
    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat(); val x = 5f.dp; val r = 13f.dp; val R = h / 2 - 8f.dp
        p.color = Tom.SOMBRA; c.drawRoundRect(x - 3f.dp, 2f.dp, w - x + 3f.dp, h - 2f.dp, r + 3f.dp, r + 3f.dp, p)
        p.color = if (preso) mistura(Tom.PLACA, Tom.TINTA, .12f) else Tom.PLACA; c.drawRoundRect(x, 5f.dp, w - x, h - 5f.dp, r, r, p)
        // Ranhuras de um cilindro: apertadas nas pontas, largas no meio.
        val passo = 17f.dp / R; var a = -1.45f + ((pos / R) % passo + passo) % passo
        p.strokeCap = Paint.Cap.ROUND
        while (a < 1.45f) { val f = cos(a); p.strokeWidth = (1 + 2.4f * f).dp; p.color = mistura(Tom.PLACA, Tom.SOMBRA, f); val y = h / 2 + R * sin(a); c.drawLine(x + 8f.dp, y, w - x - 8f.dp, y, p); a += passo }
    }
}

/** Direcional: a posição do dedo escolhe a seta, deslizar troca e segurar repete. */
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
class Setas(c: Context, private val vai: (Int) -> Unit) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG); private val traco = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2.4f.dp; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val ponta = Path().apply { moveTo(-5f.dp, 3f.dp); lineTo(0f, -2.5f.dp); lineTo(5f.dp, 3f.dp) }
    private var dir = -1
    private val denovo = object : Runnable { override fun run() { if (dir >= 0) { vai(dir); postDelayed(this, 70) } } }
    init { contentDescription = "Setas"; isClickable = true }
    /** 0 esquerda, 1 cima, 2 direita, 3 baixo: a ordem das teclas do teclado. */
    private fun qual(x: Float, y: Float): Int { val a = (x - width / 2f) / width; val b = (y - height / 2f) / height * .8f; return if (abs(a) > abs(b)) (if (a < 0) 0 else 2) else if (b < 0) 1 else 3 }
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> { val q = qual(e.x, e.y); if (q != dir) { dir = q; removeCallbacks(denovo); vai(q); performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP); postDelayed(denovo, 380); invalidate() } }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { dir = -1; removeCallbacks(denovo); invalidate() }
        }
        return true
    }
    override fun onDetachedFromWindow() { dir = -1; removeCallbacks(denovo); super.onDetachedFromWindow() }
    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat(); val r = 12f.dp; val d = if (dir >= 0) 2f.dp else 0f
        p.color = mistura(Tom.PLACA, Tom.SOMBRA, .62f); c.drawRoundRect(0f, d, w, h, r, r, p); p.color = Tom.PLACA; c.drawRoundRect(0f, d, w, h - 3f.dp + d, r, r, p)
        val y = (h - 3f.dp) / 2 + d
        for (k in 0..3) {
            c.save(); when (k) { 0 -> { c.translate(17f.dp, y); c.rotate(-90f) } 1 -> c.translate(w / 2, y - 12f.dp); 2 -> { c.translate(w - 17f.dp, y); c.rotate(90f) } else -> { c.translate(w / 2, y + 12f.dp); c.rotate(180f) } }
            traco.color = if (k == dir) Tom.AMARELO else Tom.TINTA; c.drawPath(ponta, traco); c.restore()
        }
    }
}
/** Grade de ícones em quatro colunas. */
fun grade(c: Context, itens: List<View>) = LinearLayout(c).apply {
    orientation = LinearLayout.VERTICAL
    itens.chunked(4).forEach { l -> addView(LinearLayout(c).apply { isBaselineAligned = false; l.forEach { addView(it, LinearLayout.LayoutParams(0, 70.dp, 1f).apply { marginEnd = 6.dp }) }; repeat(4 - l.size) { addView(View(c), LinearLayout.LayoutParams(0, 1, 1f).apply { marginEnd = 6.dp }) } }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = 6.dp }) }
}

/** Radar: anéis e varredura enquanto procura. Só gira visível. */
class Radar(c: Context) : View(c) {
    private val linha = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1f.dp; color = alfa(Tom.DESTAQUE, .28f) }
    private val feixe = Paint(Paint.ANTI_ALIAS_FLAG); private var giro = 0f
    private val relogio = Relogio(this) { dt -> giro = (giro + dt * 200) % 360; true }
    override fun onVisibilityAggregated(v: Boolean) { super.onVisibilityAggregated(v); if (v && animado()) relogio.acorda() }
    override fun onSizeChanged(w: Int, h: Int, a: Int, b: Int) { feixe.shader = SweepGradient(w / 2f, h / 2f, intArrayOf(alfa(Tom.DESTAQUE, 0f), alfa(Tom.DESTAQUE, 0f), alfa(Tom.DESTAQUE, .55f)), floatArrayOf(0f, .7f, 1f)) }
    override fun onDraw(c: Canvas) {
        val x = width / 2f; val y = height / 2f; val r = min(x, y) - 1f.dp
        for (k in 1..3) c.drawCircle(x, y, r * k / 3, linha)
        c.drawLine(x - r, y, x + r, y, linha); c.drawLine(x, y - r, x, y + r, linha)
        c.save(); c.rotate(giro, x, y); c.drawCircle(x, y, r, feixe); c.restore()
    }
}
