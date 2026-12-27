package ir.farda
import android.app.*
import android.content.*
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import java.time.*

private fun post(c: Context, id: Int, channel: String, title: String, text: String, ongoing: Boolean) {
 val m = c.getSystemService(NotificationManager::class.java)
 m.createNotificationChannel(NotificationChannel("alert", "یادآوری‌ها", NotificationManager.IMPORTANCE_HIGH))
 m.createNotificationChannel(NotificationChannel("quiet", "برنامهٔ دائمی", NotificationManager.IMPORTANCE_LOW))
 val open = PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
 val n = NotificationCompat.Builder(c, channel).setSmallIcon(R.drawable.cal).setContentTitle(title)
  .setContentText(text.lineSequence().first()).setStyle(NotificationCompat.BigTextStyle().bigText(text))
  .setContentIntent(open).setOngoing(ongoing).setAutoCancel(!ongoing).build()
 try { NotificationManagerCompat.from(c).notify(id, n) } catch (_: SecurityException) {}
}

suspend fun summary(c: Context, alert: Boolean) {
 val p = c.ds.data.first()
 val persist = p[PERSIST] ?: true
 val d = LocalDate.now().plusDays(1)
 val list = Db.get(c).dao().all().on(d, p[FLIP] ?: false)
 val m = NotificationManagerCompat.from(c)
 if (alert || !persist) m.cancel(1)
 if ((!alert && !persist) || (list.isEmpty() && p[HIDE] == true)) { m.cancel(1); return }
 val text = if (list.isEmpty()) "فردا کلاس نداری، استراحت کن! 😎" else
  list.joinToString("\n\n") { "${dots[it.color]} ${it.name}\n${it.start} تا ${it.end} — ${it.room}" } + "\n\n🎒 فردا ${list.size} کلاس داری!"
 post(c, 1, if (alert) "alert" else "quiet", "📚 برنامه فردا | ${days[dayIndex(d)]}", text, persist)
}

private data class Event(val at: LocalDateTime, val type: Int, val lesson: Lesson? = null)

private suspend fun events(c: Context): List<Event> {
 val p = c.ds.data.first()
 val time = LocalTime.parse(p[TIME] ?: "20:00")
 val all = Db.get(c).dao().all()
 return (0L..15L).flatMap { i ->
  val d = LocalDate.now().minusDays(1).plusDays(i)
  listOf(Event(d.atTime(time), 1), Event(d.atStartOfDay(), 0)) +
   all.on(d, p[FLIP] ?: false).filter { it.remind > 0 }.map {
    Event(d.atTime(LocalTime.parse(it.start)).minusMinutes(it.remind.toLong()), 2, it) }
 }
}

suspend fun schedule(c: Context, after: LocalDateTime = LocalDateTime.now()) {
 val next = events(c).filter { it.at > after }.minOfOrNull { it.at } ?: return
 val am = c.getSystemService(AlarmManager::class.java)
 val pi = PendingIntent.getBroadcast(c, 1, Intent(c, Receiver::class.java).setAction("FIRE").putExtra("at", next.toString()),
  PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
 val ms = next.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
 if (android.os.Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms())
  am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, ms, pi)
 else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, ms, pi)
}

class Receiver : BroadcastReceiver() {
 override fun onReceive(c: Context, i: Intent) {
  val done = goAsync()
  CoroutineScope(Dispatchers.IO).launch {
   try {
    if (i.action == "FIRE") {
     val at = LocalDateTime.parse(i.getStringExtra("at"))
     val due = events(c).filter { it.at == at }
     if (due.any { it.type == 0 }) summary(c, false)
     if (due.any { it.type == 1 }) summary(c, true)
     due.mapNotNull { it.lesson }.forEach {
      post(c, 100 + it.id, "alert", "⏰ تا شروع ${it.name} ${it.remind} دقیقه مانده!", "📍 ${it.room} | ساعت ${it.start}", false) }
     schedule(c, maxOf(at, LocalDateTime.now()))
    } else { summary(c, false); schedule(c) }
   } finally { done.finish() }
  }
 }
}
