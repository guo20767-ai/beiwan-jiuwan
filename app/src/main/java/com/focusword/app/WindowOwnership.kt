package com.focusword.app

/** Only window IDs and selected restricted packages are retained, in memory. Empty means allowed. */
class WindowOwnership(private val limit:Int=128) {
 private val identities=LinkedHashMap<Int,String>()
 fun remember(id:Int,pkg:String,restricted:Boolean){
  if(id<0||pkg.isEmpty())return
  identities.remove(id);identities[id]=if(restricted)pkg else ""
  while(identities.size>limit)identities.remove(identities.keys.first())
 }
 fun resolve(focusedId:Int):String?=identities[focusedId]
 fun removed(id:Int){identities.remove(id)}
 fun clear(){identities.clear()}
}
