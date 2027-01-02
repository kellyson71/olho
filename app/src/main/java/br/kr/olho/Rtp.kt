package br.kr.olho

import java.io.ByteArrayOutputStream

fun Byte.u() = toInt() and 255
private fun ByteArray.par(i: Int) = this[i].u()*256 + this[i+1].u()

data class Pacote(val numero: Int, val tempo: Int, val fim: Boolean, val dados: ByteArray)

fun rtp(b: ByteArray, n: Int, tipo: Int): Pacote? {
    if (n !in 12..b.size || b[0].u() shr 6 != 2 || b[1].u() and 127 != tipo) return null
    var i = 12 + (b[0].u() and 15)*4
    if (b[0].u() and 16 != 0) {
        if (i+4>n) return null
        i += 4 + b.par(i+2)*4
    }
    val fim = n - if (b[0].u() and 32 != 0) b[n-1].u() else 0
    if (i>=fim) return null
    return Pacote(b.par(2), (b.par(4) shl 16) or b.par(6), b[1]<0, b.copyOfRange(i,fim))
}

class Ordem(private val espera: Long, private val entregar: (Pacote,Boolean)->Unit) {
    private val fila = mutableMapOf<Int,Pacote>()
    private var proximo = -1
    private var inicio = 0L
    private fun distancia(n: Int) = (n-proximo) and 65535

    fun receber(p: Pacote, agora: Long) {
        if (proximo<0) proximo=p.numero
        if (distancia(p.numero)>=32768) return
        if (fila.isEmpty()) inicio=agora
        fila[p.numero]=p
        liberar(agora)
    }

    fun liberar(agora: Long) {
        while (fila.isNotEmpty()) {
            val perdeu = proximo !in fila
            if (perdeu) {
                if (fila.size<128 && agora-inicio<espera) return
                proximo = fila.keys.minBy { distancia(it) }
            }
            entregar(fila.remove(proximo)!!,perdeu)
            proximo = (proximo+1) and 65535
        }
    }
}

data class Quadro(val dados: ByteArray, val chave: Boolean, val tempo: Int)

class Hevc(config: List<ByteArray>, private val entregar: (Quadro)->Unit) {
    private val parametros = mutableMapOf<Int,ByteArray>()
    private val inicio = byteArrayOf(0,0,0,1)
    private val quadro = ByteArrayOutputStream(65536)
    private val fragmento = ByteArrayOutputStream()
    private var tempo: Int? = null
    private var chave = false
    private var imagem = false
    private var perdido = false
    /** Só no começo: sem a primeira imagem completa não há o que mostrar. */
    private var aguarda = true
    private fun tipo(b: Byte) = (b.u() shr 1) and 63
    init { config.forEach { nal(it) } }

    private fun nal(b: ByteArray) {
        if (b.size<2 || tipo(b[0])>=48) { perdido=true; return }
        val t = tipo(b[0])
        if (t in 32..34) {
            parametros[t]=b
            return
        }
        if (t in 16..23) chave=true
        if (t<=31) imagem=true
        quadro.write(inicio)
        quadro.write(b)
    }

    private fun fechar() {
        // Perda custa só o quadro estragado. Esperar a próxima imagem completa parava o vídeo por segundos;
        // assim ele segue, com algum borrão, até ela chegar.
        if (!perdido && fragmento.size()==0 && imagem) {
            if (chave && parametros.size==3) aguarda=false
            if (!aguarda) {
                val dados = if (!chave) quadro.toByteArray() else ByteArrayOutputStream().apply {
                    for (i in 32..34) { write(inicio); write(parametros.getValue(i)) }
                    quadro.writeTo(this)
                }.toByteArray()
                entregar(Quadro(dados,chave,tempo!!))
            }
        }
        quadro.reset()
        fragmento.reset()
        chave=false
        imagem=false
        perdido=false
    }

    fun receber(p: Pacote, perda: Boolean) {
        if (perda) perdido=true
        if (tempo!=p.tempo) fechar()
        tempo=p.tempo
        val b=p.dados
        if (perda || b.size<2 || quadro.size()+fragmento.size()>4_000_000) perdido=true
        if (!perdido) {
            val t=tipo(b[0])
            if (fragmento.size()>0 && t!=49) perdido=true
            when (t) {
                48 -> {
                    var i=2
                    while (i+2<=b.size) {
                        val n=b.par(i)
                        i+=2
                        if (n<2 || i+n>b.size) { perdido=true; break }
                        nal(b.copyOfRange(i,i+n))
                        i+=n
                    }
                    if (i!=b.size) perdido=true
                }
                49 -> if (b.size<4) perdido=true else {
                    val cab=b[2].u()
                    if (cab and 128 != 0) {
                        if (fragmento.size()>0 || cab and 64 != 0) perdido=true
                        fragmento.write((b[0].u() and 129) or ((cab and 63) shl 1))
                        fragmento.write(b[1].u())
                    }
                    if (fragmento.size()==0) perdido=true
                    fragmento.write(b,3,b.size-3)
                    if (cab and 64 != 0) { nal(fragmento.toByteArray()); fragmento.reset() }
                }
                else -> nal(b)
            }
        }
        if (p.fim) fechar()
    }
}
