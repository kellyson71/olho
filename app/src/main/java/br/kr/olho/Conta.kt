package br.kr.olho

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Dados da câmera, cifrados com uma chave que não sai do aparelho. A compilação pessoal já chega preenchida. */
class Conta(c: Context) {
    private val p=c.getSharedPreferences("conta",Context.MODE_PRIVATE)
    init {
        val marca=BuildConfig.CAMERA.hashCode()
        if (BuildConfig.CAMERA.isNotEmpty() && p.getInt("semente",0)!=marca) {
            val (u,s,i)=BuildConfig.CAMERA.split('\n')
            guardar(u,s,i)
            p.edit().putInt("semente",marca).apply()
        }
    }
    val usuario get()=abrir("usuario")
    val senha get()=abrir("senha")
    /** Endereço informado; o último que funcionou fica à parte, porque o roteador pode trocá-lo. */
    val ip get()=p.getString("ip","")!!
    val pronta get()=ip.isNotEmpty() && usuario.isNotEmpty()
    fun guardar(u: String,s: String,i: String) { p.edit().putString("usuario",fechar(u)).putString("senha",fechar(s)).putString("ip",i).apply() }
    private fun chave(): SecretKey {
        val k=KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (k.getKey("conta",null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance("AES","AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder("conta",KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }
    private fun fechar(s: String): String {
        val c=Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE,chave()) }
        return Base64.encodeToString(c.iv+c.doFinal(s.toByteArray()),Base64.NO_WRAP)
    }
    private fun abrir(n: String): String=runCatching {
        val b=Base64.decode(p.getString(n,null)!!,Base64.NO_WRAP)
        Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE,chave(),GCMParameterSpec(128,b,0,12)) }.doFinal(b,12,b.size-12).decodeToString()
    }.getOrDefault("")
}
