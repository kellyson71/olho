// Versões nativas e leves de componentes do React Bits (https://reactbits.dev), © 2026 David Haz,
// MIT + Commons Clause: ver LICENCA-REACTBITS.md. Uso dentro do app; não redistribuir os componentes à parte.
// Parte veio de controle/Bits.kt; aqui o app fica sem bibliotecas, para abrir rápido.
// Regra: com o vídeo no ar nada anima sozinho; só responde ao toque e volta a dormir.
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

/** Cor com função: amarelo confirma, vermelho cancela, DESTAQUE marca o que está ligado. */
object Tom {
    const val FUNDO = 0xFF202B2F.toInt(); const val POCO = 0xFF151D20.toInt(); const val PLACA = 0xFF33434A.toInt(); const val TRILHO = 0xFF172023.toInt()
    const val LINHA = 0xFF43555D.toInt(); const val SOMBRA = 0xFF10171A.toInt(); const val TINTA = 0xFFF3F0E7.toInt(); const val APAGADO = 0xFFA9B6B7.toInt(); const val ESCURO = 0xFF141B1E.toInt()
    const val AMARELO = 0xFFF6C433.toInt(); const val VERDE = 0xFF45CF97.toInt(); const val AMBAR = 0xFFFFA94D.toInt(); const val VERMELHO = 0xFFFF7D66.toInt()
    const val DESTAQUE = 0xFF2ED1AE.toInt()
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

/** RubberSegment: a marca estica até o destino, solta a ponta de trás e assenta. Dá para arrastar. */
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
class Segmentos(c: Context, private val itens: List<String>, atual: Int, private val icones: List<Int> = emptyList(), private val muda: (Int) -> Unit) : LinearLayout(c) {
    private var qual = atual; private val e = Mola(atual.toFloat(), 420f, 34f); private val d = Mola(atual + 1f, 420f, 34f)
    private var pegou = false; private var arrasta = false; private var x0 = 0f; private var desvio = 0f; private var cor = Tom.DESTAQUE; private var corDe = cor; private var tc = 1f
    private val p = Paint(Paint.ANTI_ALIAS_FLAG); private val r = RectF(); private val corta = Path()
    private val letra = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 13.5f * c.resources.displayMetrics.scaledDensity; typeface = Typeface.create("sans-serif-medium", 0) }
    private val figuras = icones.map { c.getDrawable(it)!!.mutate() }
    private val relogio = Relogio(this) { dt -> val a = if (arrasta) false else e.anda(dt); val b = if (arrasta) false else d.anda(dt); if (tc < 1) tc = (tc + dt * 5).coerceAtMost(1f); a || b || tc < 1 }
    init {
        setWillNotDraw(false); minimumHeight = 44.dp
        itens.forEachIndexed { i, s -> addView(View(c).apply { contentDescription = s; isClickable = true; isSelected = i == qual; setOnClickListener { vai(i) } }, LayoutParams(0, -1, 1f)) }
    }
    override fun onInterceptTouchEvent(ev: MotionEvent) = true
    private val casa get() = (width - 8f.dp) / itens.size
    private fun vai(i: Int, avisa: Boolean = true) {
        val volta = i < qual; val outro = i != qual; qual = i; e.alvo = i.toFloat(); d.alvo = i + 1f
        // A ponta da frente sai antes; a de trás vem puxada.
        if (outro) { if (volta) e.v = -9f else d.v = 9f }
        if (!animado()) { e.x = e.alvo; d.x = d.alvo }
        for (k in 0 until childCount) getChildAt(k).isSelected = k == i
        if (outro && avisa) { performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); muda(i) }
        if (Tom.DESTAQUE != cor) { corDe = cor; cor = Tom.DESTAQUE; tc = 0f }; relogio.acorda()
    }
    override fun onTouchEvent(ev: MotionEvent): Boolean {
        val x = (ev.x - 4f.dp) / casa
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> { x0 = x; pegou = x >= e.x && x <= d.x; desvio = x - e.x; arrasta = false }
            MotionEvent.ACTION_MOVE -> if (pegou && (arrasta || abs(x - x0) * casa > 8f.dp)) {
                if (!arrasta) { arrasta = true; parent.requestDisallowInterceptTouchEvent(true) }
                val max = itens.size - 1f; val l = x - desvio; val fora = if (l < 0) l else if (l > max) l - max else 0f
                val puxa = fora * .3f / (1 + abs(fora)); e.x = l.coerceIn(0f, max) + if (puxa > 0) puxa else puxa * .3f; d.x = l.coerceIn(0f, max) + 1 + if (puxa < 0) puxa else puxa * .3f
                e.v = 0f; d.v = 0f; invalidate()
            }
            MotionEvent.ACTION_UP -> { val era = arrasta; arrasta = false; vai((if (era) ((e.x + d.x) / 2) else x).toInt().coerceIn(0, itens.size - 1)) }
            MotionEvent.ACTION_CANCEL -> { arrasta = false; vai(qual) }
        }
        return true
    }
    private fun nomes(c: Canvas, tinta: Int) {
        letra.color = tinta
        for (i in itens.indices) {
            val f = figuras.getOrNull(i); val lado = if (f != null) 17.dp else 0; val vao = if (f != null) 6f.dp else 0f; val cabe = casa - lado - vao - 10f.dp
            var s = itens[i]; if (letra.measureText(s) > cabe) s = s.take(letra.breakText(s, true, cabe - letra.measureText("…"), null)) + "…"
            val w = letra.measureText(s); var x = 4f.dp + casa * i + (casa - w - lado - vao) / 2; val y = height / 2f
            f?.let { it.setTint(tinta); it.setBounds(x.toInt(), (y - lado / 2f).toInt(), x.toInt() + lado, (y + lado / 2f).toInt()); it.draw(c) }; x += lado + vao
            c.drawText(s, x, y - (letra.ascent() + letra.descent()) / 2, letra)
        }
    }
    override fun onDraw(c: Canvas) {
        val h = height.toFloat(); p.color = Tom.TRILHO; r.set(0f, 0f, width.toFloat(), h); c.drawRoundRect(r, h / 2, h / 2, p); nomes(c, Tom.APAGADO)
        val esq = 4f.dp + casa * min(e.x, d.x); val dir = 4f.dp + casa * max(e.x, d.x); val murcha = ((dir - esq) / casa - 1).coerceIn(0f, .8f) * 4f.dp
        r.set(max(esq, 1f.dp), 4f.dp + murcha, min(dir, width - 1f.dp), h - 4f.dp - murcha); p.color = mistura(corDe, cor, tc); c.drawRoundRect(r, h / 2, h / 2, p)
        corta.rewind(); corta.addRoundRect(r, h / 2, h / 2, Path.Direction.CW); c.save(); c.clipPath(corta); nomes(c, Tom.ESCURO); c.restore()
    }
}

