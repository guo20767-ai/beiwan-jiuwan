package com.focusword.app

import org.junit.Assert.*
import org.junit.Test

class WindowOwnershipTest {
 @Test fun returningFromRecentsRetainsRestrictedIdentityWithoutNewActivityState(){
  val ids=WindowOwnership();ids.remember(7,"bili",true);ids.remember(9,"launcher",false)
  assertEquals("",ids.resolve(9));assertEquals("bili",ids.resolve(7))
 }
 @Test fun focusLossEventCannotSelectTheOldWindowInsteadOfActualFocus(){
  val ids=WindowOwnership();ids.remember(7,"bili",true);ids.remember(10,"dialer",false)
  // The snapshot's focused ID is authoritative even if the event referred to window 7.
  assertEquals("",ids.resolve(10));assertEquals("bili",ids.resolve(7))
 }
 @Test fun removedAndReusedWindowCannotInheritRestriction(){
  val ids=WindowOwnership();ids.remember(7,"bili",true);ids.removed(7)
  assertNull(ids.resolve(7));ids.remember(7,"memo",false);assertEquals("",ids.resolve(7))
 }
 @Test fun unknownWindowIsDistinctFromKnownAllowedWindow(){
  val ids=WindowOwnership();assertNull(ids.resolve(8));ids.remember(8,"memo",false);assertEquals("",ids.resolve(8))
 }
 @Test fun cacheIsBoundedAndUsesMostRecentIdentity(){
  val ids=WindowOwnership(2);ids.remember(1,"a",true);ids.remember(2,"b",true)
  ids.remember(1,"a",false);ids.remember(3,"c",true)
  assertNull(ids.resolve(2));assertEquals("",ids.resolve(1));assertEquals("c",ids.resolve(3))
 }
 @Test fun protectedAppPackageNamesAreNotRetained(){
  val ids=WindowOwnership();ids.remember(2,"com.android.dialer",false)
  assertEquals("",ids.resolve(2));ids.clear();assertNull(ids.resolve(2))
 }
}
