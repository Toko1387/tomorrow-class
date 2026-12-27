package ir.farda
import android.app.*
import android.content.Intent
import android.icu.text.SimpleDateFormat
import android.icu.util.ULocale
import android.net.Uri
import android.os.*
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.*
import androidx.compose.ui.unit.*
import androidx.datastore.preferences.core.*
import androidx.lifecycle.*
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime

class Vm(private val app: Application) : AndroidViewModel(app) {
 private val dao = Db.get(app).dao()
 val lessons = dao.flow()
 val prefs = app.ds.data
 private suspend fun refresh() { summary(app, false); schedule(app) }
 fun sync() = viewModelScope.launch { refresh() }
 fun save(l: Lesson) = viewModelScope.launch { dao.save(l); refresh() }
 fun delete(l: Lesson) = viewModelScope.launch { dao.delete(l); refresh() }
 fun <T> set(k: Preferences.Key<T>, v: T) = viewModelScope.launch { app.ds.edit { it[k] = v }; refresh() }
}

fun time(s: String): String? = runCatching {
 val t = s.map { if (it.isDigit()) Character.getNumericValue(it).toString() else it.toString() }.joinToString("")
 LocalTime.parse(t.trim().padStart(5, '0')).toString()
}.getOrNull()

class MainActivity : ComponentActivity() {
 override fun onCreate(b: Bundle?) {
  super.onCreate(b)
  val ask = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}
  if (Build.VERSION.SDK_INT >= 33) ask.launch(android.Manifest.permission.POST_NOTIFICATIONS)
  setContent {
   val dark = isSystemInDarkTheme()
   val colors = if (dark) darkColorScheme(primary = androidx.compose.ui.graphics.Color(0xFFBDB5FF))
    else lightColorScheme(primary = androidx.compose.ui.graphics.Color(0xFF5B4FE0))
   MaterialTheme(colors) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) { Screen() }
   }
  }
 }
}

@Composable fun Screen(vm: Vm = viewModel()) {
 val all by vm.lessons.collectAsState(emptyList())
 val p by vm.prefs.collectAsState(emptyPreferences())
 var tab by remember { mutableIntStateOf(0) }
 var edit by remember { mutableStateOf<Lesson?>(null) }
 val c = LocalContext.current
 LaunchedEffect(Unit) { vm.sync() }
 val flip = p[FLIP] ?: false
 val today = LocalDate.now()
 Scaffold(
  bottomBar = { NavigationBar { listOf("🏠" to "خانه", "📅" to "هفتگی", "⚙️" to "تنظیمات").forEachIndexed { i, x ->
   NavigationBarItem(tab == i, { tab = i }, { Text(x.first) }, label = { Text(x.second) }) } } },
  floatingActionButton = { if (tab < 2) FloatingActionButton({ edit = Lesson(name = "", day = dayIndex(today), start = "08:00", end = "09:30") }) { Text("+", fontSize = 28.sp) } }
 ) { pad ->
  LazyColumn(Modifier.padding(pad).fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
   fun section(title: String, list: List<Lesson>) {
    item { Text(title, style = MaterialTheme.typography.titleMedium) }
    if (list.isEmpty()) item { Text("کلاسی نیست 😎") }
    items(list) { l -> Card(Modifier.fillMaxWidth().clickable { edit = l }) {
     Text("${dots[l.color]} ${l.name}${if (l.active) "" else " (غیرفعال)"}\n${l.start} تا ${l.end}  ${l.room}  ${l.teacher}", Modifier.padding(16.dp)) } }
   }
   when (tab) {
    0 -> {
     item { Text(SimpleDateFormat("EEEE d MMMM y", ULocale("fa_IR@calendar=persian")).format(java.util.Date()), style = MaterialTheme.typography.headlineSmall) }
     val next = all.on(today, flip).firstOrNull { LocalTime.parse(it.start) > LocalTime.now() }
     if (next != null) item { val m = java.time.Duration.between(LocalTime.now(), LocalTime.parse(next.start)).toMinutes()
      Text("کلاس بعدی: ${next.name}، ${m / 60} ساعت و ${m % 60} دقیقهٔ دیگر") }
     section("امروز", all.on(today, flip))
     val t = all.on(today.plusDays(1), flip)
     section("فردا (${t.size} کلاس)", t)
    }
    1 -> days.forEachIndexed { i, d -> section(if (i == dayIndex(today)) "● $d (امروز)" else d, all.filter { it.day == i }) }
    else -> item {
     var t by remember(p[TIME]) { mutableStateOf(p[TIME] ?: "20:00") }
     Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
      OutlinedTextField(t, { t = it }, label = { Text("ساعت اعلان فردا") })
      Button({ time(t)?.let { vm.set(TIME, it); Toast.makeText(c, "ذخیره شد", 0).show() } ?: Toast.makeText(c, "ساعت نادرست", 0).show() }) { Text("ذخیره") }
      Toggle("اعلان دائمی", p[PERSIST] ?: true) { vm.set(PERSIST, it) }
      Toggle("بدون اعلان در روز بدون کلاس", p[HIDE] ?: false) { vm.set(HIDE, it) }
      Toggle("این هفته ${if (oddWeek(today, flip)) "فرد" else "زوج"} است (تغییر)", flip) { vm.set(FLIP, it) }
      if (Build.VERSION.SDK_INT >= 31 && !c.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()) {
       Text("بدون مجوز زمان‌بندی دقیق، اعلان ممکن است دیر برسد.")
       Button({ c.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${c.packageName}"))) }) { Text("دادن مجوز") }
      }
      Button({ c.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, c.packageName)) }) { Text("مجوز، صدا و لرزش") }
     }
    }
   }
  }
 }
 edit?.let { l -> Editor(l, all, { edit = null }, { vm.save(it); edit = null }, { vm.delete(l); edit = null }) }
}

