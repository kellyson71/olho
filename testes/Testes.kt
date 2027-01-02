package br.kr.olho

import java.io.File
import java.util.Properties

fun main(args: Array<String>) {
    if (args.isEmpty()) return testes()
    val p=Properties().apply { File("camera.properties").reader().use(::load) }
    val c=Controle(p.getProperty("ip"),args.first()=="hd",Acesso(p.getProperty("usuario"),p.getProperty("senha")), "validar" in args)
    var total=0
    val inicio=agora()
    try {
        val programa=c.abrir()
        println("SDP em ${agora()-inicio} ms, parâmetros ${programa.video.config.size}, áudio ${programa.audio!=null}")
        Fluxo(c,programa).use { fluxo ->
            fluxo.tocar(false,{ agora()-inicio<8000 },{}) {
                if (total++==0) println("Primeiro IRAP em ${agora()-inicio} ms")
            }
        }
    } catch (e: Exception) {
        println(e.javaClass.simpleName)
        e.stackTrace.filter { it.className.startsWith("br.kr.") }.forEach { println(it.lineNumber.toString()+" "+it.methodName) }
    } finally { c.socket.close() }
    println("$total quadros em ${agora()-inicio} ms")
    check(total>0)
}

fun testes() {
    val sdp="v=0\r\nm=video 0 RTP/AVP 97\r\na=rtpmap:97 H265/90000\r\n"+
        "a=fmtp:97 sprop-vps=QAE=;sprop-sps=QgE=;sprop-pps=RAE=\r\na=control:trilha1\r\n"+
        "m=audio 0 RTP/AVP 8\r\na=control:trilha2\r\n"
    val resposta="RTSP/1.0 200 OK\r\nCSeq: 3\r\ncontent-LENGTH: ${sdp.length}\r\n\r\n$sdp"
    val entrada=(resposta+"RTSP/1.0 401 Recusado\r\n\r\n").byteInputStream()
    val r=lerResposta(entrada)
    check(r.codigo==200 && r["cseq"]=="3" && r.corpo==sdp)
    check(lerResposta(entrada).codigo==401)
    check(runCatching { lerResposta(resposta.dropLast(1).byteInputStream()) }.isFailure)
    val programa=analisarSdp(sdp)
    check(programa.video.tipo==97 && programa.video.controle=="trilha1" && programa.audio?.tipo==8)
    check(programa.video.config.size==3)
    val acesso=Acesso("teste","exemplo")
    val desafio="""Digest realm="sala", nonce="abc""""
    check("27093350f5d4f1c69cf4fc2c112d7e2f" in acesso.cabecalho("$desafio, qop=\"auth,auth-int\"","DESCRIBE","/video",1,"def"))
    check("01e9ebc43f31a790dbfe5d9593603f86" in acesso.cabecalho(desafio,"DESCRIBE","/video",1))
    check(acesso.cabecalho("Basic realm=x","PLAY","/",1)=="Basic dGVzdGU6ZXhlbXBsbw==")
    val b=byteArrayOf(-79,-31,-1,-1,0,0,1,2,0,0,0,1,0,0,0,2,0,1,0,1,0,0,0,0,38,1,7,1)
    val p=rtp(b,b.size,97)!!
    check(p.fim && p.numero==65535 && p.tempo==258 && p.dados.contentEquals(byteArrayOf(38,1,7)))
    check(rtp(b,21,97)==null && rtp(b,b.size,98)==null)
    val ordem=mutableListOf<Pair<Int,Boolean>>()
    val fila=Ordem(40) { pacote,perda -> ordem.add(pacote.numero to perda) }
    for (i in listOf(65535,1,0,1,3)) fila.receber(p.copy(numero=i),0)
    fila.liberar(39)
    check(ordem==listOf(65535 to false,0 to false,1 to false))
    fila.liberar(40)
    check(ordem.last()==3 to true)
    val quadros=mutableListOf<Quadro>()
    val h=Hevc(programa.video.config) { quadros.add(it) }
    h.receber(p,false)
    check(quadros.single().chave && quadros.single().dados.size==25)
    h.receber(Pacote(0,259,true,byteArrayOf(96,1,0,3,2,1,3,0,3,2,1,5)),false)
    check(quadros.last().dados.size==14 && !quadros.last().chave)
    h.receber(Pacote(1,260,false,byteArrayOf(98,1,-126,8)),false)
    h.receber(Pacote(2,260,false,byteArrayOf(98,1,2,9)),false)
    h.receber(Pacote(3,260,true,byteArrayOf(98,1,66,10)),false)
    check(quadros.last().dados.contentEquals(byteArrayOf(0,0,0,1,4,1,8,9,10)))
    h.receber(Pacote(5,261,true,byteArrayOf(98,1,66,10)),true)
    h.receber(Pacote(6,262,true,byteArrayOf(2,1,7)),false)
    // Perdeu um: só ele some, o seguinte já aparece.
    check(quadros.size==4)
    h.receber(p,false)
    check(quadros.size==5)
    println("Passaram RTSP, SDP, Digest, Basic, RTP, reordenação, perda e HEVC single/AP/FU")
}
