package com.example.classplus

import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.HorizontalDivider
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.ViewCompat
import android.view.ViewTreeObserver
import androidx.compose.foundation.clickable
import androidx.compose.ui.graphics.toArgb
import android.app.Activity
import android.content.Context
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
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

internal val Vazir = FontFamily(Font(R.font.vazirmatn_text))
private val Numbers = FontFamily(Font(R.font.vazirmatn_numeric))
private fun themed(dark: Long, light: Long) = Color(if (Look.light) light else dark)
internal val ButtonFill get() = themed(0xFF2C2C2A, 0xFFE4E3DE)
internal val Ink get() = themed(0xFFF0EFEB, 0xFF1C1C1A)
internal val Accent get() = Look.accentColor
internal val SoftLine get() = themed(0x24FFFFFF, 0x24000000)
internal val HeaderFill get() = themed(0xFF1A1A18, 0xFFECEBE6)
internal val Line get() = themed(0xFF333331, 0xFFD5D4CF)
internal val PageBg get() = themed(0xFF151515, 0xFFF7F6F2)   // background of the right-menu pages

// Letters are Vazir Regular; every run of digits gets the bold number font
private fun styled(s: String) = buildAnnotatedString {
    append(s)
    Regex("\\d+").findAll(s).forEach {
        addStyle(SpanStyle(fontFamily = Numbers, fontWeight = FontWeight.Bold), it.range.first, it.range.last + 1)
    }
}

// The solid buttons (white in the dark theme). When disabled they turn a pale shade of the same
// color instead of grey, so they stay apart from the grey buttons.
@Composable
internal fun solidButtonColors(): ButtonColors {
    val back = if (Look.light) Color.White else Color.Black
    return ButtonDefaults.buttonColors(containerColor = Ink, contentColor = back,
        disabledContainerColor = Ink.copy(alpha = 0.5f), disabledContentColor = back.copy(alpha = 0.55f))
}

@Composable
internal fun Pill(text: String, modifier: Modifier = Modifier, enabled: Boolean = true,
                  padding: PaddingValues = ButtonDefaults.ContentPadding, onClick: () -> Unit) =
    Button(onClick, modifier.height(48.dp), enabled = enabled, contentPadding = padding,
        colors = ButtonDefaults.buttonColors(containerColor = ButtonFill, contentColor = Ink)) { T(text) }

class MainActivity : ComponentActivity() {
    override fun attachBaseContext(base: android.content.Context) = super.attachBaseContext(Look.load(base))

    // Goes up every time the app comes to the front
    private var resumes by mutableStateOf(0)

    override fun onResume() {
        super.onResume()
        resumes++
    }

    override fun onStart() {
        super.onStart()
        AppLock.returned(this)
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) AppLock.left()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        migrateToRoom(this)
        migrateSettings(this)
        migrateSubjects(this)
        CalendarChoice.load(this)
        YearStart.load(this)
        AppLock.start(this)
        Look.paintWindow(this, PageBg)
        setContent {
            MaterialTheme(colorScheme = (if (Look.light) lightColorScheme() else darkColorScheme()).copy(
                primary = Accent, background = PageBg, surface = PageBg,
                surfaceContainerHigh = themed(0xFF20201E, 0xFFFFFFFF),
                surfaceContainerLow = HeaderFill, onSurface = Ink, onBackground = Ink,
                // Dialogs and menus are tinted with this; unset, it stays Material's purple.
                // Over PageBg in the dark look this gives a neutral 0xFF20201F.
                surfaceTint = themed(0xFF7A7A72, 0xFFFFFFFF)),
                // Text boxes and menus take this shape
                shapes = Shapes(extraSmall = RoundedCornerShape(16.dp))) {
                CompositionLocalProvider(
                    LocalLayoutDirection provides LayoutDirection.Rtl,
                    LocalTextStyle provides TextStyle(fontFamily = Vazir)
                ) {
                    Surface(Modifier.fillMaxSize()) { App(resumes) }
                    if (AppLock.locked) LockScreen()
                }
            }
        }
    }
}

@Composable
internal fun T(text: String, modifier: Modifier = Modifier, size: Int = 15, color: Color = Color.Unspecified,
               lines: Int = Int.MAX_VALUE) {
    val whole = styled(text)
    if ('✓' !in whole.text) {
        Text(whole, modifier, color = color, fontSize = size.sp, fontFamily = Vazir,
            maxLines = lines, overflow = TextOverflow.Ellipsis)
        return
    }
    val drawn = buildAnnotatedString {
        var from = 0
        whole.text.forEachIndexed { i, c ->
            if (c == '✓') {
                append(whole.subSequence(from, i))
                appendInlineContent("tick", "✓")
                from = i + 1
            }
        }
        append(whole.subSequence(from, whole.length))
    }
    // The tick has the colour of its text
    val ink = if (color != Color.Unspecified) color else LocalContentColor.current
    Text(drawn, modifier, color = color, fontSize = size.sp, fontFamily = Vazir,
        maxLines = lines, overflow = TextOverflow.Ellipsis,
        inlineContent = mapOf("tick" to InlineTextContent(
            Placeholder(size.sp, size.sp, PlaceholderVerticalAlign.TextCenter)) { TickMark(ink, Modifier.fillMaxSize()) }))
}

// Excel file: a rounded sheet with a folded corner and an X
@Composable
private fun FileIcon() {
    val color = Accent
    Canvas(Modifier.size(width = 18.dp, height = 20.dp)) {
        // Drawn on an 18 x 20 grid
        val u = size.width / 18f
        val stroke = androidx.compose.ui.graphics.drawscope.Stroke(1.8.dp.toPx(),
            cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round)
        val sheet = androidx.compose.ui.graphics.Path().apply {
            moveTo(4f * u, 1f * u)
            lineTo(11f * u, 1f * u)
            lineTo(17f * u, 7f * u)
            lineTo(17f * u, 16f * u)
            quadraticBezierTo(17f * u, 19f * u, 14f * u, 19f * u)
            lineTo(4f * u, 19f * u)
            quadraticBezierTo(1f * u, 19f * u, 1f * u, 16f * u)
            lineTo(1f * u, 4f * u)
            quadraticBezierTo(1f * u, 1f * u, 4f * u, 1f * u)
            close()
            // The folded corner
            moveTo(11f * u, 1f * u)
            lineTo(11f * u, 5f * u)
            quadraticBezierTo(11f * u, 7f * u, 13f * u, 7f * u)
            lineTo(17f * u, 7f * u)
        }
        drawPath(sheet, color, style = stroke)
        drawLine(color, Offset(6f * u, 9.5f * u), Offset(12f * u, 15.5f * u), stroke.width, StrokeCap.Round)
        drawLine(color, Offset(12f * u, 9.5f * u), Offset(6f * u, 15.5f * u), stroke.width, StrokeCap.Round)
    }
}

