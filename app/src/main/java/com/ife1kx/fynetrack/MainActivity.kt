package com.ife1kx.fynetrack

import android.Manifest
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.BackHandler
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.graphics.withRotation
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.milliseconds
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale
import java.util.UUID
import java.time.Instant
import java.time.ZoneOffset
import kotlin.math.absoluteValue
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.PI

private enum class AppPage { HOME, SETTINGS, EDITOR, FILTERS, REPORT, DEVELOPER }

class MainActivity : ComponentActivity() {
    private lateinit var appStore: FyneStore

    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        // Use the same observable store as Compose; a second instance would leave the UI stale.
        if (!granted && ::appStore.isInitialized) {
            appStore.updateSettings(appStore.settings.copy(notificationsEnabled = false))
        }
        if (::appStore.isInitialized) {
            FyneNotifications.refresh(applicationContext, appStore.expenses, appStore.settings)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        appStore = FyneStore(applicationContext)
        DeveloperConsole.initialize(applicationContext)
        DeveloperConsole.record("INFO", "Lifecycle", "Application created; Android SDK ${Build.VERSION.SDK_INT}")
        FyneNotifications.createChannel(this)
        setContent {
            val store = appStore
            val requestPermission = {
                if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(applicationContext, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                    notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
            LaunchedEffect(store.settings, store.expenses) {
                FyneNotifications.refresh(applicationContext, store.expenses, store.settings)
                DeveloperConsole.record("INFO", "Notifications", "Reminder schedule refreshed")
            }
            FyneTheme(store.settings.theme) { FyneTrackApp(store, requestPermission) }
        }
    }

    override fun onStop() {
        super.onStop()
        if (::appStore.isInitialized) {
            val systemDark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
            LauncherIconManager.update(applicationContext, appStore.settings, systemDark)
        }
    }

    override fun onResume() {
        super.onResume()
        if (::appStore.isInitialized) DeveloperConsole.record("INFO", "Lifecycle", "Application resumed")
        if (Build.VERSION.SDK_INT >= 33 && ::appStore.isInitialized &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
            appStore.settings.notificationsEnabled
        ) {
            appStore.updateSettings(appStore.settings.copy(notificationsEnabled = false))
            FyneNotifications.refresh(applicationContext, appStore.expenses, appStore.settings)
        }
    }
}

@Composable
private fun FyneTrackApp(store: FyneStore, onRequestNotificationPermission: () -> Unit) {
    var page by remember { mutableStateOf(AppPage.HOME) }
    var isActual by remember { mutableStateOf(false) }
    var editingExpense by remember { mutableStateOf<Expense?>(null) }
    var categoryFilter by remember { mutableStateOf<String?>(null) }
    var importanceFilter by remember { mutableStateOf<Int?>(null) }
    var nearestFirst by remember { mutableStateOf(false) }
    var sortMode by remember { mutableStateOf(ExpenseSort.ADDED) }
    var titleTaps by remember { mutableIntStateOf(0) }
    var showSmile by remember { mutableStateOf(false) }
    BackHandler(enabled = page != AppPage.HOME) { page = when (page) { AppPage.DEVELOPER -> AppPage.SETTINGS; else -> AppPage.HOME } }
    LaunchedEffect(store.settings.categories) {
        if (categoryFilter != null && store.settings.categories.none { it.id == categoryFilter }) categoryFilter = null
    }

    Box(Modifier.fillMaxSize().then(if (store.settings.swipesEnabled) Modifier.pointerInput(page) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val edge = 36.dp.toPx()
            val side = when { down.position.x <= edge -> 1; down.position.x >= size.width - edge -> -1; else -> 0 }
            if (side == 0) return@awaitEachGesture
            var totalDrag = 0f
            horizontalDrag(down.id) { change ->
                totalDrag += change.position.x - change.previousPosition.x
                change.consume()
            }
            val threshold = 72.dp.toPx()
            if (page == AppPage.HOME && side == 1 && totalDrag > threshold) page = AppPage.REPORT
            else if (page == AppPage.HOME && side == -1 && totalDrag < -threshold) { editingExpense = null; page = AppPage.EDITOR }
        }
    } else Modifier)) {
        FyneBackground(store.settings.gradientPreset, Modifier.fillMaxSize())
        AnimatedContent(targetState = page, label = "page-transition") { target ->
            when (target) {
                AppPage.HOME -> HomeScreen(
                    store = store,
                    isActual = isActual,
                    onActualChange = { isActual = it },
                    onSettings = { page = AppPage.SETTINGS },
                    onReports = { page = AppPage.REPORT },
                    onAdd = { editingExpense = null; page = AppPage.EDITOR },
                    onEdit = { editingExpense = it; page = AppPage.EDITOR },
                    onDelete = { store.delete(it, isActual) },
                    onFilters = { page = AppPage.FILTERS },
                    categoryFilter = categoryFilter,
                    onCategoryFilter = { categoryFilter = it },
                    importanceFilter = importanceFilter,
                    onImportanceFilter = { importanceFilter = it },
                    nearestFirst = nearestFirst,
                    onNearestFirst = { nearestFirst = !nearestFirst },
                    sortMode = sortMode,
                    onSort = { sortMode = it; nearestFirst = false },
                    onTitleTap = { titleTaps++; if (titleTaps >= 7) { titleTaps = 0; showSmile = true } }
                )
                AppPage.SETTINGS -> SettingsScreen(store, onBack = { page = AppPage.HOME }, onRequestNotificationPermission = onRequestNotificationPermission, onDeveloperMode = { page = AppPage.DEVELOPER })
                AppPage.DEVELOPER -> DeveloperModeScreen(store, onBack = { page = AppPage.SETTINGS })
                AppPage.EDITOR -> ExpenseEditorScreen(
                    store = store, expense = editingExpense, isActual = isActual,
                    onBack = { page = AppPage.HOME },
                    onSave = { store.addOrUpdate(it, isActual); page = AppPage.HOME },
                    onDelete = { e -> store.delete(e, isActual); page = AppPage.HOME }
                )
                AppPage.FILTERS -> FiltersScreen(
                    store, categoryFilter, importanceFilter, sortMode,
                    onCategory = { categoryFilter = it }, onImportance = { importanceFilter = it }, onSort = { sortMode = it; nearestFirst = false },
                    onReset = { categoryFilter = null; importanceFilter = null; sortMode = ExpenseSort.ADDED; nearestFirst = false },
                    onBack = { page = AppPage.HOME }
                )
                AppPage.REPORT -> ReportScreen(store, onBack = { page = AppPage.HOME })
            }
        }
        if (showSmile) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .10f)).clickable { showSmile = false }) {
                SmileRainOverlay()
            }
            LaunchedEffect(Unit) { delay(2350.milliseconds); showSmile = false }
        }
    }
}

@Composable
private fun PageHeader(title: String, accent: Color, onBack: () -> Unit, trailing: (@Composable () -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        GlassIconButton(Icons.AutoMirrored.Filled.ArrowBack, accent, "Назад", onBack)
        Text(title, Modifier.weight(1f).padding(horizontal = 14.dp), fontSize = 17.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, maxLines = 1)
        Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) { trailing?.invoke() }
    }
}

@Composable
private fun GlassIconButton(icon: ImageVector, accent: Color, description: String? = null, onClick: () -> Unit) {
    GlassCard(Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onClick), shape = CircleShape, tint = accent) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Icon(icon, contentDescription = description, tint = MaterialTheme.colorScheme.onSurface) }
    }
}