/** SquishSwitch: a bolinha estica na corrida e incha sob o dedo. */
@SuppressLint("ViewConstructor", "AppCompatCustomView")
class Chave(c: Context, rotulo: String, ligado: Boolean, icone: Int = 0, private val muda: (Boolean) -> Unit) : CompoundButton(c) {
    private var calada = false; private val x = Mola(if (ligado) 1f else 0f, 330f, 27f); private val incha = Mola(1f, 520f, 30f)
    private val p = Paint(Paint.ANTI_ALIAS_FLAG); private val r = RectF(); private val figura = if (icone != 0) c.getDrawable(icone)!!.mutate() else null
    private val relogio = Relogio(this) { dt -> val a = x.anda(dt); val b = incha.anda(dt); a || b }
    init {
        isChecked = ligado; minHeight = 48.dp; minWidth = 60.dp; textSize = 15f; setTextColor(Tom.TINTA); isClickable = true; gravity = Gravity.CENTER_VERTICAL; contentDescription = rotulo
        setPadding(4.dp, 0, 68.dp, 0); if (icone == 0) text = rotulo
        setOnCheckedChangeListener { _, l -> x.alvo = if (l) 1f else 0f; if (animado()) relogio.acorda() else { x.x = x.alvo; invalidate() }; if (!calada) { performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); muda(l) } }
    }
    fun por(l: Boolean) { calada = true; isChecked = l; calada = false }
    override fun getAccessibilityClassName() = "android.widget.Switch"
    override fun setPressed(l: Boolean) { super.setPressed(l); @Suppress("UNNECESSARY_SAFE_CALL") incha?.let { it.alvo = if (l) 1.12f else 1f; if (animado()) relogio.acorda() } }
    override fun onDraw(c: Canvas) {
        super.onDraw(c); val w = 56f.dp; val h = 30f.dp; val l = width - w - 4f.dp; val t = (height - h) / 2; val cheio = x.x.coerceIn(0f, 1f)
        p.color = mistura(Tom.TRILHO, Tom.DESTAQUE, cheio); r.set(l, t, l + w, t + h); c.drawRoundRect(r, h / 2, h / 2, p)
        val estica = 1 + min(.4f, abs(x.v) * .045f); val raio = 11f.dp * incha.x; val cx = l + h / 2 + (w - h) * x.x; val cy = t + h / 2
        p.color = mistura(Tom.APAGADO, Tom.ESCURO, cheio); r.set(cx - raio * estica, cy - raio / estica, cx + raio * estica, cy + raio / estica); c.drawRoundRect(r, raio, raio, p)
        figura?.let { it.setTint(mistura(Tom.TRILHO, Tom.DESTAQUE, cheio)); val k = 7.dp; it.setBounds(cx.toInt() - k, cy.toInt() - k, cx.toInt() + k, cy.toInt() + k); it.draw(c) }
    }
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