// Two lines: long on top, shorter below, both ending at the right (not mirrored in RTL)
@Composable
private fun MenuIcon() = Canvas(Modifier.size(width = 22.dp, height = 12.dp)) {
    val w = 2.dp.toPx()
    drawLine(Ink, Offset(w / 2, w / 2), Offset(size.width - w / 2, w / 2), w, StrokeCap.Round)
    drawLine(Ink, Offset(size.width * 0.375f, size.height - w / 2), Offset(size.width - w / 2, size.height - w / 2), w, StrokeCap.Round)
}

// Class list: three rows, each with a dot on the right (the reading start in RTL)
@Composable
private fun ListIcon(color: Color = Ink) = Canvas(Modifier.size(22.dp)) {
    val w = 2.dp.toPx()
    listOf(0.22f, 0.5f, 0.78f).forEach {
        val y = size.height * it
        drawCircle(color, w * 0.8f, Offset(size.width - w, y))
        drawLine(color, Offset(w / 2, y), Offset(size.width * 0.68f, y), w, StrokeCap.Round)
    }
}

// Gradebook: an open book
@Composable
private fun GradeIcon(color: Color = Ink) = Canvas(Modifier.size(22.dp)) {
    val w = 2.dp.toPx()
    fun line(x1: Float, y1: Float, x2: Float, y2: Float) = drawLine(color,
        Offset(size.width * x1, size.height * y1), Offset(size.width * x2, size.height * y2), w, StrokeCap.Round)
    listOf(0.1f, 0.9f).forEach { x ->
        line(x, 0.15f, x, 0.75f)
        line(x, 0.15f, 0.5f, 0.3f)
        line(x, 0.75f, 0.5f, 0.9f)
    }
    line(0.5f, 0.3f, 0.5f, 0.9f)
}

// Class report: a clipboard with a bar chart, in thin lines so the bars stay apart
@Composable
private fun ReportIcon(color: Color = Ink) = Canvas(Modifier.size(22.dp)) {
    val u = size.width / 24f
    val w = 1.5.dp.toPx()
    fun line(x1: Float, y1: Float, x2: Float, y2: Float) =
        drawLine(color, Offset(x1 * u, y1 * u), Offset(x2 * u, y2 * u), w, StrokeCap.Round)
    // The board, open at the top where the clip sits
    line(8f, 4f, 4f, 4f); line(4f, 4f, 4f, 22f); line(4f, 22f, 20f, 22f); line(20f, 22f, 20f, 4f); line(20f, 4f, 16f, 4f)
    line(8f, 2f, 16f, 2f); line(16f, 2f, 16f, 6f); line(16f, 6f, 8f, 6f); line(8f, 6f, 8f, 2f)
    line(8f, 18f, 8f, 14f); line(12f, 18f, 12f, 10f); line(16f, 18f, 16f, 12f)
}

// Timetable grid; with a tick it stands for attendance
@Composable
private fun GridIcon(tick: Boolean, color: Color = Ink) = Canvas(Modifier.size(22.dp)) {
    fun line(x1: Float, y1: Float, x2: Float, y2: Float) = drawLine(color,
        Offset(size.width * x1, size.height * y1), Offset(size.width * x2, size.height * y2),
        2.dp.toPx(), StrokeCap.Round)
    line(0.1f, 0.15f, 0.9f, 0.15f); line(0.1f, 0.9f, 0.9f, 0.9f)
    line(0.1f, 0.15f, 0.1f, 0.9f); line(0.9f, 0.15f, 0.9f, 0.9f)
    if (tick) {
        line(0.29f, 0.52f, 0.45f, 0.69f); line(0.45f, 0.69f, 0.71f, 0.33f)
    } else {
        line(0.1f, 0.4f, 0.9f, 0.4f); line(0.5f, 0.4f, 0.5f, 0.9f)
    }
}

// The pages of the right menu as icon-only tabs: a rounded bar with the open page raised out of it
@Composable
private fun PageTabs(page: String, open: (String) -> Unit) {
    val outline = Line
    val shape = RoundedCornerShape(12.dp)
    Box(Modifier.fillMaxWidth().padding(top = 8.dp), Alignment.Center) {
        Row(Modifier.background(HeaderFill, shape).border(1.dp, outline, shape)) {
            listOf("schedule" to "برنامهٔ هفتگی", "calendar" to "تقویم درسی", "plan" to "طرح درس", "roster" to "لیست کلاسی",
                "attendance" to "حضور و غیاب", "barem" to "بارم‌بندی", "bank" to "بانک سوال", "grades" to "دفتر نمره").forEach { (id, title) ->
                val selected = page == id
                val tint = if (selected) Ink else Accent
                Box(
                    Modifier.size(width = 44.dp, height = 44.dp)
                        .then(if (selected) Modifier.background(ButtonFill, shape).border(1.dp, outline, shape) else Modifier)
                        .clip(shape)
                        .selectable(selected, role = Role.Tab) { if (!selected) open(id) }
                        // The name is only read out by screen readers
                        .semantics { contentDescription = title },
                    Alignment.Center
                ) {
                    when (id) {
                        "schedule" -> GridIcon(false, tint)
                        "plan" -> PlanIcon(tint)
                        "calendar" -> CalendarIcon(tint)
                        "roster" -> ListIcon(tint)
                        "grades" -> GradeIcon(tint)
                        "bank" -> BankIcon(tint)
                        "barem" -> BaremIcon(tint)
                        else -> GridIcon(true, tint)
                    }
                }
            }
        }
    }
}

// Set while a score sheet is open; true when it holds scores that are not saved yet
internal var unsavedScores: (() -> Boolean)? = null