@Composable
private fun GlassHeaderMenuButtons(
    accent: Color,
    onSettings: () -> Unit,
    onReports: () -> Unit,
    modifier: Modifier = Modifier
) {
    GlassCard(modifier.size(width = 96.dp, height = 44.dp), shape = CircleShape, tint = accent) {
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.weight(1f).fillMaxHeight().clip(CircleShape).clickable(onClick = onSettings),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Settings, contentDescription = "Настройки", tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(20.dp))
            }
            Box(Modifier.width(1.dp).height(20.dp).background(MaterialTheme.colorScheme.onSurface.copy(alpha = .10f)))
            Box(
                Modifier.weight(1f).fillMaxHeight().clip(CircleShape).clickable(onClick = onReports),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Info, contentDescription = "Отчёты", tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(20.dp))
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(text.uppercase(Locale.forLanguageTag("ru")), fontSize = 10.sp, letterSpacing = 1.25.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .56f))
}

@Composable
private fun HomeScreen(
    store: FyneStore, isActual: Boolean, onActualChange: (Boolean) -> Unit,
    onSettings: () -> Unit, onReports: () -> Unit, onAdd: () -> Unit, onEdit: (Expense) -> Unit, onDelete: (Expense) -> Unit, onFilters: () -> Unit,
    categoryFilter: String?, onCategoryFilter: (String?) -> Unit, importanceFilter: Int?, onImportanceFilter: (Int?) -> Unit,
    nearestFirst: Boolean, onNearestFirst: () -> Unit, sortMode: ExpenseSort, onSort: (ExpenseSort) -> Unit, onTitleTap: () -> Unit
) {
    val accent = palette(store.settings.gradientPreset).accent
    val source = if (isActual) store.actualExpenses else store.expenses
    val today = LocalDate.now()
    val filtered = remember(source, isActual, categoryFilter, importanceFilter, nearestFirst, sortMode) {
        var rows = source.filter { (categoryFilter == null || it.category.id == categoryFilter) && (importanceFilter == null || it.importance == importanceFilter) }
        if (nearestFirst) rows = rows.sortedWith(compareBy<Expense> { it.nextPaymentDate ?: LocalDate.MAX }.thenByDescending { it.createdAt })
        else rows = when (sortMode) {
            ExpenseSort.ADDED -> rows.sortedByDescending { it.createdAt }
            ExpenseSort.HIGHEST -> rows.sortedWith(compareByDescending<Expense> { it.amountCents }.thenByDescending { it.createdAt })
            ExpenseSort.LOWEST -> rows.sortedWith(compareBy<Expense> { it.amountCents }.thenByDescending { it.createdAt })
        }
        rows
    }
    val total = homeSummaryTotal(filtered, isActual, today)
    var dragTotal by remember { mutableFloatStateOf(0f) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 18.dp)
            .padding(top = 8.dp, bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(17.dp)
    ) {
        // Mirrors the iOS topBar: the title row and the mode selector form one group.
        Column(verticalArrangement = Arrangement.spacedBy(11.dp)) {
            Box(Modifier.fillMaxWidth().height(44.dp)) {
                GlassHeaderMenuButtons(
                    accent = accent,
                    onSettings = onSettings,
                    onReports = onReports,
                    modifier = Modifier.align(Alignment.CenterStart)
                )
                Text(
                    "ƒyneTrack",
                    Modifier.align(Alignment.Center).clickable { onTitleTap() },
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = .88f)
                )
                Box(Modifier.align(Alignment.CenterEnd)) {
                    GlassIconButton(Icons.Default.Add, accent, "Добавить расход", onAdd)
                }
            }
            GlassCard(
                Modifier.align(Alignment.CenterHorizontally).width(250.dp),
                shape = CircleShape,
                tint = accent
            ) {
                Row(Modifier.padding(4.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    ModeChip("Ожидаемые", !isActual, accent, Modifier.weight(1f)) { onActualChange(false) }
                    ModeChip("Реальные", isActual, accent, Modifier.weight(1f)) { onActualChange(true) }
                }
            }
        }

        // Summary spacing and typography follow the iOS layout.
        Column(
            Modifier
                .fillMaxWidth()
                .then(if (store.settings.swipesEnabled) Modifier.pointerInput(isActual) {
                    detectHorizontalDragGestures(
                        onDragStart = { dragTotal = 0f },
                        onHorizontalDrag = { change, amount ->
                            dragTotal += amount
                            change.consume()
                        },
                        onDragEnd = {
                            if (dragTotal.absoluteValue > 90f) onActualChange(!isActual)
                        }
                    )
                } else Modifier)
                .padding(top = 3.dp, bottom = 2.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Text(
                if (isActual) "СОВЕРШЁННЫЕ РАСХОДЫ" else "ОЖИДАЕМЫЕ РАСХОДЫ",
                fontSize = 11.sp,
                letterSpacing = 1.8.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = .54f)
            )
            Text(
                MoneyFormatter.format(total, store.settings.currency),
                fontSize = 39.sp,
                lineHeight = 44.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                softWrap = false
            )
            Text(
                if (isActual) "За всё время" else YearMonth.now().russianTitle(),
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = .55f)
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                QuickFilter(
                    if (isActual) "Необязательные" else "Ближайшие",
                    if (isActual) importanceFilter == 1 else nearestFirst,
                    accent
                ) {
                    if (isActual) onImportanceFilter(if (importanceFilter == 1) null else 1) else onNearestFirst()
                }
                QuickFilter("Обязательные", importanceFilter == 3, accent) {
                    onImportanceFilter(if (importanceFilter == 3) null else 3)
                }
                Spacer(Modifier.weight(1f))
                GlassCard(
                    Modifier
                        .size(width = 43.dp, height = 36.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .clickable(onClick = onFilters),
                    shape = RoundedCornerShape(18.dp),
                    tint = accent
                ) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Default.Tune,
                            contentDescription = "Фильтры",
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
            }
            if (categoryFilter != null || importanceFilter != null || sortMode != ExpenseSort.ADDED || nearestFirst) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Фильтры применены",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = .58f)
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        "Сбросить",
                        Modifier.clickable {
                            onCategoryFilter(null)
                            onImportanceFilter(null)
                            onSort(ExpenseSort.ADDED)
                        },
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = accent
                    )
                }
            }
        }

        // One glass container, just like the iOS expenseList. Empty content is not
        // rendered as a second card and does not add a second Add button.
        GlassCard(
            Modifier.weight(1f).fillMaxWidth(),
            shape = RoundedCornerShape(29.dp),
            tint = accent
        ) {
            LazyColumn(
                Modifier.fillMaxSize().padding(11.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp),
                contentPadding = PaddingValues(bottom = 14.dp)
            ) {
                if (filtered.isEmpty()) {
                    item {
                        EmptyExpensesContent(
                            actual = isActual,
                            hasSourceExpenses = source.isNotEmpty(),
                            modifier = Modifier.fillMaxWidth().padding(vertical = 50.dp)
                        )
                    }
                } else {
                    items(filtered, key = { it.id }) { expense ->
                        ExpenseCard(
                            expense, store.settings.currency, accent, isActual, today,
                            onClick = { onEdit(expense) },
                            onDelete = { onDelete(expense) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ModeChip(text: String, selected: Boolean, accent: Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .clip(CircleShape)
            .background(if (selected) accent.copy(alpha = .22f) else Color.Transparent)
            .then(if (selected) Modifier.border(0.8.dp, accent.copy(alpha = .42f), CircleShape) else Modifier)
            .clickable(onClick = onClick)
            .padding(vertical = 9.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun QuickFilter(text: String, selected: Boolean, accent: Color, onClick: () -> Unit) {
    GlassCard(
        shape = CircleShape,
        tint = if (selected) accent else Color.Transparent,
        modifier = Modifier.height(36.dp).clip(CircleShape).clickable(onClick = onClick)
    ) {
        Box(Modifier.padding(horizontal = 14.dp).fillMaxHeight(), contentAlignment = Alignment.Center) {
            Text(text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
        }
    }
}

@Composable
private fun ExpenseCard(expense: Expense, currency: String, accent: Color, actual: Boolean, today: LocalDate, onClick: () -> Unit, onDelete: () -> Unit) {
    var menu by remember(expense.id) { mutableStateOf(false) }
    val overdue = !actual && expense.nextPaymentDate?.isBefore(today) == true
    val dueText = if (actual) expense.nextPaymentDate?.let { "Расход от ${it.russianShort()}" } ?: "Реальный расход"
    else expense.nextPaymentDate?.let { date ->
        when (date) { today -> "Оплата сегодня"; today.plusDays(1) -> "Оплата завтра"; else -> "Оплата ${date.russianShort()}" }
    } ?: "Дата не указана"
    GlassCard(Modifier.fillMaxWidth().clip(RoundedCornerShape(21.dp)).combinedClickable(onClick = onClick, onLongClick = { menu = true }), tint = accent) {
        Box {
        Row(Modifier.padding(horizontal = 15.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(43.dp).clip(RoundedCornerShape(15.dp)).background(accent.copy(alpha = .18f)), contentAlignment = Alignment.Center) {
                Text(categoryEmoji(expense.category), fontSize = 20.sp)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(expense.title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${expense.category.title} · ${importanceTitle(expense.importance)}", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .58f), maxLines = 1)
                Text(dueText, fontSize = 11.sp, fontWeight = FontWeight.Medium, color = if (overdue) Color(0xFFD94D4D) else MaterialTheme.colorScheme.onSurface.copy(alpha = .65f))
                if (actual) Text(expense.source.label, fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .46f))
            }
            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(MoneyFormatter.format(expense.amountCents, currency), fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                Text("${expense.importance}/3", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .5f))
            }
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(text = { Text("Изменить") }, leadingIcon = { Icon(Icons.Default.Edit, null) }, onClick = { menu = false; onClick() })
            DropdownMenuItem(text = { Text("Удалить") }, leadingIcon = { Icon(Icons.Default.Delete, null) }, onClick = { menu = false; onDelete() })
        }
        }
    }
}

private fun categoryEmoji(category: ExpenseCategory) = when (category.symbol) {
    "repeat" -> "↻"; "basket" -> "🛒"; "car.side" -> "🚘"; "bag" -> "🛍️"; "house", "home" -> "🏠"; "tram", "directions-transit" -> "🚇"; "square.grid.2x2" -> "◈"
    "bolt" -> "⚡"; "wifi" -> "📶"; "shopping-bag" -> "🛒"; "restaurant" -> "☕"; "medical-services" -> "✚"
    else -> when (category.id) { "subscription" -> "↻"; "groceries" -> "🛒"; "car" -> "🚘"; "products" -> "🛍️"; "home" -> "⌂"; "transport" -> "🚇"; else -> "◈" }
}

@Composable
private fun EmptyExpensesContent(actual: Boolean, hasSourceExpenses: Boolean, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            Icons.Default.Inbox,
            contentDescription = null,
            modifier = Modifier.size(34.dp),
            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = .48f)
        )
        Text(
            when {
                hasSourceExpenses -> "Ничего не найдено"
                actual -> "Пока нет реальных расходов"
                else -> "Пока нет ожидаемых расходов"
            },
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            when {
                hasSourceExpenses -> "Измени фильтры или сбрось их, чтобы увидеть расходы."
                actual -> "Добавь уже совершённую покупку или оплату кнопкой +."
                else -> "Добавь предстоящий платёж кнопкой +."
            },
            fontSize = 13.sp,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = .58f),
            modifier = Modifier.widthIn(max = 245.dp)
        )
    }
}

@Composable
private fun ExpenseEditorScreen(
    store: FyneStore, expense: Expense?, isActual: Boolean, onBack: () -> Unit,
    onSave: (Expense) -> Unit, onDelete: (Expense) -> Unit
) {
    val accent = palette(store.settings.gradientPreset).accent
    var title by remember(expense) { mutableStateOf(expense?.title ?: "") }
    var amount by remember(expense) { mutableStateOf(expense?.let { "${it.amountCents / 100}.${(it.amountCents % 100).toString().padStart(2, '0')}" } ?: "") }
    var hasDate by remember(expense) { mutableStateOf(isActual || expense?.nextPaymentDate != null) }
    var date by remember(expense) { mutableStateOf(expense?.nextPaymentDate ?: LocalDate.now()) }
    var importance by remember(expense) { mutableIntStateOf(expense?.importance ?: 2) }
    var category by remember(expense) { mutableStateOf(expense?.category ?: store.settings.categories.firstOrNull() ?: ExpenseCategory.OTHER) }
    var showDatePicker by remember { mutableStateOf(false) }
    var showDelete by remember { mutableStateOf(false) }
    val validAmount = remember(amount) { MoneyFormatter.parseCents(amount) }
    val isDeveloperActivation = expense == null && validAmount == 553_407_800L && importance == 3
    val canSave = isDeveloperActivation || (title.isNotBlank() && validAmount != null && (isActual || !hasDate || date != null))
    LaunchedEffect(store.settings.categories) {
        if (store.settings.categories.none { it.id == category.id }) category = store.settings.categories.firstOrNull() ?: ExpenseCategory.OTHER
    }

    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        PageHeader(if (expense == null) "Новый расход" else "Изменить расход", accent, onBack) {
            if (expense != null) IconButton(onClick = { showDelete = true }) { Icon(Icons.Default.Delete, null, tint = Color(0xFFD94D4D)) }
        }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 21.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(19.dp)) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    SectionLabel("Сумма")
                    GlassCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), tint = accent) {
                        Row(Modifier.padding(horizontal = 16.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = amount, onValueChange = { amount = it.filter { c -> c.isDigit() || c == ',' || c == '.' }.take(14) },
                                modifier = Modifier.weight(1f), placeholder = { Text("0,00") }, singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                textStyle = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Color.Transparent, unfocusedBorderColor = Color.Transparent, focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent)
                            )
                            Text(CurrencyInfo.symbols[store.settings.currency] ?: store.settings.currency, fontSize = 21.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .65f))
                        }
                    }
                }
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionLabel("Наименование")
                    GlassCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(17.dp), tint = accent) {
                        OutlinedTextField(
                            value = title, onValueChange = { title = it }, modifier = Modifier.fillMaxWidth(), placeholder = { Text("Например, Интернет") }, singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Color.Transparent, unfocusedBorderColor = Color.Transparent, focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent)
                        )
                    }
                }
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    SectionLabel(if (isActual) "Дата расхода" else "Дата списания")
                    GlassCard(Modifier.fillMaxWidth().clip(RoundedCornerShape(17.dp)).clickable { showDatePicker = true }, tint = accent) {
                        Row(Modifier.padding(15.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.CalendarMonth, null, tint = accent)
                            Spacer(Modifier.width(11.dp))
                            Column(Modifier.weight(1f)) {
                                Text(if (hasDate) date.russianFull() else "Дата не указана", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                Text(if (isActual) "Когда расход был совершён" else "Следующая дата оплаты", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .56f))
                            }
                            Text(if (hasDate) "Изменить" else "Выбрать", color = accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    if (!isActual) Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = hasDate, onCheckedChange = { hasDate = it }, colors = CheckboxDefaults.colors(checkedColor = accent))
                        Column {
                            Text("Указать дату", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            Text("Можно оставить пустой", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .55f))
                        }
                    }
                }
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    SectionLabel("Уровень важности")
                    Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        (1..3).forEach { value ->
                            val label = importanceTitle(value)
                            ChoicePill(label, importance == value, accent, Modifier.weight(1f)) { importance = value }
                        }
                    }
                    Text(importanceSubtitle(importance), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .55f))
                }
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    SectionLabel("Категория")
                    store.settings.categories.chunked(2).forEach { pair ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            pair.forEach { cat ->
                                ChoicePill("${categoryEmoji(cat)}  ${cat.title}", category.id == cat.id, accent, Modifier.weight(1f)) { category = cat }
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
            if (expense != null) item {
                TextButton(onClick = { showDelete = true }, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.textButtonColors(contentColor = Color(0xFFD94D4D))) {
                    Icon(Icons.Default.Delete, null); Spacer(Modifier.width(6.dp)); Text("Удалить расход")
                }
            }
        }
        GlassCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp), tint = accent, elevated = false) {
            Button(
                onClick = {
                    if (isDeveloperActivation) {
                        store.updateSettings(store.settings.copy(developerModeEnabled = true))
                        DeveloperConsole.record("INFO", "DeveloperMode", "Activation code accepted; expense creation cancelled")
                        onBack()
                        return@Button
                    }
                    val cents = validAmount ?: return@Button
                    onSave(Expense(id = expense?.id ?: UUID.randomUUID().toString(), title = title.trim(), amountCents = cents,
                        nextPaymentDate = if (isActual || hasDate) date else null, importance = importance, category = category,
                        createdAt = expense?.createdAt ?: System.currentTimeMillis(), source = expense?.source ?: ExpenseSource.MANUAL, bankTransactionID = expense?.bankTransactionID))
                }, enabled = canSave, modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color.White), shape = RoundedCornerShape(15.dp)
            ) { Text(if (isDeveloperActivation) "Включить режим разработчика" else "Готово", fontWeight = FontWeight.SemiBold) }
        }
    }
    if (showDatePicker) {
        val state = rememberDatePickerState(initialSelectedDateMillis = date.toEpochDay() * 86_400_000L)
        DatePickerDialog(onDismissRequest = { showDatePicker = false }, confirmButton = {
            TextButton(onClick = { state.selectedDateMillis?.let { date = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate(); hasDate = true }; showDatePicker = false }) { Text("Выбрать", color = accent) }
        }, dismissButton = { TextButton(onClick = { showDatePicker = false }) { Text("Отмена") } }) { DatePicker(state) }
    }
    if (showDelete && expense != null) {
        AlertDialog(onDismissRequest = { showDelete = false }, title = { Text("Удалить расход?") }, text = { Text("Запись «${expense.title}» будет удалена.") },
            confirmButton = { TextButton(onClick = { showDelete = false; onDelete(expense) }) { Text("Удалить", color = Color(0xFFD94D4D)) } },
            dismissButton = { TextButton(onClick = { showDelete = false }) { Text("Отмена") } })
    }
}

