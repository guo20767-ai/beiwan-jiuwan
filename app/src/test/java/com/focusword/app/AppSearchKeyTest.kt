package com.focusword.app

import org.junit.Assert.*
import org.junit.Test

class AppSearchKeyTest {
 private val wechat=AppSearchKey.fromRomanized("微信","com.tencent.mm","wei xin")
 @Test fun matchesChineseNameAndPackage(){assertTrue(wechat.matches("微信"));assertTrue(wechat.matches("tencent.mm"))}
 @Test fun matchesInitialsIgnoringCaseAndOuterWhitespace(){assertTrue(wechat.matches(" WX "));assertTrue(wechat.matches("w x"))}
 @Test fun matchesFullAndPartialPinyin(){assertTrue(wechat.matches("weixin"));assertTrue(wechat.matches("weix"));assertTrue(wechat.matches("xin"))}
 @Test fun biliMatchesBAndBlbl(){
  val bili=AppSearchKey.fromRomanized("哔哩哔哩","tv.danmaku.bili","bi li bi li")
  assertTrue(bili.matches("b"));assertTrue(bili.matches("blbl"));assertTrue(bili.matches("bilibili"))
 }
 @Test fun mixedChineseAndEnglishNames(){val key=AppSearchKey.fromRomanized("QQ音乐","com.tencent.qqmusic","QQ yin yue");assertTrue(key.matches("qyy"));assertTrue(key.matches("qqyinyue"))}
 @Test fun blankQueryKeepsAllApps(){assertTrue(wechat.matches(""));assertTrue(wechat.matches("   "))}
 @Test fun unmatchedAndMixedScriptQueryDoNotMatch(){assertFalse(wechat.matches("xyz"));assertFalse(wechat.matches("wx不存在"));assertFalse(wechat.matches("!!!"))}
 @Test fun unavailableRomanizationRetainsNameAndPackageSearch(){val key=AppSearchKey("微信","com.tencent.mm");assertTrue(key.matches("微信"));assertTrue(key.matches("TENCENT"));assertFalse(key.matches("wx"))}
}
