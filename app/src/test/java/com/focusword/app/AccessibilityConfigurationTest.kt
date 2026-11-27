package com.focusword.app

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.*
import org.junit.Test

/** Android resource qualifiers must not silently remove the foreground detection capability. */
class AccessibilityConfigurationTest {
 @Test fun everyAndroidResourceVariantKeepsRequiredCapability(){
  val root=File(requireNotNull(System.getProperty("focusword.resources")))
  val variants=root.walkTopDown().filter{it.isFile&&it.name=="focus_accessibility.xml"&&it.parentFile?.name?.startsWith("xml")==true}.toList()
  assertTrue("No service configuration found",variants.isNotEmpty())
  val parser=DocumentBuilderFactory.newInstance().apply{isNamespaceAware=true;setFeature("http://apache.org/xml/features/disallow-doctype-decl",true)}.newDocumentBuilder()
  val ns="http://schemas.android.com/apk/res/android"
  variants.forEach { file ->
   val node=parser.parse(file).documentElement
   assertEquals("Required window capability missing in ${file.parentFile?.name}","true",node.getAttributeNS(ns,"canRetrieveWindowContent"))
   assertEquals("Gesture injection must stay disabled in ${file.parentFile?.name}","false",node.getAttributeNS(ns,"canPerformGestures"))
  }
 }
}