@Composable
private fun ChoicePill(text: String, selected: Boolean, accent: Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
    GlassCard(modifier.clip(CircleShape).clickable(onClick = onClick), shape = CircleShape, tint = if (selected) accent else Color.Transparent) {
        Box(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 12.dp), contentAlignment = Alignment.Center) {
            Text(text, fontSize = 11.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun SettingsScreen(store: FyneStore, onBack: () -> Unit, onRequestNotificationPermission: () -> Unit, onDeveloperMode: () -> Unit) {
    val uriHandler = LocalUriHandler.current
    val context = LocalContext.current
    val s = store.settings
    val dark = LocalFyneDark.current
    val accent = palette(s.gradientPreset).accent
    var categoryDialog by remember { mutableStateOf(false) }
    var newCategory by remember { mutableStateOf("") }
    var currencyExpanded by remember { mutableStateOf(false) }
    var iconInfo by remember { mutableStateOf(false) }
    var privacyLinkError by remember { mutableStateOf(false) }
    var nativeLicenseText by remember { mutableStateOf<String?>(null) }
    fun update(transform: (AppSettings) -> AppSettings) = store.updateSettings(transform(store.settings))

    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        PageHeader("Настройки", accent, onBack)
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(13.dp)) {
            item {
                SettingsGroup("ВНЕШНИЙ ВИД", accent) {
                    Text("Тема", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { AppTheme.entries.forEach { item -> ChoicePill(item.title, s.theme == item, accent, Modifier.weight(1f)) { update { it.copy(theme = item) } } } }
                    Spacer(Modifier.height(7.dp))
                    Text("Цвет фона", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    GradientPreset.entries.chunked(4).forEach { row -> Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                        row.forEach { preset ->
                            Column(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable { update { it.copy(gradientPreset = preset) } }.padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                val swatch = if (preset == GradientPreset.SOLID) Modifier.background(if (dark) Color.Black else Color.White) else Modifier.background(Brush.linearGradient(if (dark) palette(preset).dark else palette(preset).light))
                                Box(Modifier.size(38.dp).clip(CircleShape).then(swatch).then(if (s.gradientPreset == preset) Modifier.border(2.dp, accent, CircleShape) else Modifier))
                                Text(preset.title, fontSize = 9.sp, textAlign = TextAlign.Center)
                            }
                        }
                        repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                    } }
                    Spacer(Modifier.height(5.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) { Text("Цвет иконки", fontSize = 13.sp, fontWeight = FontWeight.SemiBold); Text(s.iconColorMode.title, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .55f)) }
                        TextButton(onClick = { iconInfo = true }) { Text("Изменить", color = accent) }
                    }
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) { IconColorMode.entries.forEach { mode -> ChoicePill(mode.title, s.iconColorMode == mode, accent) { update { it.copy(iconColorMode = mode) } } } }
                }
            }
            item {
                SettingsGroup("ВАЛЮТА", accent) {
                    Text("Валюта отображения", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Box {
                        GlassCard(
                            Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(14.dp)).clickable { currencyExpanded = true },
                            shape = RoundedCornerShape(14.dp), tint = accent, elevated = false
                        ) {
                            Row(Modifier.fillMaxSize().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(CurrencyInfo.titles[s.currency] ?: s.currency, Modifier.weight(1f), fontSize = 12.sp, fontWeight = FontWeight.Medium)
                                Icon(Icons.Default.ArrowDownward, contentDescription = "Выбрать валюту", modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurface.copy(alpha = .65f))
                            }
                        }
                        DropdownMenu(expanded = currencyExpanded, onDismissRequest = { currencyExpanded = false }) {
                            CurrencyInfo.codes.forEach { code ->
                                DropdownMenuItem(
                                    text = { Text(CurrencyInfo.titles[code] ?: code, fontSize = 13.sp) },
                                    leadingIcon = { if (s.currency == code) Icon(Icons.Default.Check, contentDescription = null, tint = accent) },
                                    onClick = { update { it.copy(currency = code) }; currencyExpanded = false }
                                )
                            }
                        }
                    }
                    Text("Смена валюты меняет только отображение и не пересчитывает уже сохранённые суммы.", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .55f))
                }
            }
            item {
                SettingsGroup("КАТЕГОРИИ", accent) {
                    s.categories.forEach { category -> Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${categoryEmoji(category)}  ${category.title}", Modifier.weight(1f), fontSize = 13.sp)
                        if (s.categories.size > 1) IconButton(onClick = { update { it.copy(categories = it.categories.filterNot { c -> c.id == category.id }) } }) { Icon(Icons.Default.Delete, null, tint = Color(0xFFD36C6C)) }
                    } }
                    TextButton(onClick = { categoryDialog = true }) { Icon(Icons.Default.Add, null); Text("Добавить категорию", color = accent) }
                }
            }
            item {
                SettingsGroup("УВЕДОМЛЕНИЯ", accent) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) { Text("Напоминания о платежах", fontSize = 13.sp, fontWeight = FontWeight.SemiBold); Text("Примерно в 09:00 за выбранное количество дней", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .55f)) }
                        Switch(checked = s.notificationsEnabled, onCheckedChange = { checked -> update { it.copy(notificationsEnabled = checked) }; if (checked) onRequestNotificationPermission() }, colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = accent))
                    }
                    if (s.notificationsEnabled) {
                        Text("За сколько дней", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = { update { it.copy(notificationDays = (it.notificationDays - 1).coerceAtLeast(1)) } }) { Text("−", color = accent, fontSize = 19.sp) }
                            Text("${s.notificationDays} дн.", fontWeight = FontWeight.Bold)
                            TextButton(onClick = { update { it.copy(notificationDays = (it.notificationDays + 1).coerceAtMost(21)) } }) { Text("+", color = accent, fontSize = 19.sp) }
                        }
                        Text("Уровни важности для уведомлений", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        NotificationPriority.entries.forEach { p -> SettingsRow(p.title, selected = s.notificationPriority == p, accent = accent) { update { it.copy(notificationPriority = p) } } }
                    }
                }
            }
            item {
                SettingsGroup("РЕЖИМ РАЗРАБОТЧИКА", accent) {
                    Text(if (s.developerModeEnabled) "Режим разработчика активирован" else "Раздел доступен после активации режима в редакторе нового расхода.", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .60f))
                    if (s.developerModeEnabled) {
                        Button(onClick = onDeveloperMode, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = accent)) { Text("Открыть режим разработчика") }
                        TextButton(onClick = { update { it.copy(developerModeEnabled = false) } }) { Text("Выключить режим разработчика", color = Color(0xFFD45C57)) }
                    }
                }
            }
            item {
                SettingsGroup("УПРАВЛЕНИЕ", accent) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text("Свайпы", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Text("Включить все жесты на главном экране", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .55f))
                        }
                        Switch(
                            checked = s.swipesEnabled,
                            onCheckedChange = { enabled -> update { it.copy(swipesEnabled = enabled) } },
                            colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = accent)
                        )
                    }
                }
            }
            item {
                SettingsGroup("КОНФИДЕНЦИАЛЬНОСТЬ", accent) {
                    Text("Расходы и настройки хранятся в приложении. При загрузке Qwen скачивается только файл модели; финансовые данные не отправляются в AI-сервисы.", fontSize = 12.sp)
                    Text("Android может резервировать записи в соответствии с настройками устройства. Файл модели исключён из резервных копий.", fontSize = 11.sp)
                    if (BuildConfig.PRIVACY_POLICY_URL.isNotBlank()) {
                        TextButton(onClick = {
                            runCatching { uriHandler.openUri(BuildConfig.PRIVACY_POLICY_URL) }
                                .onFailure { privacyLinkError = true }
                        }) { Text("Политика конфиденциальности", color = accent) }
                    }
                    if (privacyLinkError) Text("Не удалось открыть ссылку.", fontSize = 11.sp, color = Color(0xFFD45C57))
                    if (BuildConfig.FLAVOR == "qwen") {
                        TextButton(onClick = {
                            nativeLicenseText = runCatching {
                                val files = context.assets.list("licenses").orEmpty().sorted()
                                check(files.isNotEmpty())
                                files.joinToString("\n\n") { name ->
                                    "$name\n" + context.assets.open("licenses/$name").bufferedReader().use { it.readText() }
                                }
                            }.getOrElse { "Не удалось открыть лицензии компонентов." }
                        }) { Text("Лицензии компонентов Qwen", color = accent) }
                    }
                }
            }
            item {
                Column(Modifier.fillMaxWidth().padding(vertical = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("FyneTrack", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Text("Версия ${BuildConfig.VERSION_NAME} · Android · ${BuildConfig.FLAVOR}", fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .4f))
                }
            }
        }
    }
    nativeLicenseText?.let { licenses ->
        AlertDialog(
            onDismissRequest = { nativeLicenseText = null },
            title = { Text("Лицензии компонентов") },
            text = { Text(licenses, Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState()), fontSize = 11.sp) },
            confirmButton = { TextButton(onClick = { nativeLicenseText = null }) { Text("Закрыть", color = accent) } }
        )
    }
    if (categoryDialog) AlertDialog(onDismissRequest = { categoryDialog = false; newCategory = "" }, title = { Text("Новая категория") },
        text = { OutlinedTextField(value = newCategory, onValueChange = { newCategory = it }, label = { Text("Название") }, singleLine = true) },
        confirmButton = { TextButton(onClick = { if (newCategory.isNotBlank()) update { it.copy(categories = it.categories + ExpenseCategory("custom_${System.currentTimeMillis()}", newCategory.trim())) }; categoryDialog = false; newCategory = "" }) { Text("Добавить", color = accent) } },
        dismissButton = { TextButton(onClick = { categoryDialog = false; newCategory = "" }) { Text("Отмена") } })
    if (iconInfo) AlertDialog(onDismissRequest = { iconInfo = false }, title = { Text("Иконка приложения") }, text = { Text("Выбранный режим иконки сохранён. На Android итоговый вид также зависит от поддержки тематических иконок и лаунчера устройства.") }, confirmButton = { TextButton(onClick = { iconInfo = false }) { Text("Ок", color = accent) } })
}

