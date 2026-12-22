package com.xsr.expensemanager

import android.content.ContentValues
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.room.*
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Entity(tableName = "expenses")
data class Expense(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val date: String,
    val odometer: Double,
    val petrolRate: Double,
    val petrolAmount: Double,
    val otherAmount: Double,
    val category: String,
    val notes: String
)

@Dao
interface ExpenseDao {
    @Query("SELECT * FROM expenses ORDER BY date DESC, id DESC")
    suspend fun all(): List<Expense>
    @Query("SELECT * FROM expenses ORDER BY date ASC, id ASC")
    suspend fun chronological(): List<Expense>
    @Insert suspend fun insert(item: Expense)
    @Insert suspend fun insertAll(items: List<Expense>)
    @Query("DELETE FROM expenses") suspend fun clear()
    @Query("SELECT * FROM expenses WHERE date >= :from AND date <= :to ORDER BY date ASC, id ASC")
    suspend fun between(from: String, to: String): List<Expense>
    @Query("SELECT COUNT(*) FROM expenses") suspend fun count(): Int
}

@Database(entities = [Expense::class], version = 1, exportSchema = false)
abstract class AppDb : RoomDatabase() {
    abstract fun dao(): ExpenseDao
    companion object {
        @Volatile private var INSTANCE: AppDb? = null
        fun get(context: android.content.Context): AppDb =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(context.applicationContext, AppDb::class.java, "xsr_expenses.db")
                    .build().also { INSTANCE = it }
            }
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val db = AppDb.get(this)
        setContent { XsrApp(db) }
    }
}

private val navy = Color(0xFF101923)
private val panel = Color(0xFF1C2A38)
private val orange = Color(0xFFFF9F1C)
private val pale = Color(0xFFEAF0F6)