/** StarBorder: duas luzes percorrem o contorno do botão principal, dão duas voltas e descansam. */
class StarBorder(c: Context, s: String) : Placa(c, s, 16f.dp) {
    private var t = 0f; private val m = Matrix(); private val luz = RadialGradient(0f, 0f, 70f.dp, Tom.TINTA, alfa(Tom.TINTA, 0f), Shader.TileMode.CLAMP)
    private val anda = Relogio(this) { dt -> t += dt / 1.8f; t < 2 }
    init { cor = Tom.AMARELO; minHeight = 52.dp; setPadding(26.dp, 0, 26.dp, 4.dp) }
    override fun onVisibilityAggregated(v: Boolean) { super.onVisibilityAggregated(v); if (v && animado()) { t = 0f; anda.acorda() } }
    override fun onDraw(c: Canvas) {
        super.onDraw(c); if (t <= 0 || t >= 2) return; val b = 1.5f.dp; val w = width.toFloat(); val h = height.toFloat(); val x = w * (.5f - .5f * cos(t * 2 * PI.toFloat()))
        c.save(); c.translate(scrollX.toFloat(), 0f)
        p.style = Paint.Style.STROKE; p.strokeWidth = b * 1.6f; p.color = Color.BLACK; p.shader = luz
        for ((px, py) in arrayOf(x to 0f, w - x to h)) { m.setTranslate(px, py); luz.setLocalMatrix(m); c.drawRoundRect(b, b, w - b, h - b, 16f.dp, 16f.dp, p) }
        p.style = Paint.Style.FILL; c.restore()
    }
}

/** PixelTransition: a imagem antiga se desfaz em blocos, do centro para fora, e o vídeo já está tocando atrás. */
class Previa(c: Context) : View(c) {
    private val colunas = 12; private val linhas = 14; private var foto: Bitmap? = null; private var t = 0f; private var some = false
    private val espera = FloatArray(colunas * linhas).also { a -> val s = java.util.Random(7); for (i in a.indices) { val x = (i % colunas + .5f) / colunas - .5f; val y = (i / colunas + .5f) / linhas - .5f; a[i] = (hypot(x, y) / .71f * .45f + s.nextFloat() * .25f) } }
    private val p = Paint(Paint.FILTER_BITMAP_FLAG); private val de = Rect(); private val para = Rect()
    private val relogio = Relogio(this) { dt -> if (some) { t += dt / .55f; if (t >= 1) fim() }; some }
    val tem get() = foto != null
    fun poe(b: Bitmap) { foto = b; invalidate() }
    fun cobre() { some = false; t = 0f; visibility = VISIBLE; invalidate() }
    fun revela() { if (visibility != VISIBLE || some) return; if (!animado() || !isShown) fim() else { some = true; t = 0f; relogio.acorda() } }
    private fun fim() { some = false; t = 0f; visibility = INVISIBLE }
    override fun onDraw(c: Canvas) {
        val b = foto; p.color = if (b == null) Tom.POCO else Color.BLACK
        if (!some) { para.set(0, 0, width, height); if (b == null) c.drawRect(para, p) else c.drawBitmap(b, null, para, p); return }
        for (i in espera.indices) {
            val k = 1 - suave((t - espera[i]) / .3f); if (k <= 0) continue
            val x = i % colunas; val y = i / colunas; val l = width * x / colunas; val a = width * (x + 1) / colunas; val s = height * y / linhas; val z = height * (y + 1) / linhas
            val mx = ((a - l) * (1 - k) / 2).toInt(); val my = ((z - s) * (1 - k) / 2).toInt(); para.set(l + mx, s + my, a - mx, z - my)
            if (b == null) c.drawRect(para, p) else { de.set(para.left * b.width / width, para.top * b.height / height, para.right * b.width / width, para.bottom * b.height / height); c.drawBitmap(b, de, para, p) }
        }
    }
}