@Composable
fun App(resumes: Int) {
    val context = LocalContext.current
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    var page by remember { mutableStateOf("") }
    // The page to go back to when the class list was opened from a link
    var rosterBack by remember { mutableStateOf("") }
    fun leaveRoster() { page = rosterBack; rosterBack = "" }
    // In a new school year, last year's lesson plans are copied to the archive
    LaunchedEffect(Unit) { runCatching { archiveLastYear(context) } }
    // The exam or student to show when the gradebook is opened from the recent list
    var target by remember { mutableStateOf<Recent?>(null) }
    // Unsaved edits of each class stay here while the app is running
    val drafts = remember { mutableMapOf<String, ClassList>() }
    val history = remember { History() }

    // From the home page, go straight to attendance of the lesson in progress, once per lesson
    LaunchedEffect(resumes) {
        val lesson = currentLesson(context) ?: return@LaunchedEffect
        val prefs = store(context)
        if (page.isNotEmpty() || prefs.getString("autoLesson", "") == lesson.id) return@LaunchedEffect
        prefs.edit().putString("school", lesson.school)
            .putString("className:${lesson.school}", lesson.className)
            .putString("autoLesson", lesson.id).apply()
        page = "attendance"
    }

    if (page.isNotEmpty()) {
        BackHandler { if (page == "roster") leaveRoster() else page = "" }
        // The status and navigation bars take the page color while a page is open
        val window = (context as Activity).window
        DisposableEffect(Unit) {
            val status = window.statusBarColor
            val navigation = window.navigationBarColor
            window.statusBarColor = PageBg.toArgb()
            window.navigationBarColor = PageBg.toArgb()
            onDispose {
                window.statusBarColor = status
                window.navigationBarColor = navigation
            }
        }
        Surface(Modifier.fillMaxSize(), color = PageBg, contentColor = Ink) {
            Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                var waiting by remember { mutableStateOf<String?>(null) }
                fun switchTo(next: String) {
                    rosterBack = ""
                    target = null
                    page = next
                }
                if (!(page == "roster" && rosterTyping) && !(page == "plan" && planTyping)) PageTabs(page) { next ->
                    if (unsavedScores?.invoke() == true) waiting = next else switchTo(next)
                }
                waiting?.let { next ->
                    AlertDialog(
                        onDismissRequest = { waiting = null },
                        text = { T("نمره‌ها ثبت نشده‌اند. به صفحهٔ دیگر می‌روید؟") },
                        confirmButton = { SaveButton(label = "بله") { waiting = null; switchTo(next) } },
                        dismissButton = { CancelButton { waiting = null } }
                    )
                }
                Box(Modifier.weight(1f)) {
                    when (page) {
                        "schedule" -> Schedule(drafts, history) { page = "" }
                        "plan" -> LessonPlan(drafts, history, { switchTo("calendar") }) { page = "" }
                        "calendar" -> ClassCalendar(drafts, history, { switchTo("plan") }, { switchTo("attendance") }) { page = "" }
                        "bank" -> QuestionBank { page = "" }
                        "barem" -> Barem { page = "" }
                    "roster" -> Roster(drafts, history) { leaveRoster() }
                        "grades" -> Gradebook(drafts, history, { rosterBack = "grades"; page = "roster" },
                            target, { target = null }) { page = "" }
                        else -> Attendance(drafts, history, { rosterBack = page; page = "roster" }) { page = "" }
                    }
                }
            }
        }
        return
    }
    BackHandler(drawer.isOpen) { scope.launch { drawer.close() } }
    // In RTL the drawer slides in from the right
    ModalNavigationDrawer(drawerState = drawer, drawerContent = {
        ModalDrawerSheet {
            T("کلاس+", Modifier.padding(20.dp), 22, Accent)
            NavigationDrawerItem(
                icon = { GridIcon(false) }, label = { T("برنامهٔ هفتگی") }, selected = false,
                onClick = { page = "schedule" }
            )
            NavigationDrawerItem(
                icon = { CalendarIcon() }, label = { T("تقویم درسی") }, selected = false,
                onClick = { page = "calendar" }
            )
            NavigationDrawerItem(
                icon = { PlanIcon() }, label = { T("طرح درس") }, selected = false,
                onClick = { page = "plan" }
            )
            NavigationDrawerItem(
                icon = { ListIcon() }, label = { T("لیست کلاسی") }, selected = false,
                // The drawer stays open underneath, so closing the page returns to the menu
                onClick = { page = "roster" }
            )
            NavigationDrawerItem(
                icon = { GridIcon(true) }, label = { T("حضور و غیاب") }, selected = false,
                onClick = { page = "attendance" }
            )
            NavigationDrawerItem(
                icon = { BaremIcon() }, label = { T("بارم‌بندی") }, selected = false,
                onClick = { page = "barem" }
            )
            NavigationDrawerItem(
                icon = { BankIcon() }, label = { T("بانک سوال") }, selected = false,
                onClick = { page = "bank" }
            )
            NavigationDrawerItem(
                icon = { GradeIcon() }, label = { T("دفتر نمره") }, selected = false,
                onClick = { page = "grades" }
            )
            var report by remember { mutableStateOf(false) }
            if (report) ClassReport { report = false }
            NavigationDrawerItem(
                icon = { ReportIcon() }, label = { T("گزارش کلاس") }, selected = false,
                onClick = { report = true }
            )
            HorizontalDivider(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), 0.5.dp, SoftLine)
            // 16 dp: the same right edge as the menu icons above
            T("موارد اخیر", Modifier.padding(start = 16.dp, end = 28.dp, top = 4.dp, bottom = 4.dp), 12, Accent)
            RecentList(Modifier.weight(1f)) { recent ->
                // The pages show the saved school and class, so choose the entry's first
                if (recent.school.isNotEmpty()) {
                    val editor = store(context).edit().putString("school", recent.school)
                    if (recent.className.isNotEmpty())
                        editor.putString("className:${recent.school}", recent.className)
                    editor.apply()
                }
                rosterBack = ""
                val grades = recent.page == "exam" || recent.page == "student"
                target = if (grades) recent else null
                page = if (grades) "grades" else recent.page
            }
        }
    }) {
        Box(Modifier.fillMaxSize().safeDrawingPadding()) {
            Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton({ scope.launch { drawer.open() } }) { MenuIcon() }
                T("کلاس+", Modifier.weight(1f).wrapContentWidth(), 20)
                var menu by remember { mutableStateOf(false) }
                var settings by rememberSaveable { mutableStateOf(false) }
                var help by remember { mutableStateOf(false) }
                var about by remember { mutableStateOf(false) }
                // Kept outside the menu, so it is still there when the file window returns
                val backup = rememberBackupActions()
                if (help) InfoDialog("راهنما", listOf(
                    "برنامهٔ هفتگی: دکمهٔ «افزودن پنجشنبه» زیر جدول، با یک لمس آن را اضافه می‌کند. برای حذف، انگشت را روی «پنجشنبه» نگه دارید.",
                    "دفتر نمره: روی اسم دانش‌آموز بزنید تا بارم‌زنی، دوربین و گالری باز شود.",
                    "بارم‌ها: نگه داشتن دکمه آن را ویرایش می‌کند.",
                    "بارم واردشده: برای حذف، روی آن نگه دارید.",
                    "جمع بارم: برای کپی، روی آن نگه دارید.",
                    "آمار: آیکون نمودار کنار هر آزمون.",
                    "پیشرفت: برگهٔ «دانش‌آموزان»، سپس نام دانش‌آموز.",
                    "لیست کلاسی: برای حذف دانش‌آموز، در حالت ویرایش، شمارهٔ ردیف را نگه دارید."), bullets = true, section = "شروع سال تحصیلی" to listOf(
                    "در تنظیمات، اول سال را با فلش‌ها انتخاب کنید، بعد تاریخ شروع را از ۱ شهریور تا ۱۵ مهر تعیین کنید.",
                    "پیش‌فرض همهٔ سال‌ها اول مهر است و تغییر هر سال فقط روی همان سال اثر دارد.",
                    "تاریخ را پیش از شروع کلاس‌ها تنظیم کنید. اگر بعداً عوضش کنید، جلسه‌های ثبت‌شده به سال دیگری منتقل می‌شوند، ولی تیک‌های طرح درس همراهشان جابه‌جا نمی‌شوند.",
                    "با شروع از شهریور، جدول «شهریور» پیش از مهر فقط برای همان سال اضافه می‌شود. می‌توانید مرور پایه را در آن بنویسید؛ برای خانهٔ خالی، درس طبق پیشرفت کلاس پیشنهاد می‌شود. هنگام خروجی PDF طرح، می‌توانید انتخاب کنید که این جدول هم باشد یا نه.",
                    "زنگ دو هفته یک‌بار: در برنامهٔ هفتگی روی زنگ بزنید، «یک‌درمیان» و اولین جلسه را انتخاب کنید. برای جابه‌جا کردن نوبت (مثلاً بعد از تعطیلی)، در تقویم درسی روزی از همان هفته را انتخاب کنید."), more = "آرشیو طرح درس" to listOf(
                    "دکمهٔ «آرشیو طرح درس» بالای صفحهٔ طرح درس است و دو بخش دارد: «سال‌ها» و «کنار گذاشته‌ها».",
                    "سال‌ها: در سال تحصیلی جدید، طرح درس و تیک‌های سال قبلِ کلاس‌هایی که تیک داشته‌اند خودکار بایگانی می‌شود. با «بایگانی همین حالا» از همهٔ کلاس‌ها نسخهٔ امسال گرفته می‌شود و نسخهٔ قبلیِ همین سال جایگزین می‌شود.",
                    "کنار گذاشته‌ها: هیچ طرحی خودکار به این بخش نمی‌رود. طرح را از فهرست طرح‌ها انتخاب کنید و آیکون آرشیو کنار آن را بزنید.",
                    "کلاس‌هایی که از طرح کنار گذاشته استفاده می‌کردند، موقتاً بدون طرح می‌شوند. با «برگرداندن»، طرح و اتصال کلاس‌ها برمی‌گردد و تیک‌ها هم سر جایشان‌اند.",
                    "آیکون سطل طرح را حذف می‌کند و به آرشیو نمی‌برد.",
                    "برای هر نسخه: مشاهده، خروجی PDF و اکسل، «کپی برای امسال» و حذف. فهرست را با سال و نام درس محدود کنید.",
                    "فایل اکسل دوباره قابل بارگذاری است؛ تیک‌ها و جدول شهریور هنگام بارگذاری منتقل نمی‌شوند.",
                    "طرح‌های روزانه در آرشیو می‌مانند، ولی در PDF و اکسل آرشیو نمی‌آیند.")) { help = false }
                if (about) InfoDialog("دربارهٔ برنامه", listOf("ClassPlus",
                    "نسخه: " + context.packageManager.getPackageInfo(context.packageName, 0).versionName)) { about = false }
                Box {
                    TextButton({ menu = true }) { T("⋮", size = 24, color = Ink) }
                    // As on a 720 x 1600 screenshot: a fixed width; the height grows with the items up to a maximum
                    val screen = LocalConfiguration.current
                    DropdownMenu(menu, { menu = false },
                        Modifier.width((screen.screenWidthDp * 0.535f).dp).heightIn(max = (screen.screenHeightDp * 0.53f).dp)) {
                        // New items go above this one; settings stays at the bottom
                        val last = ClassDb.get(context).dao().setting("lastBackup")
                        MenuItem(icon = MenuGlyph.SAVE, text = {
                            Column {
                                T("تهیهٔ پشتیبان")
                                T("آخرین: " + (last?.let { showDate(it) } ?: "هنوز گرفته نشده"), size = 11, color = Accent)
                            }
                        }, onClick = { menu = false; backup.save() })
                        MenuItem(icon = MenuGlyph.LOAD, text = { T("بازیابی پشتیبان") }, onClick = { menu = false; backup.load() })
                        HorizontalDivider(Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
                        MenuItem(icon = MenuGlyph.HELP, text = { T("راهنما") }, onClick = { menu = false; help = true })
                        MenuItem(icon = MenuGlyph.ABOUT, text = { T("دربارهٔ برنامه") }, onClick = { menu = false; about = true })
                        Box(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp), Alignment.CenterEnd) {
                            SettingsButton { menu = false; settings = true }
                        }
                    }
                }
                if (settings) SettingsDialog { settings = false }
            }
        }
    }
}

