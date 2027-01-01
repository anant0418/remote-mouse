package com.phonemouse.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Colours from mockup RM1. */
object C {
    val Ground = Color(0xFF1B1C1F)
    val Well = Color(0xFF111214)
    val Raised = Color(0xFF2C2D31)
    val Text = Color(0xFFE2E2E9)
    val Dim = Color(0xFFC4C6D0)
    val Line = Color(0xFF8E9099)
    val Blue = Color(0xFFA8C7FA)
    val OnBlue = Color(0xFF062E6F)
    val Red = Color(0xFFFFB4AB)
    val Green = Color(0xFF7DDC9A)
    val Amber = Color(0xFFFFCC80)
}

private fun icon(vararg paths: String): ImageVector = ImageVector.Builder("icon", 24.dp, 24.dp, 24f, 24f).apply {
    paths.forEach {
        addPath(PathParser().parsePathString(it).toNodes(), stroke = SolidColor(Color.White), strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
    }
}.build()

object Icons {
    val Tune = icon("M4 7h9M19 7h1M4 17h1M11 17h9", "M13.5 7a2.5 2.5 0 1 0 5 0a2.5 2.5 0 1 0 -5 0", "M5.5 17a2.5 2.5 0 1 0 5 0a2.5 2.5 0 1 0 -5 0")
    val Info = icon("M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0", "M12 11v5M12 8v0.01")
    val Keyboard = icon("M5 6h14a2 2 0 0 1 2 2v8a2 2 0 0 1 -2 2h-14a2 2 0 0 1 -2 -2v-8a2 2 0 0 1 2 -2z", "M7 10v0.01M11 10v0.01M15 10v0.01M8 14h8")
    val Windows = icon("M3 4h8v7h-8z", "M13 4h8v7h-8z", "M3 14h18v6h-18z")
    val Desktop = icon("M5 4h14a2 2 0 0 1 2 2v8a2 2 0 0 1 -2 2h-14a2 2 0 0 1 -2 -2v-8a2 2 0 0 1 2 -2z", "M9 20h6")
    val Search = icon("M5 11a6 6 0 1 0 12 0a6 6 0 1 0 -12 0", "M20 20l-4.5 -4.5")
    val Back = icon("M20 12h-16M10 6l-6 6l6 6")
    val Up = icon("M6 15l6 -6l6 6")
    val Down = icon("M6 9l6 6l6 -6")
    val Erase = icon("M9 5h11v14h-11l-6 -7z", "M12 9.5l5 5M17 9.5l-5 5")
    val Laptop = icon("M6 5h12a2 2 0 0 1 2 2v7a2 2 0 0 1 -2 2h-12a2 2 0 0 1 -2 -2v-7a2 2 0 0 1 2 -2z", "M2 20h20")
    val LaptopOk = icon("M6 5h12a2 2 0 0 1 2 2v7a2 2 0 0 1 -2 2h-12a2 2 0 0 1 -2 -2v-7a2 2 0 0 1 2 -2z", "M2 20h20M9 10.5l2 2l4 -4")
}

@Composable
fun Theme(content: @Composable () -> Unit) = MaterialTheme(
    colorScheme = darkColorScheme(primary = C.Blue, onPrimary = C.OnBlue, background = C.Ground, onBackground = C.Text, surface = C.Ground, onSurface = C.Text, onSurfaceVariant = C.Dim, outline = C.Line, secondaryContainer = Color(0xFF44464F)),
) { Surface(color = C.Ground, contentColor = C.Text, modifier = Modifier.fillMaxSize(), content = content) }

@Composable
fun Title(text: String) = Text(text, fontSize = 30.sp, lineHeight = 38.sp, fontWeight = FontWeight.Medium)

@Composable
fun Body(text: String, modifier: Modifier = Modifier, align: TextAlign? = null) = Text(text, modifier, color = C.Dim, fontSize = 16.sp, lineHeight = 24.sp, textAlign = align)

@Composable
fun RoundIcon(icon: ImageVector, name: String, fill: Color = Color.Transparent, tint: Color = C.Text, modifier: Modifier = Modifier, onClick: () -> Unit) =
    Box(modifier.size(48.dp).clip(RoundedCornerShape(24.dp)).background(fill).clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = name }, Alignment.Center) {
        Icon(icon, null, Modifier.size(22.dp), tint)
    }

@Composable
fun Block(modifier: Modifier, radius: Dp, fill: Color = C.Raised, onClick: () -> Unit, content: @Composable BoxScope.() -> Unit) =
    Box(modifier.clip(RoundedCornerShape(radius)).background(fill).clickable(role = Role.Button, onClick = onClick), Alignment.Center, content = content)

@Composable
fun MainButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) =
    Button(onClick, modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text(text, fontSize = 16.sp, fontWeight = FontWeight.Medium) }

@Composable
fun PlainButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) =
    TextButton(onClick, modifier.heightIn(min = 48.dp)) { Text(text, fontSize = 15.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center) }
