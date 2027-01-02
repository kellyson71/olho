package br.kr.olho

import java.io.*
import java.net.*
import java.security.MessageDigest
import java.util.Base64
import java.util.UUID

class Recusada : IOException()
class Ausente : IOException()

data class Resposta(val codigo: Int, val campos: Map<String,String>, val corpo: String) {
    operator fun get(nome: String) = campos[nome.lowercase()].orEmpty()
}

fun lerResposta(entrada: InputStream): Resposta {
    var limite = 16384
    fun linha() = buildString {
        while (true) {
            require(--limite >= 0)
            when (val b = entrada.read()) {
                -1 -> throw EOFException()
                10 -> break
                13 -> Unit
                else -> append(b.toChar())
            }
        }
    }
    val inicio = linha().split(' ')
    require(inicio.first() == "RTSP/1.0")
    val campos = mutableMapOf<String,String>()
    while (true) {
        val l = linha()
        if (l.isEmpty()) break
        val nome = l.substringBefore(':').lowercase()
        val valor = l.substringAfter(':').trim()
        if (nome != "www-authenticate" || campos[nome]?.startsWith("Digest",true) != true)
            campos[nome] = valor
    }
    val tamanho = campos["content-length"]?.toInt() ?: 0
    require(tamanho in 0..65536)
    val dados = ByteArray(tamanho)
    DataInputStream(entrada).readFully(dados)
    return Resposta(inicio[1].toInt(), campos, dados.decodeToString())
}

private fun parametros(texto: String) =
    Regex("""([\w-]+)\s*=\s*(?:"([^"]*)"|([^,;\s]+))""").findAll(texto)
        .associate { it.groupValues[1].lowercase() to (it.groupValues[2]+it.groupValues[3]) }