@Composable
fun XsrApp(db: AppDb) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var rows by remember { mutableStateOf(listOf<Expense>()) }
    var page by remember { mutableStateOf("Home") }
    var message by remember { mutableStateOf("") }
    var fromDate by remember { mutableStateOf("2026-01-01") }
    var toDate by remember { mutableStateOf(SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())) }

    suspend fun refresh() { rows = db.dao().all() }
    LaunchedEffect(Unit) { refresh() }

    val backupLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            try {
                val arr = JSONArray()
                db.dao().chronological().forEach { e ->
                    arr.put(JSONObject().apply {
                        put("date", e.date); put("odometer", e.odometer); put("petrolRate", e.petrolRate)
                        put("petrolAmount", e.petrolAmount); put("otherAmount", e.otherAmount)
                        put("category", e.category); put("notes", e.notes)
                    })
                }
                context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(arr.toString(2)) }
                message = "Backup saved. Google Drive തിരഞ്ഞെടുക്കുകയാണെങ്കിൽ അവിടെ സൂക്ഷിക്കാം."
            } catch (ex: Exception) { message = "Backup failed: ${ex.localizedMessage}" }
        }
    }
    val restoreLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            try {
                val raw = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: "[]"
                val arr = JSONArray(raw)
                val restored = (0 until arr.length()).map { i ->
                    val o = arr.getJSONObject(i)
                    Expense(date=o.getString("date"), odometer=o.optDouble("odometer"),
                        petrolRate=o.optDouble("petrolRate"), petrolAmount=o.optDouble("petrolAmount"),
                        otherAmount=o.optDouble("otherAmount"), category=o.optString("category"),
                        notes=o.optString("notes"))
                }
                db.dao().clear(); db.dao().insertAll(restored); refresh()
                message = "Backup restored successfully."
            } catch (ex: Exception) { message = "Restore failed: ${ex.localizedMessage}" }
        }
    }
    val totalPetrol = rows.sumOf { it.petrolAmount }
    val totalOther = rows.sumOf { it.otherAmount }
    val totalCost = totalPetrol + totalOther
    val chronological = rows.sortedWith(compareBy<Expense> { it.date }.thenBy { it.id })
    val odometerRows = chronological.filter { it.odometer > 0 }
    val distance = if (odometerRows.size >= 2) (odometerRows.last().odometer - odometerRows.first().odometer).coerceAtLeast(0.0) else 0.0
    // Full-tank method: first recorded fill establishes the baseline; use later fills for mileage.
    val mileageLitres = odometerRows.drop(1).sumOf { if (it.petrolRate > 0) it.petrolAmount / it.petrolRate else 0.0 }
    val totalLitres = rows.sumOf { if (it.petrolRate > 0) it.petrolAmount / it.petrolRate else 0.0 }
    val mileage = if (mileageLitres > 0) distance / mileageLitres else 0.0

    MaterialTheme(colorScheme = darkColorScheme(
        primary = orange, background = navy, surface = panel, onSurface = pale,
        onBackground = pale, secondary = Color(0xFF62C6A5)
    )) {
        Scaffold(containerColor = navy, bottomBar = {
            NavigationBar(containerColor = panel) {
                listOf("Home", "Add", "Reports", "Backup").forEach { item ->
                    NavigationBarItem(selected = page == item, onClick = { page = item },
                        icon = { Text(when(item) { "Home" -> "⌂"; "Add" -> "+"; "Reports" -> "▤"; else -> "☁" }, fontSize = 20.sp) },
                        label = { Text(item) })
                }
            }
        }) { pad ->
            Column(Modifier.fillMaxSize().padding(pad).padding(16.dp)) {
                Text("XSR EXPENSE MANAGER", color = orange, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                when(page) {
                    "Home" -> {
                        Text("Your ride. Your records.", color = pale, fontSize = 25.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(14.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Metric("TOTAL COST", "₹${"%,.2f".format(totalCost)}", Modifier.weight(1f))
                            Metric("PETROL COST", "₹${"%,.2f".format(totalPetrol)}", Modifier.weight(1f))
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Metric("DISTANCE", "${"%.1f".format(distance)} KM", Modifier.weight(1f))
                            Metric("AVG. MILEAGE", "${"%.2f".format(mileage)} KM/L", Modifier.weight(1f))
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Metric("OTHER COST", "₹${"%,.2f".format(totalOther)}", Modifier.weight(1f))
                            Metric("FUEL USED", "${"%.2f".format(totalLitres)} L", Modifier.weight(1f))
                        }
                        Spacer(Modifier.height(18.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Recent entries", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                            TextButton(onClick = { page = "Add" }) { Text("+ ADD EXPENSE") }
                        }
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(rows.take(8)) { ExpenseRow(it) }
                        }
                    }
                    "Add" -> AddPage(onSave = { e ->
                        scope.launch { db.dao().insert(e); refresh(); message = "Expense added successfully."; page = "Home" }
                    })
                    "Reports" -> {
                        Text("Date-to-Date PDF Report", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(12.dp))
                        OutlinedTextField(fromDate, { fromDate = it }, label = { Text("From date (YYYY-MM-DD)") }, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(toDate, { toDate = it }, label = { Text("To date (YYYY-MM-DD)") }, modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(12.dp))
                        Button(onClick = {
                            try {
                                val reportRows = rows.filter { it.date >= fromDate && it.date <= toDate }.sortedBy { it.date }
                                val pdf = makePdf(reportRows, fromDate, toDate)
                                val file = java.io.File(context.cacheDir, "XSR_Report_${fromDate}_to_${toDate}.pdf")
                                file.writeBytes(pdf)
                                val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.provider", file)
                                val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                    type = "application/pdf"; putExtra(android.content.Intent.EXTRA_STREAM, uri)
                                    addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                context.startActivity(android.content.Intent.createChooser(intent, "Share / Save PDF Report"))
                            } catch (ex: Exception) { message = "Check date format: YYYY-MM-DD" }
                        }, modifier = Modifier.fillMaxWidth()) { Text("GENERATE & SHARE PDF") }
                        Text("Matching entries: ${rows.count { it.date >= fromDate && it.date <= toDate }}", color = pale)
                        Spacer(Modifier.height(8.dp))
                        rows.filter { it.date >= fromDate && it.date <= toDate }.forEach { ExpenseRow(it) }
                    }
                    else -> {
                        Text("Backup & Restore", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        Text("Offline records are stored on this phone. Choose Google Drive in the file picker to keep a cloud copy.", color = pale)
                        Spacer(Modifier.height(18.dp))
                        Button(onClick = { backupLauncher.launch("XSR_Expense_Backup.json") }, modifier = Modifier.fillMaxWidth()) { Text("BACKUP TO GOOGLE DRIVE / FILES") }
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(onClick = { restoreLauncher.launch(arrayOf("application/json", "text/*")) }, modifier = Modifier.fillMaxWidth()) { Text("RESTORE FROM BACKUP") }
                        Text("Restore replaces the current local records with the selected backup.", color = Color.LightGray, fontSize = 12.sp)
                    }
                }
                if(message.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(message, color = orange, fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
fun Metric(label: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier, colors = CardDefaults.cardColors(containerColor = panel), shape = RoundedCornerShape(16.dp)) {
        Column(Modifier.padding(14.dp)) {
            Text(label, color = Color(0xFF9FB0C0), fontSize = 10.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(5.dp))
            Text(value, color = pale, fontSize = 19.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun ExpenseRow(e: Expense) {
    Card(colors = CardDefaults.cardColors(containerColor = panel), shape = RoundedCornerShape(12.dp)) {
        Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Column(Modifier.weight(1f)) {
                Text("${e.date} • ${e.category}", color = orange, fontWeight = FontWeight.Bold)
                Text(e.notes.ifBlank { "No notes" }, color = pale, fontSize = 12.sp)
                if(e.odometer > 0) Text("Odometer: ${e.odometer} KM", color = Color.LightGray, fontSize = 11.sp)
            }
            Text("₹${"%.2f".format(e.petrolAmount + e.otherAmount)}", color = pale, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun AddPage(onSave: (Expense) -> Unit) {
    var date by remember { mutableStateOf(SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())) }
    var odo by remember { mutableStateOf("") }
    var rate by remember { mutableStateOf("107") }
    var petrol by remember { mutableStateOf("") }
    var other by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("Petrol") }
    var notes by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    Column {
        Text("Add Expense", fontSize = 23.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { Field(date, { date = it }, "Date (YYYY-MM-DD)") }
            item { Field(odo, { odo = it }, "Odometer reading (KM)", true) }
            item { Field(rate, { rate = it }, "Petrol rate (₹ / L)", true) }
            item { Field(petrol, { petrol = it }, "Petrol amount (₹)", true) }
            item { Field(other, { other = it }, "Other expense (₹)", true) }
            item {
                Text("Category", color = pale)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("Petrol", "Service", "Repair", "Accessories", "Other").forEach { c ->
                        FilterChip(selected = category == c, onClick = { category = c }, label = { Text(c) })
                    }
                }
            }
            item { Field(notes, { notes = it }, "Notes / Description") }
            item {
                Button(onClick = {
                    val validDate = Regex("""\d{4}-\d{2}-\d{2}""").matches(date)
                    if (!validDate || (petrol.toDoubleOrNull() ?: 0.0) < 0 || (other.toDoubleOrNull() ?: 0.0) < 0) {
                        error = "Please enter a valid date and amounts."
                    } else {
                        onSave(Expense(date=date, odometer=odo.toDoubleOrNull() ?: 0.0,
                            petrolRate=rate.toDoubleOrNull() ?: 0.0, petrolAmount=petrol.toDoubleOrNull() ?: 0.0,
                            otherAmount=other.toDoubleOrNull() ?: 0.0, category=category, notes=notes))
                    }
                }, modifier = Modifier.fillMaxWidth()) { Text("SAVE EXPENSE") }
                if(error.isNotBlank()) Text(error, color = orange)
            }
        }
    }
}

@Composable
fun Field(value: String, onChange: (String) -> Unit, label: String, numeric: Boolean = false) {
    OutlinedTextField(value, onChange, label = { Text(label) }, modifier = Modifier.fillMaxWidth(),
        singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = if(numeric) KeyboardType.Decimal else KeyboardType.Text))
}

fun makePdf(items: List<Expense>, from: String, to: String): ByteArray {
    val doc = PdfDocument()
    val pageInfo = PdfDocument.PageInfo.Builder(595, 842, 1).create()
    var page = doc.startPage(pageInfo)
    var canvas = page.canvas
    val paint = Paint().apply { color = android.graphics.Color.BLACK; textSize = 11f }
    val bold = Paint(paint).apply { typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD); textSize = 16f }
    var y = 48f
    var pageNumber = 1
    canvas.drawText("XSR EXPENSE MANAGER", 40f, y, bold); y += 24
    paint.textSize = 11f
    canvas.drawText("Expense report: $from to $to", 40f, y, paint); y += 24
    val petrol = items.sumOf { it.petrolAmount }; val other = items.sumOf { it.otherAmount }
    canvas.drawText("Petrol: Rs %.2f   Other: Rs %.2f   Total: Rs %.2f".format(petrol, other, petrol+other), 40f, y, paint); y += 24
    canvas.drawText("DATE          ODOMETER      PETROL       OTHER       CATEGORY / NOTES", 40f, y, paint); y += 18
    items.forEach { e ->
        if (y > 790) {
            doc.finishPage(page)
            pageNumber += 1
            val next = PdfDocument.PageInfo.Builder(595, 842, pageNumber).create()
            page = doc.startPage(next); canvas = page.canvas; y = 48f
        }
        val line = "${e.date}    ${e.odometer}    ${e.petrolAmount}    ${e.otherAmount}    ${e.category}: ${e.notes}"
        canvas.drawText(line.take(95), 40f, y, paint); y += 18
    }
    doc.finishPage(page)
    val out = java.io.ByteArrayOutputStream()
    doc.writeTo(out); doc.close()
    return out.toByteArray()
}
