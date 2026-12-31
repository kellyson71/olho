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
    fun ler(tipo: Int, ordem: Ordem) {
        val pacote=DatagramPacket(ByteArray(65535),65535)
        while (!dados.isClosed) {
            pacote.length=pacote.data.size
            try { dados.receive(pacote) }
            catch (_: SocketTimeoutException) { ordem.liberar(agora()); continue }
            rtp(pacote.data,pacote.length,tipo)?.let { ordem.receber(it,agora()) }
        }
    }
    override fun close() { dados.close(); controle.close() }
}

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
                while (!fechado && vivo()) {
                    Thread.sleep(100)
                    if (agora()-nat>=5000) { pares.forEach { it.abrirNat() }; nat=agora() }
                    if (agora()-manter>=20000) { c.pedir("OPTIONS"); manter=agora() }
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
