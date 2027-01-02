package br.kr.olho

import java.io.Closeable
import java.net.*
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

fun agora() = System.nanoTime()/1_000_000

private class Par : Closeable {
    val dados: DatagramSocket
    val controle: DatagramSocket
    init {
        var a: DatagramSocket
        var b: DatagramSocket
        var tentativas=0
        while (true) {
            a=DatagramSocket()
            if (a.localPort%2==0) {
                try { b=DatagramSocket(a.localPort+1); break }
                catch (_: SocketException) {}
            }
            a.close()
            if (++tentativas==64) throw SocketException()
        }
        dados=a
        controle=b
        dados.receiveBufferSize=2_000_000
        dados.soTimeout=25
    }

    fun preparar(c: Controle, faixa: Faixa) {
        val portas=c.preparar(faixa,dados.localPort)
        val endereco=c.socket.inetAddress
        dados.connect(endereco,portas.first)
        controle.connect(endereco,portas.last)
    }
    fun abrirNat() {
        for (s in listOf(dados,controle)) runCatching { s.send(DatagramPacket(byteArrayOf(0),1)) }
    }
    @Volatile var ultimo=agora()
        private set
    @Volatile private var fonte=0
    @Volatile private var maior=-1
    private var voltas=0
    private val meu=java.util.Random().nextInt()

    /** Relatório de recepção (RTCP): é como um cliente comum diz à câmera que continua assistindo. */
    fun relatar() {
        if (maior<0) return
        val nome="olho".toByteArray()
        val b=java.nio.ByteBuffer.allocate(48)
        b.putInt(0x81C90007.toInt()).putInt(meu).putInt(fonte).putInt(0).putInt((voltas shl 16) or maior).putInt(0).putInt(0).putInt(0)
        b.putInt(0x81CA0003.toInt()).putInt(meu).put(1).put(nome.size.toByte()).put(nome).putShort(0)
        runCatching { controle.send(DatagramPacket(b.array(),b.position())) }
    }
    private fun anotar(b: ByteArray) {
        ultimo=agora()
        fonte=java.nio.ByteBuffer.wrap(b).getInt(8)
        val n=b[2].u()*256+b[3].u()
        if (maior<0 || ((n-maior) and 65535)<32768) { if (n<maior) voltas++; maior=n }
    }
    fun ler(tipo: Int, ordem: Ordem) {
        val pacote=DatagramPacket(ByteArray(65535),65535)
        while (!dados.isClosed) {
            pacote.length=pacote.data.size
            try { dados.receive(pacote) }
            catch (_: SocketTimeoutException) { ordem.liberar(agora()); continue }
            // Porta do outro lado recusou por um instante: o próximo pacote diz se acabou mesmo.
            catch (_: PortUnreachableException) { continue }
            rtp(pacote.data,pacote.length,tipo)?.let { anotar(pacote.data); ordem.receber(it,agora()) }
        }
    }
    override fun close() { dados.close(); controle.close() }
}

const val CALADA=2500L

class Fluxo(private val c: Controle, private val programa: Programa) : Closeable {
    private val pares=CopyOnWriteArrayList<Par>()
    @Volatile private var fechado=false
    private fun abrir(f: Faixa): Par {
        val par=Par()
        pares.add(par)
        if (fechado) { par.close(); throw SocketException() }
        par.preparar(c,f)
        return par
    }
    /** Termina quando [vivo] diz não ou quando a câmera fica [CALADA] ms sem mandar nada. */
    fun tocar(remoto: Boolean, vivo: ()->Boolean, som: (ByteArray)->Unit, video: (Quadro)->Unit) {
        val v=abrir(programa.video)
        val a=programa.audio?.let { abrir(it) }
        val espera=if (remoto) 115L else 40L
        pares.forEach { it.abrirNat() }
        c.socket.soTimeout=3500
        c.pedir("PLAY",extra="Range: npt=0.000-\r\n")
        pares.forEach { it.abrirNat() }
        if (a!=null) thread(isDaemon=true,name="Som") {
            runCatching { a.ler(programa.audio!!.tipo,Ordem(espera) { p,_ -> som(p.dados) }) }
        }
        val inicio=agora()
        val vigia=thread(isDaemon=true,name="Vigia") {
            try {
                var nat=inicio
                var manter=inicio
                var relato=inicio
                while (!fechado && vivo() && agora()-v.ultimo<CALADA) {
                    Thread.sleep(100)
                    if (agora()-nat>=5000) { pares.forEach { it.abrirNat() }; nat=agora() }
                    if (agora()-relato>=2000) { pares.forEach { it.relatar() }; relato=agora() }
                    if (agora()-manter>=15000) { runCatching { c.manter() }; manter=agora() }
                }
            } catch (_: Exception) {
            } finally { v.close() }
        }
        try { v.ler(programa.video.tipo,Ordem(espera,Hevc(programa.video.config,video)::receber)) }
        catch (e: SocketException) { if (!v.dados.isClosed) throw e }
        finally { vigia.interrupt(); vigia.join() }
    }
    @Synchronized override fun close() {
        if (fechado) return
        fechado=true
        pares.forEach { it.close() }
        c.close()
    }
}
