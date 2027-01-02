package br.kr.olho

import java.net.Inet4Address
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

class Busca(private val conta: Conta,private val ativa: ()->Boolean) {
    private val acesso=Acesso(conta.usuario,conta.senha)

    private val pendentes=ConcurrentHashMap.newKeySet<Controle>()

    fun cancelar() {
        pendentes.forEach { runCatching { it.socket.close() } }
    }

    private fun tentar(ip: String, hd: Boolean, novo: Boolean, espera: Int = 700, leitura: Int = espera): Fluxo {
        val c=Controle(ip,hd,acesso,novo,espera,leitura=leitura)
        pendentes.add(c)
        try {
            if (!ativa()) throw Ausente()
            return Fluxo(c,c.abrir())
        }
        catch (e: Exception) { c.close(); throw e }
        finally { pendentes.remove(c) }
    }

    fun localizar(ultimo: String, hd: Boolean, local: Inet4Address?, varrer: Boolean, salvar: (String)->Unit): Fluxo {
        // Conectar é rápido, mas a câmera às vezes demora a responder: desistir cedo custava varrer a rede inteira.
        val perto=local?.hostAddress?.substringBeforeLast('.')==ultimo.substringBeforeLast('.')
        try { return tentar(ultimo,hd,ultimo!=conta.ip,if (perto) 1000 else 4000,if (perto) 2500 else 4000) }
        catch (e: Recusada) { throw e }
        catch (_: Exception) {}
        if (!varrer || local==null || !ativa()) throw Ausente()
        val prefixo=local.hostAddress!!.substringBeforeLast('.')
        val indice=AtomicInteger(1)
        val achado=AtomicReference<Pair<String,Fluxo>?>(null)
        var encerrada=false
        val grupo=Executors.newFixedThreadPool(24)
        val recusada=AtomicReference<Recusada?>()
        repeat(24) {
            grupo.execute {
                while (ativa() && achado.get()==null) {
                    val parte=indice.getAndIncrement()
                    if (parte>254) break
                    val ip="$prefixo.$parte"
                    if (ip==local.hostAddress || ip==ultimo) continue
                    try {
                        val fluxo=tentar(ip,hd,true)
                        synchronized(achado) {
                            if (encerrada || !ativa() || !achado.compareAndSet(null,ip to fluxo)) fluxo.close()
                        }
                    } catch (e: Recusada) { recusada.set(e) }
                    catch (_: Exception) {}
                }
            }
        }
        grupo.shutdown()
        while (!grupo.awaitTermination(50,TimeUnit.MILLISECONDS)) {
            if (achado.get()!=null || !ativa()) break
        }
        val resultado=synchronized(achado) { encerrada=true; achado.get() }
        cancelar()
        if (resultado!=null) {
            salvar(resultado.first)
            return resultado.second
        }
        throw recusada.get() ?: Ausente()
    }
}
