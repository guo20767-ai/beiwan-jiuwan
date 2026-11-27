package com.focusword.app;
import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import java.security.KeyStore;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
final class CredentialStore {
 private static final String ALIAS="focusword.api.token.v1";
 private final SharedPreferences prefs;
 CredentialStore(Context c){prefs=c.getSharedPreferences("credential",Context.MODE_PRIVATE);}
 private SecretKey key() throws Exception {
  KeyStore ks=KeyStore.getInstance("AndroidKeyStore"); ks.load(null);
  if(!ks.containsAlias(ALIAS)) {
   KeyGenerator gen=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
   gen.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
    .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
   gen.generateKey();
  }
  return (SecretKey)ks.getKey(ALIAS,null);
 }
 void save(String token) throws Exception {
  Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding"); cipher.init(Cipher.ENCRYPT_MODE,key());
  String data=Base64.encodeToString(cipher.doFinal(token.getBytes("UTF-8")),Base64.NO_WRAP);
  String iv=Base64.encodeToString(cipher.getIV(),Base64.NO_WRAP);
  if(!prefs.edit().putString("data",data).putString("iv",iv).commit()) throw new Exception("save failed");
 }
 String load() throws Exception {
  String data=prefs.getString("data",null); if(data==null)return "";
  Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
  cipher.init(Cipher.DECRYPT_MODE,key(),new GCMParameterSpec(128,Base64.decode(prefs.getString("iv",""),Base64.NO_WRAP)));
  return new String(cipher.doFinal(Base64.decode(data,Base64.NO_WRAP)),"UTF-8");
 }
 void clear(){prefs.edit().clear().apply();}
}
