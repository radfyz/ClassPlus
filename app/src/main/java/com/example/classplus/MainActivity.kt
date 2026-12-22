package com.example.classplus

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

private val Vazir = FontFamily(Font(R.font.vazirmatn_text))
private val Numbers = FontFamily(Font(R.font.vazirmatn_numeric))
private val ButtonFill = Color(0xFF313131)
private val Ink = Color(0xFFF5F5F5)
private val Accent = Color(0xFF9E9E9E)   // pale grey, no pink
private val SoftLine = Color(0x24FFFFFF)

// Letters are Vazir Regular; every run of digits gets the bold number font
private fun styled(s: String) = buildAnnotatedString {
    append(s)
    Regex("\\d+").findAll(s).forEach {
        addStyle(SpanStyle(fontFamily = Numbers, fontWeight = FontWeight.Bold), it.range.first, it.range.last + 1)
    }
}

@Composable
private fun Pill(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) =
    Button(onClick, modifier.height(48.dp), enabled = enabled,
        colors = ButtonDefaults.buttonColors(containerColor = ButtonFill, contentColor = Ink)) { T(text) }

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(
                primary = Accent, background = Color.Black, surface = Color.Black,
                surfaceContainerLow = Color(0xFF141414), onSurface = Ink, onBackground = Ink)) {
                CompositionLocalProvider(
                    LocalLayoutDirection provides LayoutDirection.Rtl,
                    LocalTextStyle provides TextStyle(fontFamily = Vazir)
                ) { Surface(Modifier.fillMaxSize()) { App() } }
            }
        }
    }
}

@Composable
private fun T(text: String, modifier: Modifier = Modifier, size: Int = 15, color: Color = Color.Unspecified) =
    Text(styled(text), modifier, color = color, fontSize = size.sp, fontFamily = Vazir)

// Two lines: long on top, shorter below, both ending at the right (not mirrored in RTL)
@Composable
private fun MenuIcon() = Canvas(Modifier.size(width = 22.dp, height = 12.dp)) {
    val w = 2.dp.toPx()
    drawLine(Ink, Offset(w / 2, w / 2), Offset(size.width - w / 2, w / 2), w, StrokeCap.Round)
    drawLine(Ink, Offset(size.width * 0.375f, size.height - w / 2), Offset(size.width - w / 2, size.height - w / 2), w, StrokeCap.Round)
}

@Composable
fun App() {
    val context = LocalContext.current
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    var open by remember { mutableStateOf(false) }
    val saved = remember { load(context) }
    val rows = remember { mutableStateListOf<Student>().apply { addAll(saved.ifEmpty { listOf(Student()) }) } }
    var locked by remember { mutableStateOf(saved.isNotEmpty()) }

    if (open) {
        BackHandler { open = false }
        Roster(rows, locked, { locked = it }) { open = false }
        return
    }
    BackHandler(drawer.isOpen) { scope.launch { drawer.close() } }
    // In RTL the drawer slides in from the right
    ModalNavigationDrawer(drawerState = drawer, drawerContent = {
        ModalDrawerSheet {
            T("‎Class+‎", Modifier.padding(20.dp), 22, Accent)
            HorizontalDivider()
            NavigationDrawerItem(
                label = { T("ورود لیست دانش‌آموزان") }, selected = false,
                onClick = { open = true; scope.launch { drawer.snapTo(DrawerValue.Closed) } }
            )
        }
    }) {
        Box(Modifier.fillMaxSize().safeDrawingPadding()) {
            Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton({ scope.launch { drawer.open() } }) { MenuIcon() }
                T("‎Class+‎", Modifier.weight(1f).wrapContentWidth(), 20)
                // Left menu, to be completed later
                TextButton({ Toast.makeText(context, "به‌زودی", Toast.LENGTH_SHORT).show() }) { T("⋮", size = 24) }
            }
        }
    }
}