@Composable
private fun InfoDialog(title: String, lines: List<String>, bullets: Boolean = false,
                       section: Pair<String, List<String>>? = null, more: Pair<String, List<String>>? = null,
                       close: () -> Unit) = AlertDialog(
    onDismissRequest = close,
    title = { T(title, size = 17) },
    text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            @Composable
            fun line(text: String) =
                // A wrapped line starts under the text, not under the bullet
                Row(Modifier.padding(vertical = 4.dp)) {
                    if (bullets) T("•", Modifier.padding(end = 8.dp), color = Accent)
                    T(text, Modifier.weight(1f))
                }
            lines.forEach { line(it) }
            // A part of its own, under a heading
            listOfNotNull(section, more).forEach { (heading, items) ->
                HorizontalDivider(Modifier.padding(vertical = 8.dp), 0.5.dp, SoftLine)
                T(heading, color = Accent)
                items.forEach { line(it) }
            }
        }
    },
    confirmButton = { TextButton(close) { T("بستن") } })

// An outlined six-tooth gear in a grey circle; follows the light or dark look, not the accent colour
@Composable
private fun SettingsButton(onClick: () -> Unit) {
    val fill = if (Look.light) ButtonFill else Color(0xFF343434)
    val edge = if (Look.light) Line else Color(0xFF4A4A4A)
    val ink = if (Look.light) Ink else Color(0xFFF1F0EE)
    Canvas(Modifier.size(40.dp).clip(CircleShape).background(fill)
            .clickable(onClick = onClick).semantics { contentDescription = "تنظیمات" }) {
        val unit = size.minDimension / 40f
        drawCircle(edge, size.minDimension / 2 - unit / 2,
            style = androidx.compose.ui.graphics.drawscope.Stroke(unit))
        fun at(radius: Float, degrees: Int): Offset {
            val angle = Math.toRadians(degrees.toDouble())
            return center + Offset(kotlin.math.cos(angle).toFloat(), kotlin.math.sin(angle).toFloat()) * (radius * unit)
        }
        val gear = androidx.compose.ui.graphics.Path()
        // Teeth at the top, the bottom and on both sides of each
        for (i in 0 until 6) {
            val a = i * 60 + 30
            val start = at(6.9f, a - 23)
            if (i == 0) gear.moveTo(start.x, start.y)
            listOf(at(9.2f, a - 15), at(9.2f, a + 15), at(6.9f, a + 23)).forEach { gear.lineTo(it.x, it.y) }
            // The hollow between two teeth
            val bend = at(6.3f, a + 30)
            val next = at(6.9f, a + 37)
            gear.quadraticBezierTo(bend.x, bend.y, next.x, next.y)
        }
        gear.close()
        val line = androidx.compose.ui.graphics.drawscope.Stroke(1.8f * unit,
            join = androidx.compose.ui.graphics.StrokeJoin.Round,
            pathEffect = androidx.compose.ui.graphics.PathEffect.cornerPathEffect(1.4f * unit))
        drawPath(gear, ink, style = line)
        drawCircle(ink, 2.8f * unit, style = line)
    }
}

