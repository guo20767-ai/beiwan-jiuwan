package com.focusword.app

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val DayColors=lightColorScheme(
 primary=Color(0xFF1766E8),onPrimary=Color.White,primaryContainer=Color(0xFFEAF1FF),onPrimaryContainer=Color(0xFF1957BF),
 background=Color(0xFFF5F6F8),onBackground=Color(0xFF17191D),surface=Color.White,onSurface=Color(0xFF17191D),surfaceTint=Color.Transparent,
 surfaceContainerLowest=Color.White,surfaceContainerLow=Color(0xFFFAFBFC),surfaceContainer=Color(0xFFF1F3F6),surfaceContainerHigh=Color.White,surfaceContainerHighest=Color(0xFFE9EDF2),
 surfaceVariant=Color(0xFFF0F2F5),onSurfaceVariant=Color(0xFF656C78),outline=Color(0xFF878E99),outlineVariant=Color(0xFFE8EBF0),
 error=Color(0xFFBA3544),errorContainer=Color(0xFFFFECEE),onErrorContainer=Color(0xFF9D2A39),
 secondary=Color(0xFF177653),secondaryContainer=Color(0xFFE5F5ED),onSecondaryContainer=Color(0xFF186245)
)
private val NightColors=darkColorScheme(
 primary=Color(0xFF82ABF7),onPrimary=Color(0xFF102443),primaryContainer=Color(0xFF292B30),onPrimaryContainer=Color(0xFFC4D3EF),
 background=Color(0xFF141414),onBackground=Color(0xFFEDEDED),surface=Color(0xFF212121),onSurface=Color(0xFFEDEDED),surfaceTint=Color.Transparent,
 surfaceContainerLowest=Color(0xFF141414),surfaceContainerLow=Color(0xFF1A1A1A),surfaceContainer=Color(0xFF242424),surfaceContainerHigh=Color(0xFF2A2A2A),surfaceContainerHighest=Color(0xFF303030),
 surfaceVariant=Color(0xFF303030),onSurfaceVariant=Color(0xFFA6A6AD),outline=Color(0xFF929299),outlineVariant=Color(0xFF343434),
 error=Color(0xFFF0A3AB),errorContainer=Color(0xFF35272A),onErrorContainer=Color(0xFFFFC3C9),
 secondary=Color(0xFF8CD7B4),secondaryContainer=Color(0xFF1D332B),onSecondaryContainer=Color(0xFFA5DFBF)
)

val LocalFocusDarkTheme=staticCompositionLocalOf{false}
@Composable fun FocusTheme(dark:Boolean=isSystemInDarkTheme(),content:@Composable ()->Unit){
 val typography=Typography(
  headlineLarge=TextStyle(fontFamily=FontFamily.SansSerif,fontWeight=FontWeight.Bold,fontSize=32.sp,lineHeight=40.sp,letterSpacing=(-0.6).sp),
  headlineMedium=TextStyle(fontWeight=FontWeight.SemiBold,fontSize=25.sp,lineHeight=34.sp),
  titleLarge=TextStyle(fontWeight=FontWeight.SemiBold,fontSize=21.sp,lineHeight=29.sp),
  titleMedium=TextStyle(fontWeight=FontWeight.Medium,fontSize=17.sp,lineHeight=25.sp),
  bodyLarge=TextStyle(fontSize=16.sp,lineHeight=25.sp),
  bodyMedium=TextStyle(fontSize=14.sp,lineHeight=22.sp),
  bodySmall=TextStyle(fontSize=12.sp,lineHeight=19.sp),
  labelLarge=TextStyle(fontWeight=FontWeight.SemiBold,fontSize=16.sp,lineHeight=24.sp),
  labelMedium=TextStyle(fontWeight=FontWeight.Medium,fontSize=12.sp,lineHeight=18.sp)
 )
 CompositionLocalProvider(LocalFocusDarkTheme provides dark){
 MaterialTheme(colorScheme=if(dark)NightColors else DayColors,typography=typography,
  shapes=Shapes(small=RoundedCornerShape(12.dp),medium=RoundedCornerShape(18.dp),large=RoundedCornerShape(26.dp),extraLarge=RoundedCornerShape(30.dp)),content=content)
 }
}
