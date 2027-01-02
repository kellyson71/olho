package br.kr.olho

import android.media.*
import android.os.Handler
import android.os.HandlerThread
import android.view.Surface
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.atomic.AtomicBoolean

class Reprodutor(private val hd: Boolean, private val superficie: ()->Surface?,
                 private val exibido: ()->Unit) : AutoCloseable {
    private val tarefa=HandlerThread("Vídeo").apply { start() }
    private val fila=Handler(tarefa.looper)
    private val quadros=ArrayBlockingQueue<Quadro>(18)
    private val livres=ArrayDeque<Int>()
    private var codec: MediaCodec?=null
    private var saida: Int?=null
    private var referencia: Int?=null
    private val agendado=AtomicBoolean()
    /** Fila cheia ou perdida: espera a próxima imagem completa. */
    private var aguarda=false
    @Volatile var falhou=false
        private set

    private fun proteger(acao: ()->Unit) {
        if (!falhou) try { acao() } catch (_: Exception) { falhou=true }
    }

    private val mostrar=Runnable {
        proteger {
            saida?.let { codec!!.releaseOutputBuffer(it,true) }
            saida=null
        }
    }
    private val eventos=object : MediaCodec.Callback() {
        override fun onInputBufferAvailable(c: MediaCodec, i: Int) {
            livres.addLast(i)
            proteger { alimentar() }
        }
        override fun onOutputBufferAvailable(c: MediaCodec,i: Int,info: MediaCodec.BufferInfo) {
            proteger {
                val anterior=saida
                if (anterior!=null) c.releaseOutputBuffer(anterior,false)
                else fila.post(mostrar)
                saida=i
            }
        }
        override fun onError(c: MediaCodec,e: MediaCodec.CodecException) { falhou=true }
        override fun onOutputFormatChanged(c: MediaCodec,f: MediaFormat) {}
    }

    private fun iniciar(s: Surface) {
        val formato=MediaFormat.createVideoFormat("video/hevc",if (hd) 1920 else 640,if (hd) 2160 else 720)
        formato.setInteger(MediaFormat.KEY_PRIORITY,0)
        formato.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE,if (hd) 2097152 else 524288)
        val c=MediaCodec.createDecoderByType("video/hevc")
        codec=c
        val recursos=c.codecInfo.getCapabilitiesForType("video/hevc")
        if (recursos.isFeatureSupported(MediaCodecInfo.CodecCapabilities.FEATURE_LowLatency))
            formato.setInteger(MediaFormat.KEY_LOW_LATENCY,1)
        c.setCallback(eventos,fila)
        c.configure(formato,s,null,0)
        c.setOnFrameRenderedListener({ _,_,_ -> exibido() },fila)
        c.start()
    }

    // Aproveita o tempo de SETUP e PLAY para preparar o decodificador.
    init {
        fila.post { proteger { superficie()?.takeIf { it.isValid }?.let { iniciar(it) } } }
    }

    private fun alimentar() {
        if (quadros.isEmpty()) return
        if (codec==null) iniciar(superficie()?.takeIf { it.isValid } ?: return)
        val c=codec!!
        while (livres.isNotEmpty()) {
            val q=quadros.poll() ?: return
            val i=livres.removeFirst()
            c.getInputBuffer(i)!!.apply { clear(); put(q.dados) }
            if (referencia==null) referencia=q.tempo
            val us=((q.tempo-referencia!!).toLong() and 0xffffffffL)*1000/90
            c.queueInputBuffer(i,0,q.dados.size,us,if (q.chave) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
        }
    }
    fun receber(q: Quadro) {
        if (q.chave) { quadros.clear(); aguarda=false }
        if (aguarda) return
        // Celular atrasado: pula até a próxima imagem completa, em vez de derrubar a conexão.
        if (!quadros.offer(q)) { quadros.clear(); aguarda=true; return }
        if (agendado.compareAndSet(false,true)) fila.post {
            agendado.set(false)
            proteger { alimentar() }
        }
    }
    override fun close() {
        falhou=true
        fila.post {
            runCatching { codec?.release() }
            tarefa.quit()
        }
    }
    /** Para trocar só o decodificador: a tela precisa estar livre antes de o próximo começar. */
    fun encerrar() { close(); runCatching { tarefa.join(800) } }
}

class Som : AutoCloseable {
    private val tabela=ShortArray(256) {
        val a=it xor 0x55
        val faixa=(a shr 4) and 7
        val base=((a and 15) shl 4)+8
        val valor=if (faixa==0) base else (base+256) shl (faixa-1)
        (if (a and 128==0) -valor else valor).toShort()
    }
    private var pista: AudioTrack?=null
    private var encerrado=false

    @Synchronized fun receber(dados: ByteArray, ligado: Boolean) {
        if (encerrado) return
        if (!ligado) { liberar(); return }
        val audio=pista ?: AudioTrack.Builder()
            .setAudioFormat(AudioFormat.Builder().setSampleRate(8000)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
            .setBufferSizeInBytes(maxOf(3200,AudioTrack.getMinBufferSize(8000,
                AudioFormat.CHANNEL_OUT_MONO,AudioFormat.ENCODING_PCM_16BIT)))
            .build().also { pista=it; it.play() }
        audio.write(ShortArray(dados.size) { tabela[dados[it].u()] },0,dados.size,AudioTrack.WRITE_NON_BLOCKING)
    }
    private fun liberar() { pista?.release(); pista=null }
    @Synchronized override fun close() { encerrado=true; liberar() }
}