// A tap on a calendar applies it at once
@Composable
private fun SettingsDialog(close: () -> Unit) {
    val context = LocalContext.current
    var photoList by remember { mutableStateOf(false) }
    var look by rememberSaveable { mutableStateOf(false) }
    if (look) LookDialog { look = false }
    if (photoList) ExamPhotosDialog { photoList = false }
    var lock by remember { mutableStateOf(false) }
    if (lock) LockDialog { lock = false }
    var fonts by remember { mutableStateOf(false) }
    if (fonts) FontsDialog { fonts = false }
    AlertDialog(
        onDismissRequest = close,
        title = { T("تنظیمات", size = 17) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                T("تقویم", size = 13, color = Accent)
                listOf(false to "شمسی", true to "میلادی").forEach { (value, label) ->
                    Row(Modifier.fillMaxWidth().clickable { CalendarChoice.choose(context, value) },
                        verticalAlignment = Alignment.CenterVertically) {
                        RadioDot(CalendarChoice.gregorian == value) { CalendarChoice.choose(context, value) }
                        T(label)
                    }
                }
                HorizontalDivider(Modifier.padding(vertical = 8.dp), 0.5.dp, SoftLine)
                YearStartSetting()
                HorizontalDivider(Modifier.padding(vertical = 8.dp), 0.5.dp, SoftLine)
                T("درجهٔ لرزش", size = 13, color = Accent)
                val control = remember { Buzzer.hasStrengthControl(context) }
                T(if (control) "گوشی شما کنترل شدت لرزش دارد." else "گوشی شما کنترل شدت ندارد؛ فقط مدت لرزش فرق می‌کند.",
                    size = 11, color = Color.Gray)
                var vibration by remember { mutableStateOf(Buzzer.level(context)) }
                fun vibrate(level: Int) {
                    vibration = level
                    Buzzer.setLevel(context, level)
                    Buzzer(context).tap() // a sample of the chosen strength
                }
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(24.dp)) {
                    Buzzer.levelNames.forEachIndexed { i, label ->
                        Row(Modifier.clickable { vibrate(i) }, verticalAlignment = Alignment.CenterVertically) {
                            RadioDot(vibration == i) { vibrate(i) }
                            T(label)
                        }
                    }
                }
                HorizontalDivider(Modifier.padding(vertical = 8.dp), 0.5.dp, SoftLine)
                TextButton({ fonts = true }, contentPadding = PaddingValues(vertical = 8.dp)) { T("فونت‌های خروجی") }
                TextButton({ lock = true }, contentPadding = PaddingValues(vertical = 8.dp)) { T("ورود با رمز") }
                TextButton({ photoList = true }, contentPadding = PaddingValues(vertical = 8.dp)) { T("حذف عکس‌های یک آزمون") }
                TextButton({ look = true }, contentPadding = PaddingValues(vertical = 8.dp)) {
                    PaletteIcon()
                    Spacer(Modifier.width(8.dp))
                    T("نمای برنامه")
                }
            }
        },
        confirmButton = { CancelButton(close) }
    )
}

// The chosen school and class, saved between runs
class Selection(private val context: Context, private val drafts: MutableMap<String, ClassList>,
                private val history: History) {
    var schools by mutableStateOf(loadNames(context, "schools"))
    var school by mutableStateOf(loadSelected(context, "school"))
    var classes by mutableStateOf(openSchool(context, school))
    var className by mutableStateOf(loadSelected(context, "className:$school"))

    fun chooseSchool(item: String) {
        if (item !in schools) schools = schools + item
        school = item
        saveNames(context, "schools", schools, "school", item)
        classes = openSchool(context, item)
        className = loadSelected(context, "className:$item")
    }

    fun chooseClass(item: String) {
        if (item !in classes) classes = classes + item
        className = item
        saveNames(context, "classes:$school", classes, "className:$school", item)
    }

    // Moves a saved value to a new key, or removes it when "to" is null
    private fun move(from: String, to: String?) {
        val prefs = store(context)
        val value = prefs.getString(from, null) ?: return
        val editor = prefs.edit().remove(from)
        if (to != null) editor.putString(to, value)
        editor.apply()
    }

    // Students, exams and unsaved edits follow their class
    private fun moveClass(fromSchool: String, from: String, toSchool: String?, to: String) {
        val old = studentsKey(fromSchool, from)
        val new = toSchool?.let { studentsKey(it, to) }
        moveClassData(context, fromSchool, from, toSchool, to)
        moveSubjects(context, fromSchool, from, toSchool, to)
        // A renamed school moves its timetables as a whole
        if (toSchool == fromSchool) renameInWeeks(context, fromSchool, from, to)
        else if (toSchool == null) renameInWeeks(context, fromSchool, from, null)
        if (toSchool != null) moveLogs(context, fromSchool, from, toSchool, to)
        moveRecents(context, fromSchool, from, toSchool, to)
        val draft = drafts.remove(old)
        if (draft != null && new != null) drafts[new] = draft.also { it.key = new }
    }

    fun renameSchool(old: String, new: String): Boolean {
        val changed = applySchoolName(old, new)
        if (changed && old != new) history.add { s, forward ->
            if (forward) s.applySchoolName(old, new) else s.applySchoolName(new, old)
        }
        return changed
    }

    private fun applySchoolName(old: String, new: String): Boolean {
        if (new == old) return true
        if (new in schools) return false
        loadNames(context, "classes:$old").forEach { moveClass(old, it, new, it) }
        moveSchoolSchedules(context, old, new)
        renameBankSchool(context, old, new)
        // Including the records of classes deleted earlier
        moveLogs(context, old, null, new, null)
        moveRecents(context, old, "", new, "")
        move("classes:$old", "classes:$new")
        move("className:$old", "className:$new")
        schools = schools.map { if (it == old) new else it }
        if (school == old) school = new
        saveNames(context, "schools", schools, "school", school)
        return true
    }

    fun deleteSchool(item: String) {
        history.clear()
        loadNames(context, "classes:$item").forEach { moveClass(item, it, null, it) }
        moveSchoolSchedules(context, item, null)
        moveRecents(context, item, "", null, "")
        move("classes:$item", null)
        move("className:$item", null)
        schools = schools - item
        if (school == item) {
            school = ""
            classes = emptyList()
            className = ""
        }
        saveNames(context, "schools", schools, "school", school)
    }

    fun renameClass(old: String, new: String): Boolean {
        val owner = school
        val changed = applyClassName(owner, old, new)
        if (changed && old != new) history.add { s, forward ->
            if (forward) s.applyClassName(owner, old, new) else s.applyClassName(owner, new, old)
        }
        return changed
    }

    private fun applyClassName(owner: String, old: String, new: String): Boolean {
        if (new == old) return true
        val list = loadNames(context, "classes:$owner")
        if (new in list) return false
        moveClass(owner, old, owner, new)
        renameBankClass(context, owner, old, new)
        val renamed = list.map { if (it == old) new else it }
        var selected = loadSelected(context, "className:$owner")
        if (selected == old) selected = new
        saveNames(context, "classes:$owner", renamed, "className:$owner", selected)
        if (owner == school) {
            classes = renamed
            className = selected
        }
        return true
    }

    fun deleteClass(item: String) {
        history.clear()
        moveClass(school, item, null, item)
        classes = classes - item
        if (className == item) className = ""
        saveNames(context, "classes:$school", classes, "className:$school", className)
    }
}