@Composable
private fun SettingsGroup(title: String, accent: Color, content: @Composable ColumnScope.() -> Unit) {
    GlassCard(Modifier.fillMaxWidth(), tint = accent) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 15.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.1.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .58f))
            content()
        }
    }
    Spacer(Modifier.height(1.dp))
}

@Composable
private fun SettingsRow(title: String, selected: Boolean, accent: Color, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(11.dp)).clickable(onClick = onClick).padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), fontSize = 12.sp)
        if (selected) Icon(Icons.Default.Check, null, tint = accent, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun FiltersScreen(
    store: FyneStore, category: String?, importance: Int?, sort: ExpenseSort,
    onCategory: (String?) -> Unit, onImportance: (Int?) -> Unit, onSort: (ExpenseSort) -> Unit,
    onReset: () -> Unit, onBack: () -> Unit
) {
    val accent = palette(store.settings.gradientPreset).accent
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        PageHeader("Фильтры", accent, onBack, trailing = { TextButton(onClick = onReset) { Text("Сбросить", color = accent, fontSize = 11.sp) } })
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 20.dp, vertical = 9.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item {
                SettingsGroup("КАТЕГОРИИ", accent) {
                    ChoicePill("Все категории", category == null, accent, Modifier.fillMaxWidth()) { onCategory(null) }
                    store.settings.categories.chunked(2).forEach { row -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { c -> ChoicePill("${categoryEmoji(c)}  ${c.title}", category == c.id, accent, Modifier.weight(1f)) { onCategory(if (category == c.id) null else c.id) } }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    } }
                }
            }
            item {
                SettingsGroup("УРОВЕНЬ ВАЖНОСТИ", accent) {
                    ChoicePill("Все уровни", importance == null, accent, Modifier.fillMaxWidth()) { onImportance(null) }
                    (1..3).forEach { value -> ChoicePill(importanceTitle(value), importance == value, accent, Modifier.fillMaxWidth()) { onImportance(if (importance == value) null else value) } }
                }
            }
            item {
                SettingsGroup("СОРТИРОВКА", accent) {
                    ExpenseSort.entries.forEach { mode -> SettingsRow(mode.title, sort == mode, accent) { onSort(mode) } }
                }
            }
        }
        Button(onClick = onBack, modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp), colors = ButtonDefaults.buttonColors(containerColor = accent), shape = RoundedCornerShape(15.dp)) { Text("Применить") }
    }
}

