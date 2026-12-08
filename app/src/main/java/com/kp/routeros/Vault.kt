package com.kp.routeros
import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import org.json.JSONObject
class Vault(context:Context) {
    private val prefs=context.getSharedPreferences("router_config",Context.MODE_PRIVATE)
    private val alias="router_credentials_v1"
    private fun key():SecretKey {val ks=KeyStore.getInstance("AndroidKeyStore").apply{load(null)};return (ks.getKey(alias,null) as? SecretKey)?:KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore").apply{init(KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build())}.generateKey()}
    fun save(c:Config){val j=JSONObject().put("host",c.host).put("port",c.port).put("user",c.user).put("password",c.password).put("keyword",c.keyword).put("list",c.list);val cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.ENCRYPT_MODE,key());val data=cipher.doFinal(j.toString().toByteArray(Charsets.UTF_8));check(prefs.edit().putString("data",Base64.encodeToString(cipher.iv+data,Base64.NO_WRAP)).commit()){ "保存配置失败" }}
    fun load():Config? {val raw=prefs.getString("data",null)?:return null;val a=Base64.decode(raw,Base64.NO_WRAP);val cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.DECRYPT_MODE,key(),GCMParameterSpec(128,a.copyOfRange(0,12)));val j=JSONObject(cipher.doFinal(a.copyOfRange(12,a.size)).toString(Charsets.UTF_8));return Config(j.getString("host"),j.getInt("port"),j.getString("user"),j.getString("password"),j.getString("keyword"),j.getString("list"))}
    fun clear(){check(prefs.edit().clear().commit());KeyStore.getInstance("AndroidKeyStore").apply{load(null);deleteEntry(alias)}}
}