class ClassList(var key: String, saved: List<Student>) {
    val rows = mutableStateListOf<Student>().apply { addAll(saved.ifEmpty { listOf(Student()) }) }
    var locked by mutableStateOf(saved.isNotEmpty())

    // Undo/redo of the table since it was last saved
    val past = mutableStateListOf<List<Student>>()
    val future = mutableStateListOf<List<Student>>()
    private var lastCell: String? = null

    // Call before a change; typing on in the same cell stays one step
    fun record(cell: String? = null) {
        if (cell == null || cell != lastCell) past.add(rows.toList())
        lastCell = cell
        future.clear()
    }

    fun undo() = step(past, future)
    fun redo() = step(future, past)
    fun forget() { past.clear(); future.clear(); lastCell = null }

    private fun step(from: MutableList<List<Student>>, to: MutableList<List<Student>>) {
        if (from.isEmpty()) return
        to.add(rows.toList())
        rows.clear()
        rows.addAll(from.removeAt(from.lastIndex))
        lastCell = null
    }
}

// True while a cell of the class list is being typed in, so only the table stays on screen
private var rosterTyping by mutableStateOf(false)

// Asks the window itself, because the insets may be used up before they reach Compose
@Composable
private fun keyboardShown(): Boolean {
    val view = LocalView.current
    var shown by remember { mutableStateOf(false) }
    DisposableEffect(view) {
        val listener = ViewTreeObserver.OnGlobalLayoutListener {
            shown = ViewCompat.getRootWindowInsets(view)?.isVisible(WindowInsetsCompat.Type.ime()) == true
        }
        view.viewTreeObserver.addOnGlobalLayoutListener(listener)
        onDispose { view.viewTreeObserver.removeOnGlobalLayoutListener(listener) }
    }
    return shown
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Roster(drafts: MutableMap<String, ClassList>, history: History, close: () -> Unit) {
    val context = LocalContext.current
    var tab by remember { mutableStateOf(0) }
    fun toast(m: String) = Toast.makeText(context, m, Toast.LENGTH_LONG).show()

    val selection = remember { Selection(context, drafts, history) }
    val school = selection.school
    val className = selection.className
    LaunchedEffect(school, className) { addRecent(context, Recent("roster", school, className)) }

    val current = remember(school, className) {
        if (school.isEmpty() || className.isEmpty()) null
        else studentsKey(school, className).let { key ->
            drafts.getOrPut(key) { ClassList(key, openClass(context, key)) }
        }
    }
    val rows = current?.rows ?: mutableListOf()
    var noCode by remember { mutableStateOf(store(context).getString("noCode", "") == "1") }
    fun useNoCode(on: Boolean) {
        noCode = on
        store(context).edit().putString("noCode", if (on) "1" else "").apply()
    }
    val locked = current?.locked ?: true
    fun setLocked(value: Boolean) { current?.locked = value }

    // Puts the file's students in the list; nothing is saved until the tick is pressed
    fun addImported(found: List<Student>, replace: Boolean) {
        current?.record()
        if (replace) rows.clear()
        val codes = rows.map { it.code }.toSet()
        val new = found.filter { it.code.isBlank() || it.code !in codes }
        rows.removeAll { it.isBlank }
        rows.addAll(new)
        setLocked(false)
        tab = 0
        toast("${faNumber(new.size)} دانش‌آموز ${if (replace) "جایگزین" else "اضافه"} شد. بررسی کنید و ثبت را بزنید.")
    }
    // The students of a file waiting for the choice between replacing and adding
    var imported by remember(school, className) { mutableStateOf<List<Student>?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val found = runCatching { importXlsx(context, uri) }.getOrNull()
        if (found.isNullOrEmpty()) toast("فایل خوانده نشد یا داده‌ای نداشت.")
        else if (rows.all { it.isBlank }) addImported(found, false)
        else imported = found
    }
    imported?.let { found ->
        AlertDialog(
            onDismissRequest = { imported = null },
            text = {
                // Right to left, so all three lines start at the right edge
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.Start) {
                        T("این کلاس از قبل لیست دارد.")
                        Spacer(Modifier.height(8.dp))
                        val flush = PaddingValues(0.dp)
                        TextButton({ imported = null; addImported(found, true) }, contentPadding = flush) { T("جایگزین لیست فعلی شود.") }
                        TextButton({ imported = null; addImported(found, false) }, contentPadding = flush) { T("به لیست فعلی اضافه شود.") }
                    }
                }
            },
            confirmButton = { CancelButton { imported = null } }
        )
    }

    var cellFocused by remember { mutableStateOf(false) }
    val rosterFocus = LocalFocusManager.current
    // The row waiting for the delete question
    var removing by remember(school, className) { mutableStateOf<Int?>(null) }
    removing?.let { i ->
        val s = rows.getOrNull(i)
        if (s != null && current != null) {
            val name = "${s.first} ${s.last}".trim()
            ConfirmDialog("ردیف ${faNumber(i + 1)}" + (if (name.isEmpty()) "" else "، $name،") + " حذف شود؟",
                { removing = null }) {
                rosterFocus.clearFocus()
                current.record()
                rows.removeAt(i)
            }
        }
    }
    val keyboard = keyboardShown()
    val typing = keyboard && cellFocused && tab == 0 && current != null
    SideEffect { rosterTyping = typing }
    DisposableEffect(Unit) { onDispose { rosterTyping = false } }

    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        if (!typing) Row(verticalAlignment = Alignment.CenterVertically) {
            T("لیست کلاسی", Modifier.weight(1f).padding(16.dp), 19)
        }
        if (!typing) {
            PickerBox(selection.schools, school, "نام مدرسه", "افزودن مدرسه...",
                selection::renameSchool, selection::deleteSchool) { selection.chooseSchool(it) }
            // A class belongs to a school, so this box appears once a school is chosen
            if (school.isNotEmpty()) key(school) {
                PickerBox(selection.classes, className, "نام کلاس", "افزودن کلاس...",
                    selection::renameClass, selection::deleteClass) { selection.chooseClass(it) }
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
        }
        if (current == null) {
            Box(Modifier.weight(1f).fillMaxWidth().padding(24.dp), Alignment.Center) {
                T("ابتدا مدرسه و کلاس را انتخاب کنید.", color = Accent)
            }
        } else if (tab == 1) {
            Column(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp, vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                T("ستون‌های فایل:", Modifier.padding(bottom = 8.dp))
                // A small sample of the sheet, in the order a right-to-left sheet shows it
                listOf(listOf("کد ملی", "نام", "نام خانوادگی"), listOf("۱۰ رقم", "علی", "رضایی")).forEachIndexed { r, cells ->
                    Row(Modifier.fillMaxWidth().height(34.dp).tableCorners(r == 0, r == 1)) {
                        cells.forEach { Cell(1f, if (r == 0) HeaderFill else Color.Transparent) { T(it, size = 13) } }
                    }
                }
                T("ردیف عنوان اختیاری است.", Modifier.padding(top = 16.dp))
                Button({
                    picker.launch(arrayOf("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "application/octet-stream"))
                }, Modifier.fillMaxWidth().padding(top = 8.dp).height(48.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = ButtonFill, contentColor = Ink)) {
                    FileIcon()
                    Spacer(Modifier.width(10.dp))
                    T("باز کردن فایل اکسل", size = 17)
                }
            }
        } else {
            if (!typing) BoxWithConstraints(Modifier.fillMaxWidth().height(44.dp)
                    .toggleable(noCode, role = Role.Checkbox, onValueChange = { useNoCode(it) })) {
                // The box is centred over the row-number column: same weights as the table, 8 dp at each side.
                // Its start is 8 dp + half the column - half of the 16 dp box.
                val column = (maxWidth - 16.dp) * (0.6f / if (noCode) 2.9f else 4.4f)
                Row(Modifier.fillMaxHeight().padding(start = column / 2), verticalAlignment = Alignment.CenterVertically) {
                    TickBox(noCode)
                    Spacer(Modifier.width(10.dp))
                    T("بدون کد ملی", size = 13)
                }
            }
            Row(Modifier.padding(horizontal = 8.dp).padding(top = 4.dp).height(44.dp).tableCorners(true, rows.isEmpty()).background(HeaderFill)) {
                Cell(0.6f) { T("ردیف", size = 13) }
                if (!noCode) Cell(1.5f) { T("کد ملی", size = 13) }
                Cell(1f) { T("نام", size = 13) }
                Cell(1.3f) { T("نام خانوادگی", size = 13) }
            }
            LazyColumn(Modifier.weight(1f).padding(horizontal = 8.dp).onFocusChanged { cellFocused = it.hasFocus }) {
                itemsIndexed(rows) { i, s ->
                    // The whole row takes the theme colour while its delete question is open
                    val marked = removing == i
                    val fill = if (marked) Accent else Color.Transparent
                    val ink = if (!marked) Ink else if (Accent.luminance() > 0.3f) Color.Black else Color.White
                    Row(Modifier.height(48.dp).tableCorners(false, i == rows.lastIndex)) {
                        Cell(0.6f, fill,
                            if (locked) Modifier else Modifier.combinedClickable(
                                onLongClickLabel = "حذف ردیف", onLongClick = { removing = i }, onClick = {})
                        ) { T(faNumber(i + 1), color = ink) }
                        if (!noCode) Cell(1.5f, fill) {
                            Input(s.nationalCode, locked, KeyboardType.Number, ink) { v ->
                                val code = latinDigits(v).filter { it.isDigit() }.take(10)
                                if (code != s.nationalCode) { current.record("$i:code"); rows[i] = s.copy(code = code) }
                            }
                        }
                        Cell(1f, fill) { Input(s.first, locked, color = ink) { current.record("$i:first"); rows[i] = s.copy(first = it) } }
                        Cell(1.3f, fill) { Input(s.last, locked, color = ink) { current.record("$i:last"); rows[i] = s.copy(last = it) } }
                    }
                }
                if (!locked) item {
                    Box(Modifier.fillMaxWidth().padding(12.dp), Alignment.Center) {
                        // Undo on the left and redo on the right of the plus, also in the RTL layout
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            Row(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
                                ArrowButton(false, current.past.isNotEmpty()) { current.undo() }
                                CircleButton(true, "افزودن ردیف", { current.record(); rows.add(Student()) }) { plusIcon(it) }
                                ArrowButton(true, current.future.isNotEmpty()) { current.redo() }
                            }
                        }
                    }
                }
            }
        }
        // Fixed bottom bar; in RTL the first item sits at the bottom right
        // Stays above the keyboard while typing, with less padding to leave room for the list
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = if (typing) 4.dp else 12.dp), Arrangement.spacedBy(10.dp)) {
            Pill("بستن", Modifier.weight(1f), onClick = close)
            if (tab == 0 && current != null) {
                IconPill(true, Modifier.weight(1f), !locked) {
                    var list = rows.filterNot { it.isBlank }
                    if (noCode) {
                        // A re-imported student without a code keeps the made-up one stored for that name
                        val old = load(context, current.key).filter { it.code.startsWith("~") }.toMutableList()
                        old.removeAll { o -> list.any { it.code == o.code } }
                        list = list.map { s ->
                            if (s.code.isNotBlank()) s else {
                                val same = old.firstOrNull { it.first == s.first && it.last == s.last }
                                if (same != null) old.remove(same)
                                s.copy(code = same?.code ?: s.saved.takeIf { it.startsWith("~") } ?: madeUpCode())
                            }
                        }
                    }
                    val bad = list.indexOfFirst {
                        (!noCode && it.nationalCode.length != 10) || it.first.isBlank() || it.last.isBlank()
                    }
                    val repeated = list.map { it.code }.distinct().size != list.size
                    when {
                        list.isEmpty() -> toast("هیچ دانش‌آموزی وارد نشده.")
                        bad >= 0 -> toast("ردیف ${faNumber(bad + 1)} کامل نیست" + if (noCode) "." else " (کد ملی باید ۱۰ رقم باشد).")
                        repeated -> toast("کد ملی تکراری وجود دارد.")
                        else -> {
                            rows.clear(); rows.addAll(list)
                            save(context, current.key, list); rows.clear(); rows.addAll(list.map { it.copy(saved = it.code) }); current.forget(); setLocked(true); rosterFocus.clearFocus(); toast("ثبت شد.")
                        }
                    }
                }
                Pill("ویرایش", Modifier.weight(1f), locked) { setLocked(false) }
            }
        }
    }
}

