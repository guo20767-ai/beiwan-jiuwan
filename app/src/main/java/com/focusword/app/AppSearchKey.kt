package com.focusword.app

import java.util.Locale

/** A local, precomputed index; no app names or searches leave the device. */
data class AppSearchKey(val label:String,val packageName:String,val pinyin:String="",val initials:String="") {
 fun matches(query:String):Boolean {
  val text=query.trim().lowercase(Locale.ROOT)
  if(text.isEmpty())return true
  if(label.lowercase(Locale.ROOT).contains(text)||packageName.lowercase(Locale.ROOT).contains(text))return true
  val compact=text.filter{it in 'a'..'z'||it in '0'..'9'}
  if(compact.isEmpty()||text.any{!it.isWhitespace()&&it !in 'a'..'z'&&it !in '0'..'9'})return false
  return pinyin.contains(compact)||initials.contains(compact)
 }
 companion object {
  fun fromRomanized(label:String,packageName:String,romanized:String):AppSearchKey {
   val words=Regex("[a-z0-9]+").findAll(romanized.lowercase(Locale.ROOT)).map{it.value}.toList()
   return AppSearchKey(label,packageName,words.joinToString(""),words.joinToString(""){it.take(1)})
  }
 }
}