private fun saturatedAdd(lhs: Long, rhs: Long): Long =
    try {
        Math.addExact(lhs, rhs)
    } catch (_: ArithmeticException) {
        if (rhs >= 0L) Long.MAX_VALUE else Long.MIN_VALUE
    }

@Composable
private fun AnalyticsDetailsSection(store: FyneStore, accent: Color) {
    val rows = store.expenses
    var selected by remember(rows) { mutableStateOf(rows.filter { it.importance == 1 }.map { it.id }.toSet()) }
    var selectedImportances by remember { mutableStateOf(setOf(1)) }
    var showImportanceFilters by remember { mutableStateOf(false) }
    val filteredRows = rows.filter { it.importance in selectedImportances }
    val selectedTotal = filteredRows.filter { it.id in selected }.fold(0L) { total, expense ->
        saturatedAdd(total, expense.amountCents)
    }
    val stats = ReportStatistics.calculate(store.expenses, store.actualExpenses, YearMonth.now())
    val totals = (1..3).associateWith { level -> rows.filter { it.importance == level }.fold(0L) { total, expense ->
        saturatedAdd(total, expense.amountCents)
    } }
    val counts = (1..3).associateWith { level -> rows.count { it.importance == level } }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SettingsGroup("АНАЛИТИКА · ОЖИДАЕМЫЕ РАСХОДЫ", accent) {
            (3 downTo 1).forEach { level ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(importanceTitle(level), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text("${counts[level] ?: 0} ${expenseWord(counts[level] ?: 0)}", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .55f))
                    }
                    Text(MoneyFormatter.format(totals[level] ?: 0L, store.settings.currency), fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = .10f))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Всего", Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                Text(MoneyFormatter.format(rows.fold(0L) { total, expense ->
                    saturatedAdd(total, expense.amountCents)
                }, store.settings.currency), fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
        }
        SettingsGroup("ПОТЕНЦИАЛЬНАЯ ЭКОНОМИЯ", accent) {
            Text("Сумма выбранных расходов, от которых можно отказаться. Необязательные расходы выбраны по умолчанию.", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .55f))
            Text(MoneyFormatter.format(selectedTotal, store.settings.currency), fontSize = 28.sp, fontWeight = FontWeight.Bold, color = accent)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Выбрать расходы для экономии", Modifier.weight(1f), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Box {
                    TextButton(onClick = { showImportanceFilters = true }) { Text("Фильтры", color = accent, fontSize = 11.sp) }
                    DropdownMenu(showImportanceFilters, { showImportanceFilters = false }) {
                        (3 downTo 1).forEach { level ->
                            DropdownMenuItem(
                                text = { Text(importanceTitle(level)) },
                                leadingIcon = { Checkbox(checked = level in selectedImportances, onCheckedChange = null) },
                                onClick = { selectedImportances = if (level in selectedImportances) selectedImportances - level else selectedImportances + level }
                            )
                        }
                        DropdownMenuItem(text = { Text("Все уровни важности") }, onClick = { selectedImportances = setOf(1, 2, 3); showImportanceFilters = false })
                    }
                }
            }
            if (filteredRows.isEmpty()) {
                Text("Нет расходов для выбранных уровней важности.", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .55f))
            } else {
                filteredRows.sortedByDescending { it.createdAt }.forEach { expense ->
                    Row(
                        Modifier.fillMaxWidth().clickable { selected = if (expense.id in selected) selected - expense.id else selected + expense.id },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = expense.id in selected, onCheckedChange = { checked -> selected = if (checked) selected + expense.id else selected - expense.id }, colors = CheckboxDefaults.colors(checkedColor = accent))
                        Column(Modifier.weight(1f)) {
                            Text(expense.title, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                            Text("${importanceTitle(expense.importance)} · ${expense.category.title}", fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .5f))
                        }
                        Text(MoneyFormatter.format(expense.amountCents, store.settings.currency), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
        SettingsGroup("СРАВНЕНИЕ ЗА ТЕКУЩИЙ МЕСЯЦ", accent) {
            Text("Сравнение ожидаемых и фактических затрат за текущий месяц", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .6f))
            CompareRow("Ожидаемые", stats.expected, store.settings.currency, accent)
            CompareRow("Реальные", stats.actual, store.settings.currency, accent)
            CompareRow(
                when { stats.difference > 0 -> "Превышение"; stats.difference < 0 -> "Экономия"; else -> "Разница" },
                safeAbsoluteLong(stats.difference),
                store.settings.currency,
                when { stats.difference > 0 -> Color(0xFFD45C57); stats.difference < 0 -> Color(0xFF319A71); else -> MaterialTheme.colorScheme.onSurface }
            )
        }
    }
}