/** Placa translúcida. BorderGlow: com [corre], uma luz dá a volta na borda enquanto o app trabalha. */
class Vidro(c: Context) : LinearLayout(c) {
    var corre = false; set(x) { field = x; if (x && animado()) relogio.acorda(); invalidate() }
    private var t = 0f; private val m = Matrix(); private var luz: SweepGradient? = null
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2f.dp }
    private val relogio = Relogio(this) { t = (t + it / 2.2f) % 1f; corre }
    init { gravity = Gravity.CENTER_VERTICAL; setWillNotDraw(false); background = android.graphics.drawable.GradientDrawable().apply { cornerRadius = 28f.dp; setColor(0xE6202B2F.toInt()); setStroke(1.dp, 0x33FFFFFF) } }
    override fun onVisibilityAggregated(v: Boolean) { super.onVisibilityAggregated(v); if (v && corre && animado()) relogio.acorda() }
    override fun onSizeChanged(w: Int, h: Int, a: Int, b: Int) { luz = SweepGradient(w / 2f, h / 2f, intArrayOf(0, 0, Tom.AMBAR, 0, 0), floatArrayOf(0f, .3f, .5f, .56f, 1f)) }
    override fun onDraw(c: Canvas) {
        if (!corre || !animado()) return
        m.setRotate(t * 360, width / 2f, height / 2f); luz?.setLocalMatrix(m); p.shader = luz; val r = min(28f.dp, height / 2f)
        c.drawRoundRect(1f.dp, 1f.dp, width - 1f.dp, height - 1f.dp, r, r, p)
    }
}

/** Magnet: a bolinha do meio é puxada para a seta apertada e volta com mola. */
class Manche(c: Context) : FrameLayout(c) {
    private val x = Mola(0f, 420f, 22f); private val y = Mola(0f, 420f, 22f); private val aceso = Mola(0f, 300f, 34f); private var lado = 0f
    private val p = Paint(Paint.ANTI_ALIAS_FLAG); private val r = RectF()
    private val relogio = Relogio(this) { dt -> val a = x.anda(dt); val b = y.anda(dt); val d = aceso.anda(dt); a || b || d }
    init { setWillNotDraw(false) }
    /** 0, 0 solta. y: 1 é para cima. */
    fun puxa(dx: Int, dy: Int) {
        x.alvo = dx.toFloat(); y.alvo = -dy.toFloat(); aceso.alvo = if (dx == 0 && dy == 0) 0f else 1f
        if (dx != 0 || dy != 0) lado = Math.toDegrees(atan2(-dy.toDouble(), dx.toDouble())).toFloat()
        if (animado()) relogio.acorda() else { x.x = x.alvo; y.x = y.alvo; aceso.x = aceso.alvo; invalidate() }
    }
    /** A câmera recusou: a bolinha treme. */
    fun nega() { puxa(0, 0); if (animado()) { x.v = 26f; relogio.acorda() } }
    override fun onDraw(c: Canvas) {
        val m = width / 2f; val a = aceso.x.coerceIn(0f, 1f); p.style = Paint.Style.FILL; p.color = 0xB3202B2F.toInt(); c.drawCircle(m, m, m - 1f.dp, p)
        r.set(2f.dp, 2f.dp, width - 2f.dp, height - 2f.dp); if (a > 0) { p.color = alfa(Tom.DESTAQUE, .30f * a); c.drawArc(r, lado - 45, 90f, true, p) }
        p.style = Paint.Style.STROKE; p.strokeWidth = 1f.dp; p.color = 0x33FFFFFF; c.drawCircle(m, m, m - 1f.dp, p); p.style = Paint.Style.FILL
        p.color = mistura(Tom.PLACA, Tom.DESTAQUE, a); c.drawCircle(m + x.x * 11f.dp, m + y.x * 11f.dp, 13f.dp, p)
    }
}

