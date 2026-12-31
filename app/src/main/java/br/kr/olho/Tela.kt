package br.kr.olho

import android.app.Activity
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.net.*
import android.os.*
import android.util.AtomicFile
import android.view.*
import android.widget.*
import java.io.File
import java.net.Inet4Address
import java.util.concurrent.Executors
import kotlin.concurrent.thread
import kotlin.math.*

class Tela : Activity(), SurfaceHolder.Callback {
    private lateinit var video: SurfaceView
    private lateinit var imagem: ImageView
    private lateinit var painel: FrameLayout
    private lateinit var estado: TextoVivo
    private lateinit var orbe: SignalOrb
    private lateinit var radar: Radar
    private lateinit var selo: LinearLayout
    private lateinit var antiga: TextView
    private lateinit var controles: LinearLayout
    private lateinit var gesto: GestureDetector
    private lateinit var escala: ScaleGestureDetector
    private val arquivo by lazy { AtomicFile(File(filesDir,"previa.jpg")) }
    private val disco=Executors.newSingleThreadExecutor()
    private val principal=Handler(Looper.getMainLooper())
    private var hd=false
    @Volatile private var audivel=false
    @Volatile private var superficie: Surface?=null
    @Volatile private var geracao=0
    @Volatile private var fluxo: Fluxo?=null
    private var busca: Busca?=null
    private val trava=Any()
    private var aberta=false
    private var aoVivo=false
    private var zoom=1f
    private val conta by lazy { Conta(this) }
    private val atualiza by lazy { Atualiza(this,BuildConfig.REPO,"Olho.apk") }
    private lateinit var setas: FrameLayout
    private val motor=Executors.newSingleThreadExecutor()
    @Volatile private var ipAtual=""
    private var caixa: android.app.AlertDialog?=null
    override fun onCreate(dados: Bundle?) {
        super.onCreate(dados)
        aberta=true
        if (conta.pronta) iniciar()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        @Suppress("DEPRECATION")
        window.setDecorFitsSystemWindows(false)
        val raiz=FrameLayout(this)
        painel=FrameLayout(this)
        video=SurfaceView(this)
        video.holder.addCallback(this)
        painel.addView(video)
        imagem=ImageView(this).apply { scaleType=ImageView.ScaleType.FIT_XY; setBackgroundColor(Tom.FUNDO) }
        painel.addView(imagem)
        raiz.addView(painel,FrameLayout.LayoutParams(1,1,Gravity.CENTER))
        raiz.addOnLayoutChangeListener { _,l,t,r,b,_,_,_,_ ->
            val largura=min(r-l,(b-t)*8/9)
            val p=painel.layoutParams
            if (p.width!=largura || p.height!=largura*9/8) {
                p.width=largura
                p.height=largura*9/8
                painel.post { painel.layoutParams=p; ajustar(0f,0f) }
            }
        }
        radar=Radar(this)
        raiz.addView(radar,FrameLayout.LayoutParams(150.dp,150.dp,Gravity.CENTER))
        orbe=SignalOrb(this).apply { estado(Tom.AMBAR,true) }
        estado=TextoVivo(this).apply { textSize=14f; setTextColor(0xfff3f0e7.toInt()); typeface=Typeface.create("sans-serif-medium",0); text="Conectando…"; brilha=true }
        selo=vidro().apply { setPadding(10.dp,8.dp,16.dp,8.dp); addView(orbe,LinearLayout.LayoutParams(22.dp,22.dp).apply { marginEnd=8.dp }); addView(estado) }
        antiga=TextView(this).apply { text="Imagem antiga"; textSize=12f; setTextColor(Tom.AMBAR); setShadowLayer(6f,0f,1f,Color.BLACK); visibility=View.GONE }
        val avisos=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; gravity=Gravity.CENTER; addView(selo,LinearLayout.LayoutParams(-2,-2)); addView(antiga,LinearLayout.LayoutParams(-2,-2).apply { topMargin=6.dp }) }
        raiz.addView(avisos,FrameLayout.LayoutParams(-2,-2,Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin=38.dp })
        controles=vidro().apply {
            setPadding(18.dp,2.dp,18.dp,2.dp)
            addView(SquishSwitch(this@Tela,"HD",hd) { hd=it; reiniciar() },LinearLayout.LayoutParams(-2,48.dp).apply { marginEnd=26.dp })
            addView(SquishSwitch(this@Tela,"Som",audivel,R.drawable.ic_volume_2) { audivel=it },LinearLayout.LayoutParams(-2,48.dp))
            addView(ImageView(this@Tela).apply { setImageResource(R.drawable.ic_ajustes); contentDescription="Ajustes"; setPadding(12.dp,12.dp,0,12.dp); setOnClickListener { ajustes() } },LinearLayout.LayoutParams(40.dp,48.dp).apply { marginStart=14.dp })
        }
        raiz.addView(controles,FrameLayout.LayoutParams(-2,-2,Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin=32.dp })
        setas=direcional()
        raiz.addView(setas,FrameLayout.LayoutParams(148.dp,148.dp,Gravity.BOTTOM or Gravity.END).apply { bottomMargin=98.dp; marginEnd=18.dp })
        gestos()
        setContentView(raiz)
        // Só existe depois do conteúdo: antes disso o Android derruba o app.
        window.insetsController?.apply {
            systemBarsBehavior=WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsets.Type.systemBars())
        }
        if (!conta.pronta) { aviso("Configure a câmera"); configurar() }
        atualiza.procura { v,u -> oferecer(v,u) }
        disco.execute {
            val previa=runCatching { arquivo.openRead().use { BitmapFactory.decodeStream(it) } }.getOrNull()
            if (previa!=null) runOnUiThread {
                if (!isDestroyed && !aoVivo) {
                    imagem.setImageBitmap(previa)
                    antiga.visibility=View.VISIBLE
                    radar.visibility=View.GONE
                }
            }
        }
    }

    private fun vidro()=LinearLayout(this).apply {
        gravity=Gravity.CENTER_VERTICAL
        background=GradientDrawable().apply { cornerRadius=28.dp.toFloat(); setColor(0xe6202b2f.toInt()); setStroke(1.dp,0x33ffffff) }
    }

    /** Direcional sobre o vídeo: um toque anda um passo, segurar continua. */
    private fun direcional()=FrameLayout(this).apply {
        visibility=View.GONE
        background=GradientDrawable().apply { shape=GradientDrawable.OVAL; setColor(0xb3202b2f.toInt()); setStroke(1.dp,0x33ffffff) }
        fun seta(nome: String,giro: Float,x: Int,y: Int,onde: Int) {
            val v=ImageView(this@Tela).apply { setImageResource(R.drawable.ic_seta); rotation=giro; contentDescription=nome; setPadding(13.dp,13.dp,13.dp,13.dp) }
            var preso=false
            val andar=object : Runnable { override fun run() {
                if (!preso || !aoVivo) return
                val dono=this
                motor.execute {
                    val foi=runCatching { Mover(ipAtual,conta.usuario,conta.senha).passo(x,y) }.getOrDefault(false)
                    principal.post { if (!foi) { preso=false; Toast.makeText(this@Tela,"A câmera não aceitou o movimento",Toast.LENGTH_SHORT).show() } else if (preso) principal.postDelayed(dono,350) }
                }
            } }
            v.setOnTouchListener { b,e ->
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> { preso=true; b.alpha=.5f; b.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); principal.removeCallbacks(andar); andar.run() }
                    MotionEvent.ACTION_UP,MotionEvent.ACTION_CANCEL -> { preso=false; b.alpha=1f; principal.removeCallbacks(andar) }
                }
                true
            }
            addView(v,FrameLayout.LayoutParams(50.dp,50.dp,onde))
        }
        seta("Mover para cima",0f,0,1,Gravity.TOP or Gravity.CENTER_HORIZONTAL)
        seta("Mover para a direita",90f,1,0,Gravity.END or Gravity.CENTER_VERTICAL)
        seta("Mover para baixo",180f,0,-1,Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
        seta("Mover para a esquerda",270f,-1,0,Gravity.START or Gravity.CENTER_VERTICAL)
    }
    private fun configurar() {
        fun campo(d: String,v: String,t: Int)=EditText(this).apply { hint=d; setText(v); inputType=t; isSingleLine=true }
        val texto=android.text.InputType.TYPE_CLASS_TEXT
        val i=campo("Endereço da câmera (192.168.x.x)",conta.ip,texto or android.text.InputType.TYPE_TEXT_VARIATION_URI)
        val u=campo("Usuário",conta.usuario,texto or android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD)
        val s=campo(if (conta.senha.isEmpty()) "Senha RTSP" else "Senha (vazio mantém a atual)","",texto or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD)
        val coluna=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(22.dp,8.dp,22.dp,0); addView(i); addView(u); addView(s) }
        dialogo().setTitle("Sua câmera").setView(coluna).setNegativeButton("Cancelar",null).setPositiveButton("Conectar") { _,_ ->
            conta.guardar(u.text.toString().trim(),s.text.toString().ifEmpty { conta.senha },i.text.toString().trim())
            getSharedPreferences("rede",MODE_PRIVATE).edit().clear().apply()
            reiniciar()
        }.mostrar()
    }
    private fun dialogo()=android.app.AlertDialog.Builder(this,android.R.style.Theme_DeviceDefault_Dialog_Alert)
    private fun android.app.AlertDialog.Builder.mostrar() { if (!isFinishing) { caixa?.dismiss(); caixa=show() } }
    private fun ajustes()=dialogo().setTitle("Olho ${BuildConfig.VERSION_NAME}").setItems(arrayOf("Dados da câmera","Procurar atualização")) { _,q ->
        if (q==0) configurar() else atualiza.procura(true) { v,u -> if (v.isEmpty()) diz("Você já está na versão mais nova") else oferecer(v,u) }
    }.mostrar()
    private fun diz(s: String) { if (!isDestroyed) Toast.makeText(this,s,Toast.LENGTH_SHORT).show() }
    private fun oferecer(v: String,url: String)=dialogo().setTitle("Olho ${v.removePrefix("v")} disponível").setMessage("Os dados da câmera continuam como estão.").setNegativeButton("Depois",null).setPositiveButton("Atualizar") { _,_ -> atualiza.instala(url,::diz) }.mostrar()

    private fun ajustar(dx: Float,dy: Float) {
        painel.scaleX=zoom
        painel.scaleY=zoom
        val pai=painel.parent as View
        val x=max(0f,(painel.width*zoom-pai.width)/2)
        val y=max(0f,(painel.height*zoom-pai.height)/2)
        painel.translationX=(painel.translationX+dx).coerceIn(-x,x)
        painel.translationY=(painel.translationY+dy).coerceIn(-y,y)
    }
    private fun gestos() {
        escala=ScaleGestureDetector(this,object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(d: ScaleGestureDetector): Boolean {
                val anterior=zoom
                zoom=(zoom*d.scaleFactor).coerceIn(1f,6f)
                val fator=1-zoom/anterior
                ajustar((d.focusX-painel.x-painel.width/2)*fator,(d.focusY-painel.y-painel.height/2)*fator)
                return true
            }
        })
        gesto=GestureDetector(this,object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent)=true
            override fun onSingleTapUp(e: MotionEvent): Boolean {
                controles.visibility=if (controles.visibility==View.VISIBLE) View.GONE else View.VISIBLE
                if (aoVivo) { selo.visibility=controles.visibility; setas.visibility=controles.visibility }
                return true
            }
            override fun onScroll(a: MotionEvent?,b: MotionEvent,x: Float,y: Float): Boolean {
                if (!escala.isInProgress) ajustar(-x,-y)
                return true
            }
        })
    }
    override fun onTouchEvent(e: MotionEvent): Boolean {
        escala.onTouchEvent(e)
        gesto.onTouchEvent(e)
        return true
    }

    override fun onPause() {
        if (aoVivo) {
            principal.removeCallbacks(copiar)
            copiar.run()
        }
        super.onPause()
    }

    private val copiar=object : Runnable {
        override fun run() {
            if (!aoVivo || superficie==null) return
            val id=geracao
            val foto=Bitmap.createBitmap(480,540,Bitmap.Config.ARGB_8888)
            runCatching {
                PixelCopy.request(video,foto,{ resultado ->
                    if (resultado==PixelCopy.SUCCESS && !isDestroyed && (id==geracao || !aberta)) {
                        imagem.setImageBitmap(foto)
                        if (!aoVivo) antiga.visibility=View.VISIBLE
                        disco.execute {
                            runCatching {
                                val saida=arquivo.startWrite()
                                try {
                                    check(foto.compress(Bitmap.CompressFormat.JPEG,82,saida))
                                    arquivo.finishWrite(saida)
                                } catch (_: Exception) { arquivo.failWrite(saida) }
                            }
                        }
                    }
                },principal)
            }
            principal.postDelayed(this,10000)
        }
    }
    private fun aviso(texto: String) {
        principal.removeCallbacks(copiar)
        aoVivo=false
        setas.visibility=View.GONE
        val tentando=texto=="Conectando…"
        selo.visibility=View.VISIBLE
        estado.mostra(texto)
        estado.brilha=tentando
        orbe.estado(if (tentando) Tom.AMBAR else Tom.VERMELHO,tentando)
        radar.visibility=if (imagem.drawable==null) View.VISIBLE else View.GONE
        imagem.visibility=View.VISIBLE
        antiga.visibility=if (imagem.drawable!=null) View.VISIBLE else View.GONE
    }

    private fun iniciar() {
        val id=++geracao
        val alta=hd
        fun ativo()=id==geracao
        fun informar(texto: String)=runOnUiThread { if (ativo()) aviso(texto) }
        val descoberta=Busca(conta,::ativo)
        busca=descoberta
        thread(name="Câmera") {
            val rede=getSystemService(ConnectivityManager::class.java)!!
            val prefs=getSharedPreferences("rede",MODE_PRIVATE)
            while (ativo()) {
                var erro="Conexão interrompida"
                try {
                    val atual=rede.activeNetwork
                    val recursos=rede.getNetworkCapabilities(atual)
                    val wifi=recursos?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)==true
                    val vpn=recursos?.hasTransport(NetworkCapabilities.TRANSPORT_VPN)==true
                    // O Tailscale fica ligado também em casa: procura o endereço do Wi-Fi por baixo dele.
                    @Suppress("DEPRECATION")
                    val local=rede.allNetworks.firstOrNull { n -> rede.getNetworkCapabilities(n)?.let {
                        it.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) && !it.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
                    }==true }?.let { rede.getLinkProperties(it) }?.linkAddresses
                        ?.map { it.address }?.filterIsInstance<Inet4Address>()?.firstOrNull()
                    val ultimo=prefs.getString("ip",conta.ip)!!
                    val emCasa=local?.hostAddress?.substringBeforeLast('.')==ultimo.substringBeforeLast('.')
                    if (!wifi && !vpn) erro="Sem Wi-Fi ou rota"
                    descoberta.localizar(ultimo,alta,local) {
                        if (ativo()) prefs.edit().putString("ip",it).apply()
                    }.use { f ->
                        ipAtual=prefs.getString("ip",conta.ip)!!
                        synchronized(trava) {
                            if (!ativo()) return@thread
                            fluxo=f
                        }
                        var primeiro=true
                        val ultimoQuadro=java.util.concurrent.atomic.AtomicLong(agora())
                        Reprodutor(alta,{ superficie }) {
                            ultimoQuadro.set(agora())
                            if (primeiro) {
                                primeiro=false
                                runOnUiThread {
                                    if (ativo() && fluxo===f) {
                                        aoVivo=true
                                        imagem.visibility=View.INVISIBLE
                                        antiga.visibility=View.GONE
                                        // Daqui em diante nada anima: o processador fica todo para o vídeo.
                                        radar.visibility=View.GONE
                                        estado.brilha=false
                                        estado.mostra("Ao vivo")
                                        orbe.estado(Tom.VERDE,false)
                                        selo.visibility=controles.visibility
                                        setas.visibility=controles.visibility
                                        principal.post(copiar)
                                    }
                                }
                            }
                        }.use { player ->
                            Som().use { som ->
                                f.tocar(!emCasa,{ ativo() && !player.falhou && agora()-ultimoQuadro.get()<4000 },
                                    { som.receber(it,audivel) },player::receber)
                            }
                            erro=if (player.falhou) "Erro de vídeo" else "Sem vídeo • Reconectando…"
                        }
                    }
                } catch (_: Recusada) { erro="Senha recusada" }
                catch (_: Ausente) { if (erro!="Sem Wi-Fi ou rota") erro="Câmera não encontrada" }
                catch (_: Exception) {}
                if (ativo()) {
                    synchronized(trava) { if (ativo()) fluxo=null }
                    informar(erro)
                    Thread.sleep(if (erro=="Senha recusada") 15000 else 1000)
                    informar("Conectando…")
                }
            }
        }
    }

    private fun parar() {
        geracao++
        val anterior=synchronized(trava) { fluxo.also { fluxo=null } }
        val procurando=busca
        busca=null
        thread { procurando?.cancelar(); anterior?.close() }
        aviso("Conectando…")
    }
    private fun reiniciar() { parar(); if (aberta && conta.pronta) iniciar() }
    override fun onStart() { super.onStart(); if (!aberta) { aberta=true; if (conta.pronta) iniciar() } }
    override fun onStop() { aberta=false; parar(); super.onStop() }
    override fun onDestroy() { caixa?.dismiss(); motor.shutdownNow(); disco.shutdown(); super.onDestroy() }
    override fun surfaceCreated(h: SurfaceHolder) { superficie=h.surface }
    override fun surfaceChanged(h: SurfaceHolder,f: Int,w: Int,a: Int) { superficie=h.surface }
    override fun surfaceDestroyed(h: SurfaceHolder) {
        superficie=null
        if (aberta) reiniciar()
    }
}