// Expandable box for choosing or adding a name (high school, class)
// The one picker list that is open, so opening a list closes any other
internal object OpenPicker {
    var current by mutableStateOf<Any?>(null)
}

// A hint sitting on the top right of a box's border, like the one of the password box
@Composable
internal fun BoxScope.FloatingHint(text: String, background: Color = PageBg) {
    T(text, Modifier.align(Alignment.TopStart).padding(start = 16.dp)
        .layout { m, c ->
            val label = m.measure(c.copy(minWidth = 0, minHeight = 0))
            layout(label.width, label.height) { label.place(0, -label.height / 2) }
        }.background(background).padding(horizontal = 4.dp), 11, Accent)
}

@Composable
internal fun PickerBox(names: List<String>, selected: String, title: String, addLabel: String,
                      onRename: (String, String) -> Boolean, onDelete: (String) -> Unit, editable: Boolean = false, types: List<String> = emptyList(),
                      onChoose: (String) -> Unit) {
    val focus = LocalFocusManager.current
    val me = remember { Any() }
    val expanded = OpenPicker.current === me
    var adding by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var type by remember { mutableStateOf(types.firstOrNull() ?: "") }
    var renaming by remember { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf<String?>(null) }

    renaming?.let { item -> NameDialog(item, { renaming = null }) { onRename(item, it) } }
    deleting?.let { item ->
        ConfirmDialog("«$item» با همهٔ لیست‌ها و نمره‌هایش حذف شود؟", { deleting = null }) { onDelete(item) }
    }

    fun endAdding() { adding = false; name = ""; focus.clearFocus() }
    fun collapse() { OpenPicker.current = null; endAdding() }
    fun choose(item: String) {
        onChoose(item)
        collapse()
    }
    fun add() {
        val item = name.trim()
        if (item.isEmpty()) return
        choose(if (type.isEmpty() || item.startsWith("$type ")) item else "$type $item")
    }

    // Closed because another list opened: what was being added is dropped
    LaunchedEffect(expanded) { if (!expanded) { adding = false; name = "" } }

    BackHandler(expanded) { collapse() }
    // The name of the box moves to its border once it is open or filled
    val raised = expanded || selected.isNotEmpty()
    Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(top = 4.dp, bottom = 8.dp)) {
    Column(Modifier.fillMaxWidth()
        .clip(RoundedCornerShape(16.dp)).border(0.5.dp, SoftLine, RoundedCornerShape(16.dp))) {
        Row(Modifier.fillMaxWidth().clickable { if (expanded) collapse() else OpenPicker.current = me }.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically) {
            T(if (raised) selected else selected.ifEmpty { title }, Modifier.weight(1f))
            T(if (expanded) "▲" else "▼", size = 11, color = Accent)
        }
        if (expanded) {
            HorizontalDivider(thickness = 0.5.dp, color = SoftLine)
            // Scrolls when there are many schools, so the add button stays reachable
            Column(Modifier.heightIn(max = 192.dp).verticalScroll(rememberScrollState())) {
                names.forEach { item ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        T(item, Modifier.weight(1f).clickable { choose(item) }.padding(14.dp))
                        if (editable) {
                            EditButton { renaming = item }
                            TrashButton { deleting = item }
                        }
                    }
                }
            }
            if (!editable) {
                if (names.isEmpty()) T("از «برنامهٔ هفتگی» اضافه کنید.", Modifier.padding(14.dp), 13, Accent)
            } else {
                if (adding) {
                    val requester = remember { FocusRequester() }
                    LaunchedEffect(Unit) { requester.requestFocus() }
                    if (types.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), Arrangement.spacedBy(20.dp)) {
                        types.forEach {
                            Row(Modifier.clickable { type = it }, verticalAlignment = Alignment.CenterVertically) {
                                RadioDot(type == it) { type = it }
                                T(it, size = 13)
                            }
                        }
                    }
                    BasicTextField(
                        name, { name = it },
                        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)
                            .background(HeaderFill, RoundedCornerShape(16.dp)).padding(12.dp).focusRequester(requester),
                        singleLine = true,
                        textStyle = TextStyle(color = Ink, fontFamily = Vazir, fontSize = 15.sp),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { add() }),
                        cursorBrush = SolidColor(Accent)
                    )
                }
                if (name.isEmpty()) {
                    // While adding, a worded cancel sits beside the plus, 8dp apart
                    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                        AddButton(addLabel) { adding = true }
                        if (adding) TextButton({ endAdding() }) { T("لغو", color = Accent) }
                    }
                } else {
                    // In RTL the first button sits on the right
                    Row(Modifier.fillMaxWidth().padding(8.dp), Arrangement.End) {
                        CancelButton { endAdding() }
                        SaveButton { add() }
                    }
                }
            }
        }
    }
    if (raised) FloatingHint(title)
    }
}

