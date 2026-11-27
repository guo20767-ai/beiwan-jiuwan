package com.focusword.app

/** The shield outlives HOME rate limits. Only explicit lifecycle/departure signals release it. */
class ShieldLease {
 var target:String="";private set
 fun attach(packageName:String){target=packageName}
 fun keeps(packageName:String,ownShieldWindow:Boolean=false)=target.isNotEmpty()&&(ownShieldWindow||target==packageName)
 fun clear(){target=""}
}

/** Explicit allowed navigation supersedes accessibility events queued before that action. */
class NavigationFence {
 private var after=-1L
 fun begin(now:Long){after=maxOf(after,now)}
 fun accepts(eventAt:Long)=eventAt>after
}
