package br.kr.olho

import java.net.InetSocketAddress
import java.net.Socket
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.Base64

/** Movimento por ONVIF na porta 5000. Cada pedido anda um passo fixo; quem segura o botão repete. */
class Mover(private val ip: String,private val usuario: String,private val senha: String) {
    private fun x(s: String)=s.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;")
    /** x: 1 direita, -1 esquerda. y: 1 cima, -1 baixo. */
    fun passo(x: Int,y: Int): Boolean {
        val n=ByteArray(16).also(SecureRandom()::nextBytes)
        val hora=Instant.now().truncatedTo(ChronoUnit.SECONDS).toString()
        val b64=Base64.getEncoder()
        val prova=b64.encodeToString(MessageDigest.getInstance("SHA-1").digest(n+hora.toByteArray()+senha.toByteArray()))
        val wss="http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss"
        val corpo=("""<s:Envelope xmlns:s="http://www.w3.org/2003/05/soap-envelope"><s:Header><Security xmlns="$wss-wssecurity-secext-1.0.xsd"><UsernameToken><Username>${x(usuario)}</Username>"""+
            """<Password Type="$wss-username-token-profile-1.0#PasswordDigest">$prova</Password><Nonce>${b64.encodeToString(n)}</Nonce><Created xmlns="$wss-wssecurity-utility-1.0.xsd">$hora</Created></UsernameToken></Security></s:Header>"""+
            """<s:Body><ContinuousMove xmlns="http://www.onvif.org/ver20/ptz/wsdl"><ProfileToken>IPCProfilesToken0</ProfileToken><Velocity><PanTilt x="${x*.5}" y="${y*.5}" xmlns="http://www.onvif.org/ver10/schema"/></Velocity></ContinuousMove></s:Body></s:Envelope>""").toByteArray()
        return Socket().use { s ->
            s.connect(InetSocketAddress(ip,5000),2500)
            s.soTimeout=3000
            s.getOutputStream().write("POST /onvif/ptz_service HTTP/1.1\r\nHost: $ip:5000\r\nContent-Type: application/soap+xml\r\nConnection: close\r\nContent-Length: ${corpo.size}\r\n\r\n".toByteArray()+corpo)
            val r=StringBuilder(); val e=s.getInputStream(); val b=ByteArray(2048)
            while (r.length<8192 && "ContinuousMoveResponse" !in r) { val k=e.read(b); if (k<0) break; r.append(String(b,0,k)) }
            "ContinuousMoveResponse" in r
        }
    }
}