@Composable
fun Roster(rows: MutableList<Student>, locked: Boolean, setLocked: (Boolean) -> Unit, close: () -> Unit) {
    val context = LocalContext.current
    var tab by remember { mutableStateOf(0) }
    fun toast(m: String) = Toast.makeText(context, m, Toast.LENGTH_LONG).show()

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val found = runCatching { importXlsx(context, uri) }.getOrNull()
        if (found.isNullOrEmpty()) toast("فایل خوانده نشد یا داده‌ای نداشت")
        else {
            val codes = rows.map { it.code }.toSet()
            val new = found.filter { it.code.isBlank() || it.code !in codes }
            rows.removeAll { it.isBlank }
            rows.addAll(new)
            setLocked(false)
            tab = 0
            toast("${faNumber(new.size)} دانش‌آموز اضافه شد. بررسی کنید و ثبت را بزنید.")
        }
    }

    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            T("ورود لیست دانش‌آموزان", Modifier.weight(1f).padding(16.dp), 19)
        }
        TabRow(
            tab,
            indicator = { p -> with(TabRowDefaults) { HorizontalDivider(Modifier.tabIndicatorOffset(p[tab]), thickness = 1.dp, color = Accent) } },
            divider = { HorizontalDivider(thickness = 0.5.dp, color = SoftLine) }
        ) {
            listOf("ورود دستی", "ورود با فایل xlsx").forEachIndexed { i, title ->
                Tab(tab == i, { tab = i }, text = { T(title) })
            }
        }
        if (tab == 1) {
            Column(Modifier.weight(1f).fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                T("ستون‌های فایل: ردیف، کد ملی، نام، نام خانوادگی")
                TextButton({
                    picker.launch(arrayOf("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "application/octet-stream"))
                }) { T("باز کردن فایل اکسل", size = 17, color = Accent) }
            }
        } else {
            Row(Modifier.padding(horizontal = 8.dp).padding(top = 12.dp).height(44.dp).background(Color(0xFF141414))) {
                Cell(0.6f) { T("ردیف", size = 13) }
                Cell(1.5f) { T("کد ملی", size = 13) }
                Cell(1f) { T("نام", size = 13) }
                Cell(1.3f) { T("نام خانوادگی", size = 13) }
            }
            LazyColumn(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                itemsIndexed(rows) { i, s ->
                    Row(Modifier.height(48.dp)) {
                        Cell(0.6f) { T(faNumber(i + 1)) }
                        Cell(1.5f) {
                            Input(s.code, locked, KeyboardType.Number) { v ->
                                rows[i] = s.copy(code = latinDigits(v).filter { it.isDigit() }.take(10))
                            }
                        }
                        Cell(1f) { Input(s.first, locked) { rows[i] = s.copy(first = it) } }
                        Cell(1.3f) { Input(s.last, locked) { rows[i] = s.copy(last = it) } }
                    }
                }
                if (!locked) item {
                    Box(Modifier.fillMaxWidth().padding(12.dp), Alignment.Center) {
                        Box(Modifier.size(48.dp).background(ButtonFill, CircleShape).clickable { rows.add(Student()) }, Alignment.Center) {
                            T("+", size = 26, color = Ink)
                        }
                    }
                }
            }
        }
        // Fixed bottom bar; in RTL the first item sits at the bottom right
        Row(Modifier.fillMaxWidth().padding(12.dp), Arrangement.spacedBy(10.dp)) {
            Pill("بستن", Modifier.weight(1f), onClick = close)
            if (tab == 0) {
                Pill("ثبت", Modifier.weight(1f), !locked) {
                    val list = rows.filterNot { it.isBlank }
                    val bad = list.indexOfFirst { it.code.length != 10 || it.first.isBlank() || it.last.isBlank() }
                    val repeated = list.map { it.code }.distinct().size != list.size
                    when {
                        list.isEmpty() -> toast("هیچ دانش‌آموزی وارد نشده")
                        bad >= 0 -> toast("ردیف ${faNumber(bad + 1)} کامل نیست (کد ملی باید ۱۰ رقم باشد)")
                        repeated -> toast("کد ملی تکراری وجود دارد")
                        else -> {
                            rows.clear(); rows.addAll(list)
                            save(context, list); setLocked(true); toast("ثبت شد")
                        }
                    }
                }
                Pill("ویرایش", Modifier.weight(1f), locked) { setLocked(false) }
            }
        }
    }
}

@Composable
private fun RowScope.Cell(weight: Float, content: @Composable () -> Unit) =
    Box(Modifier.weight(weight).fillMaxHeight().border(0.5.dp, SoftLine).padding(2.dp), Alignment.Center) { content() }

@Composable
private fun Input(value: String, locked: Boolean, type: KeyboardType = KeyboardType.Text, change: (String) -> Unit) =
    BasicTextField(
        value, change, Modifier.fillMaxWidth(), readOnly = locked, singleLine = true,
        textStyle = TextStyle(color = Ink, fontFamily = Vazir, fontSize = 13.sp, textAlign = TextAlign.Center),
        keyboardOptions = KeyboardOptions(keyboardType = type),
        cursorBrush = SolidColor(Accent),
        visualTransformation = VisualTransformation { TransformedText(styled(it.text), OffsetMapping.Identity) }
    )