// Rounds the outer corners of a table: on its first row the top ones, on its last row the bottom ones
internal fun Modifier.tableCorners(top: Boolean, bottom: Boolean): Modifier {
    if (!top && !bottom) return this
    val t = if (top) 12.dp else 0.dp
    val b = if (bottom) 12.dp else 0.dp
    val shape = RoundedCornerShape(topStart = t, topEnd = t, bottomStart = b, bottomEnd = b)
    return clip(shape).border(0.5.dp, SoftLine, shape)
}

@Composable
internal fun RowScope.Cell(weight: Float, fill: Color = Color.Transparent, modifier: Modifier = Modifier,
                           content: @Composable () -> Unit) =
    Box(Modifier.weight(weight).fillMaxHeight().background(fill).border(0.5.dp, SoftLine).then(modifier).padding(2.dp),
        Alignment.Center) { ProvideTextStyle(TextStyle(textAlign = TextAlign.Center)) { content() } }

@Composable
private fun Input(value: String, locked: Boolean, type: KeyboardType = KeyboardType.Text,
                  color: Color = Ink, change: (String) -> Unit) =
    BasicTextField(
        value, change, Modifier.fillMaxWidth(), readOnly = locked, singleLine = true,
        textStyle = TextStyle(color = color, fontFamily = Vazir, fontSize = 13.sp, textAlign = TextAlign.Center),
        keyboardOptions = KeyboardOptions(keyboardType = type),
        cursorBrush = SolidColor(Accent),
        visualTransformation = VisualTransformation { TransformedText(styled(it.text), OffsetMapping.Identity) }
    )
