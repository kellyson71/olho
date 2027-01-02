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
    private lateinit var raiz: FrameLayout
    private lateinit var imagem: Previa
    private lateinit var faiscas: Faiscas
    private lateinit var painel: FrameLayout
    private lateinit var estado: TextoVivo
    private lateinit var orbe: SignalOrb
    private lateinit var radar: Radar
    private lateinit var selo: Vidro
    private lateinit var antiga: TextView
    private lateinit var controles: Vidro
    private var visiveis=true
    private var salto: android.animation.ValueAnimator?=null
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
    /** Há um quadro de vídeo na tela: numa queda ele fica ali, parado e avisado, até o vídeo voltar. */
    private var naTela=false
    private val acordar=java.util.concurrent.Semaphore(0)
    private val antena by lazy { getSystemService(android.net.wifi.WifiManager::class.java)!!.createWifiLock(android.net.wifi.WifiManager.WIFI_MODE_FULL_LOW_LATENCY,"olho").apply { setReferenceCounted(false) } }
    private val redes=object : ConnectivityManager.NetworkCallback() {
        // O Wi-Fi voltou: não espera a próxima tentativa.
        override fun onAvailable(n: Network) { acordar.release() }
    }
    private var zoom=1f
    private val conta by lazy { Conta(this) }
    private val atualiza by lazy { Atualiza(this,BuildConfig.REPO,"Olho.apk") }
    private lateinit var setas: Manche
    private val motor=Executors.newSingleThreadExecutor()
    @Volatile private var ipAtual=""
    private var folha: Folha?=null
    private var voltar: Any?=null
    override fun onCreate(dados: Bundle?) {
        super.onCreate(dados)
        aberta=true
        escutaRede(true)
        if (conta.pronta) iniciar()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        @Suppress("DEPRECATION")
        window.setDecorFitsSystemWindows(false)
        raiz=FrameLayout(this)
        painel=FrameLayout(this)
        video=SurfaceView(this)
        video.holder.addCallback(this)
        painel.addView(video)
        imagem=Previa(this)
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
        faiscas=Faiscas(this)
        raiz.addView(faiscas,FrameLayout.LayoutParams(-1,-1))
        radar=Radar(this).apply { tag=true }
        raiz.addView(radar,FrameLayout.LayoutParams(150.dp,150.dp,Gravity.CENTER))
        orbe=SignalOrb(this).apply { estado(Tom.AMBAR,true) }
        estado=TextoVivo(this).apply { textSize=14f; setTextColor(0xfff3f0e7.toInt()); typeface=Typeface.create("sans-serif-medium",0); text="Conectando…"; brilha=true }
        selo=Vidro(this).apply { tag=true; corre=true; setPadding(10.dp,8.dp,16.dp,8.dp); addView(orbe,LinearLayout.LayoutParams(22.dp,22.dp).apply { marginEnd=8.dp }); addView(estado) }
        antiga=TextView(this).apply { text="Imagem antiga"; textSize=12f; setTextColor(Tom.AMBAR); setShadowLayer(6f,0f,1f,Color.BLACK); visibility=View.GONE }
        val avisos=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; gravity=Gravity.CENTER; addView(selo,LinearLayout.LayoutParams(-2,-2)); addView(antiga,LinearLayout.LayoutParams(-2,-2).apply { topMargin=6.dp }) }
        raiz.addView(avisos,FrameLayout.LayoutParams(-2,-2,Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin=38.dp })
        controles=Vidro(this).apply {
            tag=true
            setPadding(8.dp,6.dp,10.dp,6.dp)
            addView(Segmentos(this@Tela,listOf("Leve","HD"),if (hd) 1 else 0) { hd=it==1; reiniciar() },LinearLayout.LayoutParams(136.dp,44.dp).apply { marginEnd=14.dp })
            addView(Chave(this@Tela,"Som",audivel,R.drawable.ic_volume_2) { audivel=it },LinearLayout.LayoutParams(68.dp,48.dp))
            addView(ImageView(this@Tela).apply { setImageResource(R.drawable.ic_ajustes); contentDescription="Ajustes"; setPadding(12.dp,12.dp,12.dp,12.dp); setOnClickListener {
                if (animado()) { rotation=0f; animate().rotation(90f).setDuration(420).setInterpolator(SAIDA).start() }
                ajustes()
            } },LinearLayout.LayoutParams(48.dp,48.dp).apply { marginStart=6.dp })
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
                    imagem.poe(previa)
                    antiga.visibility=View.VISIBLE
                    aparece(radar,false,0f)
                }
            }
        }
    }

    /** Direcional sobre o vídeo: um toque anda um passo, segurar continua. */
    private fun direcional()=Manche(this).apply {
        visibility=View.GONE
        val manche=this
        fun seta(nome: String,giro: Float,x: Int,y: Int,onde: Int) {
            val v=ImageView(this@Tela).apply { setImageResource(R.drawable.ic_seta); rotation=giro; contentDescription=nome; setPadding(13.dp,13.dp,13.dp,13.dp) }
            var preso=false
            val andar=object : Runnable { override fun run() {
                if (!preso || !aoVivo) return
                val dono=this
                motor.execute {
                    val foi=runCatching { Mover(ipAtual,conta.usuario,conta.senha).passo(x,y) }.getOrDefault(false)
                    principal.post { if (!foi) { preso=false; manche.nega(); Toast.makeText(this@Tela,"A câmera não aceitou o movimento",Toast.LENGTH_SHORT).show() } else if (preso) principal.postDelayed(dono,350) }
                }
            } }
            v.setOnTouchListener { b,e ->
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> { preso=true; manche.puxa(x,y); b.animate().scaleX(.8f).scaleY(.8f).setDuration(90).start(); b.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); principal.removeCallbacks(andar); andar.run() }
                    MotionEvent.ACTION_UP,MotionEvent.ACTION_CANCEL -> { preso=false; manche.puxa(0,0); b.animate().scaleX(1f).scaleY(1f).setDuration(260).setInterpolator(android.view.animation.OvershootInterpolator(3f)).start(); principal.removeCallbacks(andar) }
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
        fun campo(nome: String,dica: String,v: String,t: Int)=EditText(this).apply {
            hint=dica; contentDescription=nome; setText(v); isSingleLine=true; inputType=t; typeface=Typeface.DEFAULT; textSize=16f; setTextColor(Tom.TINTA); setHintTextColor(Tom.APAGADO)
            background=GradientDrawable().apply { cornerRadius=14f.dp; setColor(Tom.POCO); setStroke(1.dp,Tom.LINHA) }; setPadding(16.dp,0,16.dp,0); minimumHeight=52.dp
        }
        fun com(nome: String,e: EditText)=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; addView(nota(nome)); addView(e,LinearLayout.LayoutParams(-1,52.dp).apply { topMargin=5.dp }) }
        val texto=android.text.InputType.TYPE_CLASS_TEXT
        val i=campo("Endereço","192.168.x.x",conta.ip,texto or android.text.InputType.TYPE_TEXT_VARIATION_URI)
        val u=campo("Usuário","",conta.usuario,texto or android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD)
        val s=campo("Senha",if (conta.senha.isEmpty()) "Senha RTSP" else "Vazio mantém a atual","",texto or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD)
        abre("Sua câmera",com("Endereço",i),com("Usuário",u),com("Senha",s),StarBorder(this,"Conectar").apply { setOnClickListener {
            conta.guardar(u.text.toString().trim(),s.text.toString().ifEmpty { conta.senha },i.text.toString().trim())
            getSharedPreferences("rede",MODE_PRIVATE).edit().clear().apply()
            folha?.fecha()
            reiniciar()
        } })
    }
    private fun nota(s: String)=TextView(this).apply { text=s; textSize=13.5f; setTextColor(Tom.APAGADO) }
    private fun item(s: String,faz: () -> Unit)=Placa(this,s,16f.dp).apply { minHeight=52.dp; setOnClickListener { faz() } }
    private fun abre(titulo: String,vararg itens: View) {
        if (isFinishing) return
        folha?.fecha()
        folha=Folha(raiz,titulo,itens.toList()) { folha=null; escutaVoltar(false) }
        escutaVoltar(true)
    }
    private fun escutaVoltar(sim: Boolean) {
        if (Build.VERSION.SDK_INT<33) return
        (voltar as? android.window.OnBackInvokedCallback)?.let(onBackInvokedDispatcher::unregisterOnBackInvokedCallback)
        voltar=null
        if (sim) voltar=android.window.OnBackInvokedCallback { folha?.fecha() }.also { onBackInvokedDispatcher.registerOnBackInvokedCallback(0,it) }
    }
    @Deprecated("Só para Android 12, que não tem o aviso novo de voltar")
    override fun onBackPressed() { folha?.fecha() ?: @Suppress("DEPRECATION") super.onBackPressed() }
    private fun ajustes()=abre("Olho ${BuildConfig.VERSION_NAME}",item("Dados da câmera") { configurar() },item("Procurar atualização") {
        diz("Procurando…")
        atualiza.procura(true) { v,u -> if (v.isEmpty()) diz("Você já está na versão mais nova") else oferecer(v,u) }
    })
    private fun diz(s: String) { if (!isDestroyed) Toast.makeText(this,s,Toast.LENGTH_SHORT).show() }
    private fun oferecer(v: String,url: String)=abre("Olho ${v.removePrefix("v")} disponível",nota("Os dados da câmera continuam como estão."),
        StarBorder(this,"Atualizar").apply { setOnClickListener { folha?.fecha(); atualiza.instala(url,::diz) } },item("Depois") { folha?.fecha() })

    private fun ajustar(dx: Float,dy: Float) {
        painel.scaleX=zoom
        painel.scaleY=zoom
        val pai=painel.parent as View
        val x=max(0f,(painel.width*zoom-pai.width)/2)
        val y=max(0f,(painel.height*zoom-pai.height)/2)
        painel.translationX=(painel.translationX+dx).coerceIn(-x,x)
        painel.translationY=(painel.translationY+dy).coerceIn(-y,y)
    }
    private fun aproximar(novo: Float,x: Float,y: Float) {
        val anterior=zoom
        zoom=novo.coerceIn(1f,6f)
        val fator=1-zoom/anterior
        ajustar((x-painel.x-painel.width/2)*fator,(y-painel.y-painel.height/2)*fator)
    }
    private fun gestos() {
        escala=ScaleGestureDetector(this,object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(d: ScaleGestureDetector): Boolean {
                aproximar(zoom*d.scaleFactor,d.focusX,d.focusY)
                return true
            }
        })
        gesto=GestureDetector(this,object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent)=true
            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                faiscas.solta(e.x,e.y)
                visiveis=!visiveis
                arrumar()
                return true
            }
            override fun onDoubleTap(e: MotionEvent): Boolean {
                faiscas.solta(e.x,e.y)
                val alvo=if (zoom>1.05f) 1f else 2.5f
                if (!animado()) { aproximar(alvo,e.x,e.y); return true }
                val x=e.x; val y=e.y
                salto=android.animation.ValueAnimator.ofFloat(zoom,alvo).apply { duration=320; interpolator=SAIDA; addUpdateListener { aproximar(it.animatedValue as Float,x,y) }; start() }
                return true
            }
            override fun onScroll(a: MotionEvent?,b: MotionEvent,x: Float,y: Float): Boolean {
                if (!escala.isInProgress) ajustar(-x,-y)
                return true
            }
        })
    }
    /** O selo só some com o vídeo no ar: sem ele, o dono precisa saber o que está acontecendo. */
    private fun arrumar() {
        aparece(controles,visiveis,46f.dp)
        aparece(selo,visiveis || !aoVivo,-30f.dp)
        aparece(setas,visiveis && (aoVivo || naTela),24f.dp)
    }
    override fun onTouchEvent(e: MotionEvent): Boolean {
        // Antes do detector: ele chama onDown depois de onDoubleTap e cancelaria a própria aproximação.
        if (e.actionMasked==MotionEvent.ACTION_DOWN) salto?.cancel()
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
                        imagem.poe(foto)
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
        val tentando=texto.endsWith("…")
        selo.corre=tentando
        arrumar()
        estado.mostra(texto)
        estado.brilha=tentando
        orbe.estado(if (tentando) Tom.AMBAR else Tom.VERMELHO,tentando)
        aparece(radar,!naTela && !imagem.tem,0f)
        if (!naTela) imagem.cobre()
        antiga.text=if (naTela) "Imagem parada" else "Imagem antiga"
        antiga.visibility=if (naTela || imagem.tem) View.VISIBLE else View.GONE
    }

    private fun iniciar() {
        val id=++geracao
        val alta=hd
        fun ativo()=id==geracao
        val descoberta=Busca(conta,::ativo)
        busca=descoberta
        thread(name="Câmera") {
            val rede=getSystemService(ConnectivityManager::class.java)!!
            val prefs=getSharedPreferences("rede",MODE_PRIVATE)
            runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_DISPLAY) }
            var falhas=0
            var viu=false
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
                    // Varrer a rede leva segundos. Se a câmera estava aqui agora há pouco, insiste nela e só varre de vez em quando.
                    descoberta.localizar(ultimo,alta,local,if (viu) falhas%6==5 else falhas%2==0) {
                        if (ativo()) prefs.edit().putString("ip",it).apply()
                    }.use { f ->
                        ipAtual=prefs.getString("ip",conta.ip)!!
                        synchronized(trava) {
                            if (!ativo()) return@thread
                            fluxo=f
                        }
                        var primeiro=true
                        val ultimoQuadro=java.util.concurrent.atomic.AtomicLong(agora())
                        fun novo()=Reprodutor(alta,{ superficie }) {
                            ultimoQuadro.set(agora())
                            falhas=0
                            viu=true
                            if (primeiro) {
                                primeiro=false
                                runOnUiThread {
                                    if (ativo() && fluxo===f) {
                                        aoVivo=true
                                        naTela=true
                                        imagem.revela()
                                        antiga.visibility=View.GONE
                                        // Meio segundo para revelar o vídeo; depois nada anima sozinho e o processador fica para ele.
                                        aparece(radar,false,0f)
                                        estado.brilha=false
                                        estado.mostra("Ao vivo")
                                        orbe.estado(Tom.VERDE,false)
                                        selo.corre=false
                                        arrumar()
                                        // Depois da transição, para a foto nova não entrar no meio dela.
                                        principal.postDelayed(copiar,1200)
                                    }
                                }
                            }
                        }
                        var player=novo()
                        var trocas=0
                        try {
                            Som().use { som ->
                                f.tocar(!emCasa,{ ativo() && trocas<4 && agora()-ultimoQuadro.get()<6000 },
                                    { som.receber(it,audivel) }) { q ->
                                    // Erro no decodificador não é queda: troca só ele, na próxima imagem completa.
                                    if (player.falhou && q.chave && ativo()) { player.encerrar(); trocas++; player=novo() }
                                    player.receber(q)
                                }
                            }
                            erro=if (player.falhou) "Erro de vídeo" else "Sem vídeo"
                        } finally { player.encerrar() }
                    }
                } catch (_: Recusada) { erro="Senha recusada" }
                catch (_: Ausente) { if (erro!="Sem Wi-Fi ou rota") erro="Câmera não encontrada" }
                catch (_: Exception) {}
                if (ativo()) {
                    synchronized(trava) { if (ativo()) fluxo=null }
                    val recusada=erro=="Senha recusada"
                    // As primeiras tentativas são imediatas e discretas; o motivo só aparece se não voltar logo.
                    runOnUiThread { if (ativo()) aviso(if (recusada || falhas>=3) erro else if (naTela) "Reconectando…" else "Conectando…") }
                    val pausa=if (recusada) 15000L else longArrayOf(0,300,800,1500)[min(falhas,3)]
                    falhas++
                    acordar.drainPermits()
                    if (acordar.tryAcquire(pausa,java.util.concurrent.TimeUnit.MILLISECONDS)) Thread.sleep(200)
                }
            }
        }
    }

    private fun escutaRede(sim: Boolean) {
        val r=getSystemService(ConnectivityManager::class.java)!!
        runCatching {
            if (sim) { antena.acquire(); r.registerNetworkCallback(NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build(),redes) }
            else { antena.release(); r.unregisterNetworkCallback(redes) }
        }
    }

    private fun parar() {
        geracao++
        val anterior=synchronized(trava) { fluxo.also { fluxo=null } }
        val procurando=busca
        busca=null
        thread { procurando?.cancelar(); anterior?.close() }
        aviso(if (naTela) "Reconectando…" else "Conectando…")
    }
    private fun reiniciar() { parar(); if (aberta && conta.pronta) iniciar() }
    override fun onStart() { super.onStart(); if (!aberta) { aberta=true; escutaRede(true); if (conta.pronta) iniciar() } }
    override fun onStop() { aberta=false; naTela=false; escutaRede(false); parar(); super.onStop() }
    override fun onDestroy() { salto?.cancel(); motor.shutdownNow(); disco.shutdown(); super.onDestroy() }
    override fun surfaceCreated(h: SurfaceHolder) { superficie=h.surface }
    override fun surfaceChanged(h: SurfaceHolder,f: Int,w: Int,a: Int) { superficie=h.surface }
    override fun surfaceDestroyed(h: SurfaceHolder) {
        superficie=null
        naTela=false
        if (aberta) reiniciar()
    }
}