class Acesso(val nome: String, val segredo: String) {
    fun cabecalho(desafio: String, metodo: String, destino: String, contador: Int,
                  aleatorio: String = UUID.randomUUID().toString().replace("-","")): String {
        if (desafio.startsWith("Basic ",true))
            return "Basic " + Base64.getEncoder().encodeToString("$nome:$segredo".toByteArray())
        require(desafio.startsWith("Digest ",true))
        val p = parametros(desafio)
        val reino = p.getValue("realm")
        val nonce = p.getValue("nonce")
        val algoritmo = p["algorithm"]?.uppercase() ?: "MD5"
        require(algoritmo in listOf("MD5","SHA-256"))
        fun hash(valor: String) = MessageDigest.getInstance(algoritmo).digest(valor.toByteArray())
            .joinToString("") { (it.toInt() and 255).toString(16).padStart(2,'0') }
        val nc = contador.toString(16).padStart(8,'0')
        val qop = p["qop"] != null
        if (qop) require(p.getValue("qop").split(',').any { it.trim()=="auth" })
        val meio = if (qop) "$nonce:$nc:$aleatorio:auth" else nonce
        val resposta = hash(hash("$nome:$reino:$segredo")+":"+meio+":"+hash("$metodo:$destino"))
        return """Digest username="$nome", realm="$reino", nonce="$nonce", uri="$destino", response="$resposta"""" +
            (if (qop) """, qop=auth, nc=$nc, cnonce="$aleatorio"""" else "") +
            (p["opaque"]?.let { """, opaque="$it"""" } ?: "") +
            (if ("algorithm" in p) ", algorithm=$algoritmo" else "")
    }
}

data class Faixa(val controle: String, val tipo: Int, val config: List<ByteArray>)
data class Programa(val video: Faixa, val audio: Faixa?)

fun analisarSdp(sdp: String): Programa {
    var video: Faixa? = null
    var audio: Faixa? = null
    for (bloco in sdp.replace("\r","").split(Regex("(?m)^m=")).drop(1)) {
        val linhas = bloco.lines().map { it.trim() }
        val m = linhas.first().split(Regex("\\s+"))
        val controle = linhas.find { it.startsWith("a=control:") }?.substringAfter(':') ?: continue
        for (tipo in m.drop(3)) {
            val formato = linhas.find { it.startsWith("a=rtpmap:$tipo ") }?.substringAfter(' ')?.uppercase()
            if (m.first()=="audio" && (tipo=="8" || formato?.startsWith("PCMA/8000")==true))
                audio = Faixa(controle,tipo.toInt(),emptyList())
            if (m.first()=="video" && formato?.startsWith("H265/")==true) {
                val p = parametros(linhas.find { it.startsWith("a=fmtp:$tipo ") }.orEmpty())
                require((p["sprop-max-don-diff"]?.toInt() ?: 0)==0)
                val config = listOf("vps","sps","pps").mapNotNull { p["sprop-$it"] }
                    .flatMap { it.split(',') }.map { Base64.getDecoder().decode(it) }
                video = Faixa(controle,tipo.toInt(),config)
            }
        }
    }
    return Programa(requireNotNull(video),audio)
}

class Controle(val ip: String, hd: Boolean, private val acesso: Acesso, private val novo: Boolean, private val espera: Int = 700, private val porta: Int = 554,
               private val leitura: Int = espera) : Closeable {
    val socket = Socket()
    private val raiz = "rtsp://$ip:$porta/" + if (hd) "onvif1" else "onvif2"
    private var base = raiz
    private val entrada by lazy { socket.getInputStream().buffered() }
    private var sequencia = 0
    private var desafio = ""
    private var contador = 0
    private var sessao = ""
    private val aleatorio by lazy { UUID.randomUUID().toString().replace("-","") }

    private fun enviar(metodo: String, destino: String, extra: String) {
        require('\r' !in destino && '\n' !in destino)
        val pedido = buildString {
            append("$metodo $destino RTSP/1.0\r\nCSeq: ${++sequencia}\r\n")
            if (desafio.isNotEmpty())
                append("Authorization: ${acesso.cabecalho(desafio,metodo,destino,++contador,aleatorio)}\r\n")
            if (sessao.isNotEmpty()) append("Session: $sessao\r\n")
            append(extra).append("\r\n")
        }
        socket.getOutputStream().write(pedido.toByteArray())
    }

    fun pedir(metodo: String, destino: String = raiz, extra: String = ""): Resposta {
        enviar(metodo,destino,extra)
        val r = lerResposta(entrada)
        require(r["cseq"].toInt()==sequencia)
        if (r.codigo==401) {
            if (desafio.isNotEmpty()) throw Recusada()
            desafio = r["www-authenticate"]
            require(metodo=="DESCRIBE" && desafio.isNotEmpty())
            require(desafio.startsWith("Digest ",true) && parametros(desafio)["realm"]=="HIipCamera")
            return pedir(metodo,destino,extra)
        }
        if (r.codigo==403) throw Recusada()
        require(r.codigo in 200..299)
        return r
    }

    fun abrir(): Programa {
        socket.tcpNoDelay = true
        socket.soTimeout = leitura
        socket.connect(InetSocketAddress(ip,porta),espera)
        if (novo) require("USER_CMD_SET" in pedir("OPTIONS")["public"].split(',').map { it.trim() })
        val r = pedir("DESCRIBE",extra="Accept: application/sdp\r\n")
        require(!novo || desafio.isNotEmpty())
        base = r["content-base"].ifEmpty { raiz }
        return analisarSdp(r.corpo)
    }

    fun preparar(f: Faixa, porta: Int): IntRange {
        val destino = when {
            f.controle.startsWith("rtsp://") -> f.controle
            f.controle.startsWith("/") -> "rtsp://$ip:${this.porta}"+f.controle
            else -> base.trimEnd('/')+"/"+f.controle
        }
        val r = pedir("SETUP",destino,"Transport: RTP/AVP;unicast;client_port=$porta-${porta+1}\r\n")
        sessao = r["session"].substringBefore(';').ifEmpty { sessao }
        require(sessao.isNotEmpty())
        val portas = parametros(r["transport"]).getValue("server_port").split('-').map { it.toInt() }
        return portas.first()..(portas.getOrNull(1) ?: portas.first()+1)
    }

    /** Mantém a sessão sem esperar resposta: um atraso aqui não pode derrubar um vídeo que está chegando. */
    fun manter() {
        while (entrada.available()>0) entrada.skip(entrada.available().toLong())
        enviar("OPTIONS",raiz,"")
    }

    override fun close() {
        if (sessao.isNotEmpty()) runCatching { enviar("TEARDOWN",raiz,"") }
        socket.close()
    }
}