@Composable fun Toggle(label: String, on: Boolean, set: (Boolean) -> Unit) =
 Row { Text(label, Modifier.weight(1f)); Switch(on, set) }

@Composable fun Editor(l: Lesson, all: List<Lesson>, close: () -> Unit, save: (Lesson) -> Unit, delete: () -> Unit) {
 var v by remember { mutableStateOf(l) }
 val c = LocalContext.current
 @Composable fun field(label: String, value: String, set: (String) -> Unit) =
  OutlinedTextField(value, set, label = { Text(label) }, singleLine = true)
 @Composable fun chips(options: List<String>, sel: Int, set: (Int) -> Unit) =
  Row(Modifier.horizontalScroll(rememberScrollState())) { options.forEachIndexed { i, s ->
   FilterChip(sel == i, { set(i) }, { Text(s) }, Modifier.padding(end = 4.dp)) } }
 AlertDialog(onDismissRequest = close,
  confirmButton = { TextButton({
   val s = time(v.start); val e = time(v.end)
   if (v.name.isBlank() || s == null || e == null || s >= e) Toast.makeText(c, "نام و ساعت را درست وارد کنید", 0).show()
   else {
    if (all.any { it.id != v.id && it.active && it.day == v.day && (it.parity == 0 || v.parity == 0 || it.parity == v.parity) && it.start < e && s < it.end })
     Toast.makeText(c, "⚠️ تداخل با کلاس دیگر", 1).show()
    save(v.copy(start = s, end = e))
   } }) { Text("ذخیره") } },
  dismissButton = { Row {
   if (l.id != 0) TextButton(delete) { Text("حذف") }
   TextButton(close) { Text("انصراف") } } },
  text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
   field("نام درس", v.name) { v = v.copy(name = it) }
   chips(days, v.day) { v = v.copy(day = it) }
   field("شروع (08:00)", v.start) { v = v.copy(start = it) }
   field("پایان", v.end) { v = v.copy(end = it) }
   field("استاد", v.teacher) { v = v.copy(teacher = it) }
   field("کلاس / محل", v.room) { v = v.copy(room = it) }
   field("توضیحات", v.note) { v = v.copy(note = it) }
   chips(dots, v.color) { v = v.copy(color = it) }
   chips(listOf("هر هفته", "فرد", "زوج"), v.parity) { v = v.copy(parity = it) }
   Text("یادآوری (دقیقه قبل)")
   val mins = listOf(0, 5, 10, 15, 30, 60)
   chips(mins.map { if (it == 0) "خاموش" else "$it" }, mins.indexOf(v.remind)) { v = v.copy(remind = mins[it]) }
   Toggle("کلاس فعال", v.active) { v = v.copy(active = it) }
  } })
}