/** Camada só das faíscas do toque (ClickSpark). */
class Faiscas(c: Context) : View(c) { private val f = ClickSpark(this); fun solta(x: Float, y: Float) = f.solta(x, y); override fun onDraw(c: Canvas) = f.desenha(c) }

/** AnimatedContent: entra e sai deslizando. O estado final vale mesmo se outra chamada interromper. */
fun aparece(v: View, sim: Boolean, dy: Float) {
    if (sim == (v.tag == true) && v.visibility == (if (sim) View.VISIBLE else View.GONE)) return
    v.tag = sim; v.animate().cancel()
    if (!animado()) { v.alpha = 1f; v.translationY = 0f; v.scaleX = 1f; v.scaleY = 1f; v.visibility = if (sim) View.VISIBLE else View.GONE; return }
    if (sim && v.visibility != View.VISIBLE) { v.alpha = 0f; v.translationY = dy; v.scaleX = .9f; v.scaleY = .9f; v.visibility = View.VISIBLE }
    val k = if (sim) 1f else .9f
    v.animate().alpha(if (sim) 1f else 0f).translationY(if (sim) 0f else dy).scaleX(k).scaleY(k).setDuration(if (sim) 340 else 200).setInterpolator(SAIDA).withLayer().withEndAction { if (v.tag == false) v.visibility = View.GONE }.start()
}

/** AnimatedList: os itens da folha entram em sequência. */
fun entra(g: ViewGroup) {
    if (!animado()) return
    for (i in 0 until g.childCount) { val v = g.getChildAt(i); v.alpha = 0f; v.translationY = 22f.dp; v.animate().alpha(1f).translationY(0f).setStartDelay(60 + i * 32L).setDuration(300).setInterpolator(SAIDA).start() }
}

/** Folha que sobe de baixo. Tocar fora ou voltar fecha. */
@SuppressLint("ViewConstructor")
class Folha(private val raiz: FrameLayout, titulo: String, itens: List<View>, private val fechou: () -> Unit) : FrameLayout(raiz.context) {
    private val coluna = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; setPadding(20.dp, 12.dp, 20.dp, 20.dp) }
    private val rola = ScrollView(context).apply {
        isClickable = true; isVerticalScrollBarEnabled = false; addView(coluna)
        background = android.graphics.drawable.GradientDrawable().apply { val r = 28f.dp; cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f); setColor(Tom.FUNDO) }
    }
    private var saindo = false
    init {
        setBackgroundColor(0x99000000.toInt()); setOnClickListener { fecha() }
        coluna.addView(View(context).apply { background = android.graphics.drawable.GradientDrawable().apply { cornerRadius = 2f.dp; setColor(Tom.LINHA) } }, LinearLayout.LayoutParams(36.dp, 4.dp).apply { gravity = Gravity.CENTER_HORIZONTAL; bottomMargin = 16.dp })
        coluna.addView(TextView(context).apply { text = titulo; textSize = 21f; setTextColor(Tom.TINTA); typeface = Typeface.create("sans-serif-medium", 0) })
        itens.forEach { coluna.addView(it, LinearLayout.LayoutParams(-1, -2).apply { topMargin = 12.dp }) }
        setOnApplyWindowInsetsListener { _, i -> val b = i.getInsets(WindowInsets.Type.ime() or WindowInsets.Type.systemBars()); setPadding(0, b.top, 0, 0); coluna.setPadding(20.dp, 12.dp, 20.dp, 20.dp + b.bottom); i }
        val w = min(raiz.width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels, 460.dp)
        addView(rola, LayoutParams(w, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)); raiz.addView(this, LayoutParams(-1, -1)); requestApplyInsets()
        if (animado()) { alpha = 0f; animate().alpha(1f).setDuration(180).start(); rola.translationY = 260f.dp; rola.animate().translationY(0f).setDuration(380).setInterpolator(SAIDA).start(); entra(coluna) }
    }
    fun fecha() {
        if (saindo) return; saindo = true; fechou()
        context.getSystemService(android.view.inputmethod.InputMethodManager::class.java)?.hideSoftInputFromWindow(windowToken, 0)
        if (!animado()) { raiz.removeView(this); return }
        rola.animate().translationY(rola.height.toFloat()).setDuration(220).setInterpolator(SAIDA).start(); animate().alpha(0f).setDuration(220).withEndAction { raiz.removeView(this) }.start()
    }
}