@Composable
private fun CompareRow(label: String, amount: Long, currency: String, accent: Color) {
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), fontSize = 12.sp)
        Text(MoneyFormatter.format(amount, currency), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = accent)
    }
}

private fun expenseWord(count: Int): String = when {
    count % 100 in 11..14 -> "расходов"
    count % 10 == 1 -> "расход"
    count % 10 in 2..4 -> "расхода"
    else -> "расходов"
}

@Composable
private fun NeuroModeChip(selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val transition = rememberInfiniteTransition(label = "neuro-report-gradient")
    val rotation by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(4600, easing = LinearEasing)
        ),
        label = "neuro-report-gradient-rotation"
    )
    val colors = listOf(Color(0xFFFF4D4D), Color(0xFFFFD447), Color(0xFF3478F6), Color(0xFF9254DE), Color(0xFFFF4D4D))
    Box(
        modifier.height(40.dp).clip(CircleShape)
            .background(if (selected) MaterialTheme.colorScheme.surface.copy(alpha = .72f) else Color.Transparent)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.matchParentSize().graphicsLayer { rotationZ = rotation }) {
            val inset = 1.2.dp.toPx()
            drawRoundRect(
                brush = Brush.sweepGradient(colors),
                topLeft = Offset(inset, inset),
                size = Size(size.width - inset * 2, size.height - inset * 2),
                cornerRadius = CornerRadius(size.height / 2),
                style = Stroke(width = 2.dp.toPx())
            )
        }
        Text("✦  Нейроотчёт", Modifier.padding(horizontal = 10.dp, vertical = 9.dp), fontSize = 13.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun ReportScreen(store: FyneStore, onBack: () -> Unit) {
    val accent = palette(store.settings.gradientPreset).accent
    var month by remember { mutableStateOf(YearMonth.now()) }
    var mode by remember { mutableStateOf(false) }
    var modelState by remember { mutableStateOf<ModelState>(ModelState.Checking) }
    var generatedReport by remember { mutableStateOf<FinancialReport?>(null) }
    var generating by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val manager = remember { ModelManager(context) }
    DisposableEffect(manager) { onDispose { manager.cancel() } }
    val engineAvailable = remember { LocalQwenEngine.isSupportedDevice() && LocalQwenEngine.isAvailable() }
    val stats = remember(store.expenses, store.actualExpenses, month) { ReportStatistics.calculate(store.expenses, store.actualExpenses, month) }
    LaunchedEffect(engineAvailable) {
        DeveloperConsole.record("INFO", "Qwen", if (engineAvailable) "Native runtime available on this device" else "Native runtime unavailable on this device")
        if (engineAvailable) modelState = manager.verifyExisting()
    }
    LaunchedEffect(month, store.settings.currency) { generatedReport = null; errorText = null }

    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        PageHeader("Отчёт", accent, onBack)
        Row(Modifier.padding(horizontal = 20.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            ModeChip("Статистика", !mode, accent, Modifier.weight(1f)) { mode = false }
            // Do not expose an unfinished AI screen in builds that do not include llama.kt.
            if (BuildConfig.FLAVOR == "qwen") NeuroModeChip(mode, Modifier.weight(1f)) { mode = true }
        }
        GlassCard(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), tint = accent) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(enabled = !generating, onClick = { month = month.minusMonths(1) }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null, tint = accent) }
                Text(month.russianTitle(), Modifier.weight(1f), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                IconButton(enabled = !generating, onClick = { month = month.plusMonths(1).let { if (it > YearMonth.now()) YearMonth.now() else it } }) { Icon(Icons.AutoMirrored.Filled.ArrowForward, null, tint = accent) }
            }
        }
        if (mode) {
            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item {
                    SettingsGroup("ЛОКАЛЬНАЯ МОДЕЛЬ", accent) {
                        Text("Qwen3 · локальная модель", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Text("Модель загружается один раз на устройство. После загрузки генерация работает локально.", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .56f))
                        if (!engineAvailable) {
                            Text("Локальный движок недоступен на этом устройстве. Обычная статистика работает без модели.", color = Color(0xFFD45C57), fontSize = 12.sp)
                        } else when (val state = modelState) {
                            ModelState.Checking -> Text("Проверяю модель…", fontSize = 12.sp)
                            ModelState.NotDownloaded -> {
                                Text("Для первого AI-отчёта нужно скачать Qwen3-0.6B Q8_0 (примерно 639 МБ).", fontSize = 11.sp)
                                Button(onClick = { scope.launch { manager.download { newState -> modelState = newState; if (newState !is ModelState.Downloading) DeveloperConsole.record("INFO", "Qwen", "Model state: ${newState::class.simpleName}") } } }, colors = ButtonDefaults.buttonColors(containerColor = accent), modifier = Modifier.fillMaxWidth()) { Text("Скачать модель · 639 МБ") }
                            }
                            is ModelState.Downloading -> {
                                Text("Скачиваю Qwen… ${ (state.progress * 100).toInt() }%", fontSize = 12.sp)
                                LinearProgressIndicator(progress = { state.progress }, modifier = Modifier.fillMaxWidth(), color = accent)
                                TextButton(onClick = { manager.cancel() }) { Text("Отменить", color = accent) }
                            }
                            ModelState.Verifying -> Text("Проверяю контрольную сумму…", fontSize = 12.sp)
                            ModelState.Ready -> {
                                Text("Qwen установлена и готова к работе.", fontSize = 11.sp, color = Color(0xFF29956B))
                                if (generatedReport != null) Text("Нейроотчёт готов.", fontSize = 12.sp, color = Color(0xFF29956B))
                                Button(onClick = {
                                    scope.launch {
                                        generating = true; errorText = null; generatedReport = null
                                        try {
                                            check(LocalQwenEngine.hasMemoryHeadroom(context)) {
                                                "Недостаточно свободной оперативной памяти для локальной модели. Закройте фоновые приложения и повторите попытку."
                                            }
                                            DeveloperConsole.record("INFO", "Qwen", "Report inference started")
                                            val engine = LocalQwenEngine()
                                            val outputs = engine.generateBatch(
                                                manager.localModelPath,
                                                FinancialReportBuilder.advisorPrompts(stats, store.settings.currency)
                                            )
                                            generatedReport = FinancialReportBuilder.advisorReport(outputs, stats, store.settings.currency)
                                            DeveloperConsole.record("INFO", "Qwen", "Report inference completed")
                                        } catch (e: CancellationException) {
                                            throw e
                                        } catch (e: LinkageError) {
                                            DeveloperConsole.record("ERROR", "Qwen", "Native runtime linkage failed (${e::class.java.simpleName})")
                                            errorText = "Не удалось запустить локальный движок. Обычная статистика остаётся доступной."
                                        } catch (e: OutOfMemoryError) {
                                            DeveloperConsole.record("ERROR", "Qwen", "Report inference ran out of memory")
                                            errorText = "Не хватило оперативной памяти. Закройте фоновые приложения и попробуйте ещё раз."
                                        } catch (e: Exception) {
                                            val causedByOom = generateSequence(e as Throwable?) { it.cause }.any { it is OutOfMemoryError }
                                            DeveloperConsole.record("ERROR", "Qwen", "Report inference failed (${e::class.java.simpleName})")
                                            errorText = if (causedByOom) {
                                                "Не хватило оперативной памяти. Закройте фоновые приложения и попробуйте ещё раз."
                                            } else {
                                                e.message ?: "Не удалось сгенерировать отчёт"
                                            }
                                        } finally {
                                            generating = false
                                        }
                                    }
                                }, enabled = !generating, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = accent)) {
                                    Text(if (generating) "Генерирую…" else "Сформировать нейроотчёт")
                                }
                            }
                            is ModelState.Failed -> {
                                Text(state.message, color = Color(0xFFD45C57), fontSize = 11.sp)
                                Button(onClick = { scope.launch { manager.download { newState -> modelState = newState; if (newState !is ModelState.Downloading) DeveloperConsole.record("INFO", "Qwen", "Model state: ${newState::class.simpleName}") } } }, colors = ButtonDefaults.buttonColors(containerColor = accent)) { Text("Повторить") }
                            }
                        }
                        errorText?.let { Text(it, color = Color(0xFFD45C57), fontSize = 11.sp) }
                        if (generatedReport != null) TextButton(onClick = { generatedReport = null }) { Text("Очистить отчёт", color = accent) }
                        if (engineAvailable && (modelState == ModelState.Ready || modelState is ModelState.Failed)) {
                            TextButton(enabled = !generating, onClick = {
                                modelState = ModelState.Verifying
                                generatedReport = null
                                scope.launch { modelState = manager.delete() }
                            }) { Text("Удалить модель · освободить около 639 МБ", color = Color(0xFFD45C57), fontSize = 11.sp) }
                        }
                    }
                }
                generatedReport?.let { report ->
                    if (report.ruleFallbackCount > 0) item {
                        Text("Некоторые формулировки модели не прошли проверку. Они заменены правилами приложения и помечены в отчёте.", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .65f))
                    }
                    item { ReportTextSection("ОБЩАЯ КАРТИНА", report.summary, accent) }
                    item { ReportListSection("ГДЕ УДАЛОСЬ СЭКОНОМИТЬ", report.positiveChanges, accent, Color(0xFF319A71), "В переданных данных нет категорий, где фактические расходы ниже плана.") }
                    if (stats.overLimitCategories.isNotEmpty()) item { ReportListSection("ГДЕ ПРЕВЫШЕН ЛИМИТ", report.attentionPoints, accent, Color(0xFFD45C57), "В переданных данных не обнаружено категорий с перерасходом.") }
                    item { ReportListSection("ДИНАМИКА", report.trends, accent, accent, "Для сравнения разных месяцев нужны данные за несколько отдельных периодов.") }
                    item { ReportListSection("КАК СОКРАТИТЬ РАСХОДЫ", report.recommendations, accent, Color(0xFF319A71), "Нет конкретных рекомендаций, которые можно обосновать имеющимися данными.") }
                    if (report.conclusion.isNotBlank()) item { ReportTextSection("ИТОГ И ПРИОРИТЕТ", report.conclusion, accent) }
                }
            }
        } else {
            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item {
                    SettingsGroup("ОБЩАЯ КАРТИНА", accent) {
                        if (stats.isPartialMonth) Text("Неполный месяц · прошло ${stats.daysElapsed} из ${stats.daysInMonth} дней", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .55f))
                        CompareRow("Ожидаемые расходы · ${stats.expectedCount}", stats.expected, store.settings.currency, accent)
                        CompareRow("Реальные затраты · ${stats.actualCount}", stats.actual, store.settings.currency, accent)
                        if (stats.isPartialMonth) CompareRow("План на весь месяц", stats.expectedFullMonth, store.settings.currency, accent)
                        HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = .1f))
                        Text(when { stats.difference > 0 -> "Превышение лимита"; stats.difference < 0 -> "Экономия"; else -> "Разница" }, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .6f))
                        val absoluteDifference = if (stats.difference == Long.MIN_VALUE) Long.MAX_VALUE else abs(stats.difference)
                        Text(MoneyFormatter.format(absoluteDifference, store.settings.currency), fontSize = 25.sp, fontWeight = FontWeight.Bold, color = when { stats.difference > 0 -> Color(0xFFD45C57); stats.difference < 0 -> Color(0xFF319A71); else -> MaterialTheme.colorScheme.onSurface })
                        if (stats.difference == 0L) Text("Ожидаемые и реальные затраты совпадают.", fontSize = 11.sp)
                    }
                }
                item {
                    SettingsGroup("ПО КАТЕГОРИЯМ", accent) {
                        if (stats.categories.isEmpty()) Text("За этот месяц пока нет записей.", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .55f))
                        stats.categories.forEach { c ->
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("${categoryEmoji(c.category)}  ${c.category.title}", Modifier.weight(1f), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                    Text(if (c.difference > 0) "+${MoneyFormatter.format(c.difference, store.settings.currency)}" else MoneyFormatter.format(c.difference, store.settings.currency), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = if (c.difference > 0) Color(0xFFD45C57) else Color(0xFF319A71))
                                }
                                Text("План ${MoneyFormatter.format(c.expected, store.settings.currency)} · факт ${MoneyFormatter.format(c.actual, store.settings.currency)}", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .55f))
                            }
                        }
                    }
                }
                item {
                    SettingsGroup("РАЗБОР", accent) {
                        val overs = stats.categories.filter { it.difference > 0 }
                        if (overs.isEmpty()) Text("Категорий выше ожидаемого уровня нет.", fontSize = 12.sp, color = Color(0xFF319A71))
                        else overs.forEach { Text("🔴 ${it.category.title}: превышение ${MoneyFormatter.format(it.difference, store.settings.currency)}", fontSize = 11.sp) }
                        val savings = stats.categories.filter { it.difference < 0 }.maxByOrNull { safeAbsoluteLong(it.difference) }
                        if (savings != null) Text("🟢 Наибольшая экономия: ${savings.category.title} — ${MoneyFormatter.format(safeAbsoluteLong(savings.difference), store.settings.currency)}", fontSize = 11.sp)
                    }
                }
                item { AnalyticsDetailsSection(store, accent) }
            }
        }
    }
}


@Composable
private fun ReportTextSection(title: String, content: String, accent: Color) {
    SettingsGroup(title, accent) {
        Text(content, fontSize = 13.sp, lineHeight = 20.sp, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun ReportListSection(title: String, items: List<String>, accent: Color, tint: Color, emptyText: String) {
    SettingsGroup(title, accent) {
        if (items.isEmpty()) {
            Text(emptyText, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .60f), lineHeight = 17.sp)
        } else {
            items.forEach { item ->
                Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("•", color = tint, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    Text(item, Modifier.weight(1f), fontSize = 12.sp, lineHeight = 18.sp)
                }
            }
        }
    }
}

@Composable
private fun SmileRainOverlay() {
    val transition = rememberInfiniteTransition(label = "smile-rain")
    val elapsed by transition.animateFloat(
        initialValue = 0f,
        targetValue = 2.35f,
        animationSpec = infiniteRepeatable(
            animation = tween(2350, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "smile-rain-progress"
    )
    Canvas(Modifier.fillMaxSize()) {
        val native = drawContext.canvas.nativeCanvas
        val width = size.width.toDouble()
        val height = size.height.toDouble()
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            textAlign = android.graphics.Paint.Align.CENTER
            typeface = android.graphics.Typeface.create("sans-serif-rounded", android.graphics.Typeface.BOLD)
        }
        for (index in 0 until 44) {
            val seed = index.toDouble()
            val delay = smileRandom(seed, 1.0) * .34
            val duration = 1.45 + smileRandom(seed, 2.0) * .50
            val progress = (elapsed - delay) / duration
            if (progress !in 0.0..1.0) continue
            val fall = progress * .62 + progress * progress * .38
            val lane = (seed + .5) / 44.0
            val jitter = (smileRandom(seed, 3.0) - .5) * width / 44.0 * 1.8
            val baseX = (lane * width + jitter).coerceIn(12.0, width - 12.0)
            val swayPhase = smileRandom(seed, 4.0) * PI * 2
            val sway = sin(progress * PI * 2.2 + swayPhase) * 13.0
            val drift = (smileRandom(seed, 5.0) - .5) * 30.0 * progress
            val x = (baseX + sway + drift).coerceIn(10.0, width - 10.0).toFloat()
            val y = (-38.0 + fall * (height + 76.0)).toFloat()
            val fadeIn = (progress / .12).coerceAtMost(1.0)
            val fadeOut = ((1.0 - progress) / .17).coerceAtMost(1.0)
            paint.alpha = (255 * minOf(fadeIn, fadeOut) * .94).toInt().coerceIn(0, 255)
            paint.textSize = with(this) { (13.0 + smileRandom(seed, 6.0) * 7.0).toFloat().sp.toPx() }
            val rotation = ((smileRandom(seed, 7.0) - .5) * 18.0).toFloat()
            native.withRotation(rotation, x, y) {
                drawText(":)", x, y, paint)
            }
        }
    }
}

private fun smileRandom(seed: Double, salt: Double): Double {
    val value = sin(seed * 127.1 + salt * 311.7) * 43_758.5453
    return value - floor(value)
}
