package id.sekolah.cbt

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.AlertDialog
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.net.http.SslError
import android.os.Bundle
import android.view.View
import android.webkit.CookieManager
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import java.net.URI
import java.util.Locale
import kotlinx.coroutines.delay

/**
 * true  = ujian hanya tampil jika layar sudah "disematkan" (Home & Recents terkunci).
 * false = ujian tetap bisa dibuka walau penguncian layar tidak aktif.
 */
private const val WAJIB_KUNCI_LAYAR = true

/**
 * PIN pengawas: 4 angka, berbeda untuk setiap HARI dalam seminggu (Senin sampai Minggu).
 * PIN dihitung dari kunci rahasia di bawah ini. Nilainya harus SAMA dengan RAHASIA
 * di file pin-pengawas.html. Ganti dengan teks acak milik sekolah Anda sendiri.
 * Cara membuka dialog PIN: ketuk tulisan "EXAM CBT" di bilah atas 7 kali dengan cepat.
 */
private const val RAHASIA_PIN = "a26a55ae85aa903d7374"

/** Zona waktu sekolah untuk menentukan "hari ini": Asia/Jakarta (WIB), Asia/Makassar (WITA), Asia/Jayapura (WIT). */
private const val ZONA_WAKTU = "Asia/Jakarta"

/**
 * Daftar potongan alamat halaman yang menandakan siswa SUDAH mengirim jawaban.
 * Jika alamat halaman (jalur + parameter) mengandung salah satu teks ini, ujian dianggap selesai
 * dan siswa bisa menutup aplikasi sendiri. Moodle ditangani khusus di checkExamFinished().
 * Tambahkan pola untuk aplikasi CBT sekolah Anda, misalnya "/ujian/selesai".
 */
private val POLA_SELESAI = listOf("/formResponse")

private val Navy = Color(0xFF0B1B4D)
private val Blue = Color(0xFF2563EB)
private val DeepBlue = Color(0xFF1E40AF)
private val BarColor = Color(0xFF0F172A)

private val GuardColors = lightColorScheme(
    primary = Blue,
    onPrimary = Color.White,
    background = Color(0xFFF8FAFC),
    onBackground = Color(0xFF0F172A),
    surface = Color.White,
    onSurface = Color(0xFF0F172A),
    onSurfaceVariant = Color(0xFF64748B),
    outline = Color(0xFFCBD5E1),
    outlineVariant = Color(0xFFE2E8F0),
    error = Color(0xFFDC2626),
)

class MainActivity : ComponentActivity() {
    private val prefs by lazy { getSharedPreferences("meg_settings", MODE_PRIVATE) }
    private var browserOpen by mutableStateOf(false)
    private var pinned by mutableStateOf(false)
    private var examDone by mutableStateOf(false)
    private var activeAttemptId: String? = null
    private var pinSalah = 0
    private var pinTerkunciSampai = 0L
    private var startUrl by mutableStateOf("")
    private var activeWebView: WebView? = null
    private var allowedBases: Set<String> = emptySet()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    if (browserOpen && !examDone) {
                        Toast.makeText(
                            this@MainActivity,
                            "Tombol kembali dinonaktifkan selama ujian",
                            Toast.LENGTH_SHORT
                        ).show()
                    } else {
                        finish()
                    }
                }
            }
        )

        // Blokir screenshot & rekam layar biasa saat aplikasi tampil.
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)

        // Tampilan penuh layar; ikon status bar putih di atas latar biru gelap.
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = android.graphics.Color.TRANSPARENT
        window.navigationBarColor = android.graphics.Color.TRANSPARENT
        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }

        val savedUrl = prefs.getString("exam_url", "") ?: ""

        setContent {
            MaterialTheme(colorScheme = GuardColors) {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    ExamGuardApp(
                        initialUrl = savedUrl,
                        startUrl = startUrl,
                        browserOpen = browserOpen,
                        pinned = pinned,
                        examDone = examDone,
                        onOpen = { input ->
                            val parsed = normalizeUrl(input)
                            if (parsed == null) {
                                Toast.makeText(
                                    this@MainActivity,
                                    "Alamat ujian tidak valid",
                                    Toast.LENGTH_LONG
                                ).show()
                            } else {
                                allowedBases = trustedBases(parsed.host)
                                prefs.edit().putString("exam_url", parsed.toString()).apply()
                                startUrl = parsed.toString()
                                examDone = false
                                activeAttemptId = null
                                browserOpen = true
                                enterImmersiveMode()
                                startExamLock()
                                refreshPinned()
                            }
                        },
                        onExit = { confirmExitExam() },
                        onRequestPin = { startExamLock() },
                        onCheckPin = { refreshPinned() },
                        onPageUrl = { checkExamFinished(it) },
                        onCloseApp = { finishAndRemoveTask() },
                        onWebViewCreated = { activeWebView = it },
                        onWebViewDestroyed = { if (activeWebView === it) activeWebView = null },
                        isHostAllowed = { host -> isHostAllowed(host) }
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (examActive) {
            refreshPinned()
            // Jika kunci layar terlepas, minta lagi agar tombol Home tetap nonaktif.
            if (!isPinned()) startExamLock()
        }
    }

    override fun onStop() {
        super.onStop()
        if (examActive) recordViolation()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && examActive) {
            enterImmersiveMode()
            refreshPinned()
        }
    }

    private val examActive: Boolean
        get() = browserOpen && !examDone

    // ---- Deteksi ujian selesai (siswa keluar sendiri tanpa PIN) ----

    private fun checkExamFinished(url: String?) {
        if (url == null || examDone || !browserOpen) return
        val uri = Uri.parse(url)
        val path = uri.path ?: return
        val attempt = uri.getQueryParameter("attempt")
        when {
            // Moodle: catat nomor percobaan yang sedang dikerjakan.
            path.endsWith("/mod/quiz/attempt.php") || path.endsWith("/mod/quiz/summary.php") -> {
                if (!attempt.isNullOrBlank()) activeAttemptId = attempt
            }
            // Moodle: halaman hasil dari percobaan yang SAMA berarti jawaban sudah dikirim.
            path.endsWith("/mod/quiz/review.php") -> {
                if (!attempt.isNullOrBlank() && attempt == activeAttemptId) finishExam()
            }
            // Aplikasi CBT lain (termasuk Google Form): cocokkan dengan POLA_SELESAI.
            else -> {
                val query = uri.query
                val alamat = if (query.isNullOrEmpty()) path else "$path?$query"
                if (POLA_SELESAI.any { alamat.contains(it, ignoreCase = true) }) finishExam()
            }
        }
    }

    private fun finishExam() {
        examDone = true
        allowedBases = emptySet()
        stopExamLock()
        leaveImmersiveMode()
    }

    // ---- PIN pengawas harian ----

    private fun pinHariIni(): String {
        // 1 = Minggu, 2 = Senin, ... 7 = Sabtu
        val hari = java.util.Calendar
            .getInstance(java.util.TimeZone.getTimeZone(ZONA_WAKTU), Locale.US)
            .get(java.util.Calendar.DAY_OF_WEEK)
        val mac = javax.crypto.Mac.getInstance("HmacSHA256")
        mac.init(javax.crypto.spec.SecretKeySpec(RAHASIA_PIN.toByteArray(Charsets.UTF_8), "HmacSHA256"))
        val h = mac.doFinal("hari-$hari".toByteArray(Charsets.UTF_8))
        val n = ((h[0].toInt() and 0x7f) shl 24) or
            ((h[1].toInt() and 0xff) shl 16) or
            ((h[2].toInt() and 0xff) shl 8) or
            (h[3].toInt() and 0xff)
        return (n % 10000).toString().padStart(4, '0')
    }

    private fun recordViolation() {
        val count = prefs.getInt("local_violations", 0) + 1
        prefs.edit().putInt("local_violations", count).apply()
    }

    // ---- Penguncian layar (menonaktifkan Home & Recents) ----

    private fun startExamLock() {
        try {
            startLockTask()
        } catch (_: Exception) {
        }
    }

    private fun stopExamLock() {
        try {
            stopLockTask()
        } catch (_: Exception) {
        }
    }

    private fun isPinned(): Boolean {
        val am = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        return am.lockTaskModeState != ActivityManager.LOCK_TASK_MODE_NONE
    }

    private fun refreshPinned() {
        pinned = !WAJIB_KUNCI_LAYAR || isPinned()
    }

    // ---- Validasi alamat & domain ----

    private fun normalizeUrl(raw: String): URI? {
        var text = raw.trim()
        if (text.isEmpty()) return null
        if (!text.contains("://")) text = "https://$text"
        return try {
            val uri = URI(text)
            val okScheme = uri.scheme.equals("https", true) || uri.scheme.equals("http", true)
            if (okScheme && !uri.host.isNullOrBlank() && uri.userInfo == null) uri else null
        } catch (_: Exception) {
            null
        }
    }

    private val multiPartSuffixes = setOf(
        "sch.id", "co.id", "ac.id", "go.id", "or.id", "web.id", "my.id", "net.id",
        "mil.id", "desa.id", "biz.id", "co.uk", "com.au"
    )

    private fun baseDomain(host: String): String {
        val h = host.lowercase(Locale.ROOT)
        val isIp = h.contains(':') || h.matches(Regex("^\\d{1,3}(\\.\\d{1,3}){3}$"))
        if (isIp) return h
        val parts = h.split('.')
        if (parts.size <= 2) return h
        val lastTwo = parts.takeLast(2).joinToString(".")
        return if (lastTwo in multiPartSuffixes) parts.takeLast(3).joinToString(".") else lastTwo
    }

    // Domain yang boleh dibuka: domain utama beserta subdomainnya (misal halaman login SSO).
    private fun trustedBases(host: String): Set<String> {
        val base = baseDomain(host)
        return if (base == "google.com" || base == "forms.gle") {
            setOf("google.com", "forms.gle")
        } else {
            setOf(base)
        }
    }

    private fun isHostAllowed(host: String): Boolean {
        val h = host.lowercase(Locale.ROOT)
        return allowedBases.any { h == it || h.endsWith(".$it") }
    }

    private fun confirmExitExam() {
        val pinInput = android.widget.EditText(this).apply {
            hint = "PIN pengawas"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or
                android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD
        }
        AlertDialog.Builder(this)
            .setTitle("Khusus pengawas")
            .setMessage("Masukkan PIN untuk mengakhiri ujian.")
            .setView(pinInput)
            .setNegativeButton("Batal") { dialog, _ -> dialog.dismiss() }
            .setPositiveButton("Akhiri") { _, _ ->
                val sekarang = System.currentTimeMillis()
                if (sekarang < pinTerkunciSampai) {
                    Toast.makeText(this, "Terlalu banyak percobaan. Coba lagi beberapa menit lagi.", Toast.LENGTH_LONG).show()
                } else if (pinInput.text.toString() == pinHariIni()) {
                    pinSalah = 0
                    activeWebView?.stopLoading()
                    browserOpen = false
                    examDone = false
                    allowedBases = emptySet()
                    stopExamLock()
                    leaveImmersiveMode()
                } else {
                    pinSalah++
                    if (pinSalah >= 5) {
                        pinSalah = 0
                        pinTerkunciSampai = sekarang + 5 * 60 * 1000L
                        Toast.makeText(this, "PIN salah 5 kali. Dikunci selama 5 menit.", Toast.LENGTH_LONG).show()
                    } else {
                        Toast.makeText(this, "PIN salah", Toast.LENGTH_SHORT).show()
                    }
                }
            }.show()
    }

    private fun enterImmersiveMode() {
        WindowInsetsControllerCompat(window, window.decorView).let { controller ->
            controller.hide(WindowInsetsCompat.Type.systemBars())
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    private fun leaveImmersiveMode() {
        WindowInsetsControllerCompat(window, window.decorView).show(WindowInsetsCompat.Type.systemBars())
    }
}

@Composable
private fun ExamGuardApp(
    initialUrl: String,
    startUrl: String,
    browserOpen: Boolean,
    pinned: Boolean,
    examDone: Boolean,
    onOpen: (String) -> Unit,
    onExit: () -> Unit,
    onRequestPin: () -> Unit,
    onCheckPin: () -> Unit,
    onPageUrl: (String?) -> Unit,
    onCloseApp: () -> Unit,
    onWebViewCreated: (WebView) -> Unit,
    onWebViewDestroyed: (WebView) -> Unit,
    isHostAllowed: (String) -> Boolean,
) {
    var url by rememberSaveable { mutableStateOf(initialUrl) }

    // Selama ujian, cek terus apakah penguncian layar masih aktif.
    LaunchedEffect(browserOpen, examDone) {
        if (browserOpen && !examDone) {
            while (true) {
                onCheckPin()
                delay(600)
            }
        }
    }

    if (!browserOpen) {
        SetupScreen(
            url = url,
            onUrlChange = { url = it },
            onConnect = { onOpen(url) }
        )
    } else if (examDone) {
        FinishedScreen(onClose = onCloseApp)
    } else {
        ExamBrowserScreen(
            startUrl = startUrl,
            pinned = pinned,
            onPageUrl = onPageUrl,
            onExit = onExit,
            onRequestPin = onRequestPin,
            onWebViewCreated = onWebViewCreated,
            onWebViewDestroyed = onWebViewDestroyed,
            isHostAllowed = isHostAllowed,
        )
    }
}

@Composable
private fun ShieldLogo(
    modifier: Modifier = Modifier,
    shieldColor: Color = Blue,
    checkColor: Color = Color.White
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val shield = Path().apply {
            moveTo(w * 0.5f, 0f)
            lineTo(w * 0.92f, h * 0.16f)
            lineTo(w * 0.92f, h * 0.50f)
            cubicTo(w * 0.92f, h * 0.76f, w * 0.72f, h * 0.92f, w * 0.5f, h)
            cubicTo(w * 0.28f, h * 0.92f, w * 0.08f, h * 0.76f, w * 0.08f, h * 0.50f)
            lineTo(w * 0.08f, h * 0.16f)
            close()
        }
        drawPath(path = shield, color = shieldColor)
        val check = Path().apply {
            moveTo(w * 0.32f, h * 0.50f)
            lineTo(w * 0.45f, h * 0.63f)
            lineTo(w * 0.69f, h * 0.37f)
        }
        drawPath(
            path = check,
            color = checkColor,
            style = Stroke(width = w * 0.09f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}

@Composable
private fun LogoBadge(diameter: Int) {
    Box(
        modifier = Modifier
            .size(diameter.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.14f))
            .border(1.dp, Color.White.copy(alpha = 0.28f), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        ShieldLogo(
            modifier = Modifier.size((diameter * 0.55f).dp),
            shieldColor = Color.White,
            checkColor = DeepBlue
        )
    }
}

@Composable
private fun GradientBackground(content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Navy, DeepBlue, Blue)))
    ) {
        Canvas(Modifier.fillMaxSize()) {
            drawCircle(
                color = Color.White.copy(alpha = 0.06f),
                radius = size.width * 0.6f,
                center = Offset(size.width * 0.95f, size.height * 0.05f)
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.05f),
                radius = size.width * 0.45f,
                center = Offset(0f, size.height * 0.40f)
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.04f),
                radius = size.width * 0.5f,
                center = Offset(size.width, size.height * 0.95f)
            )
        }
        content()
    }
}

@Composable
private fun SetupScreen(
    url: String,
    onUrlChange: (String) -> Unit,
    onConnect: () -> Unit
) {
    GradientBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            LogoBadge(96)
            Spacer(Modifier.height(22.dp))
            Text(
                "EXAM CBT",
                fontSize = 30.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 4.sp,
                color = Color.White
            )
            Spacer(Modifier.height(10.dp))
            Text(
                "Ujian lebih fokus. Akses lebih terarah.",
                style = MaterialTheme.typography.titleSmall,
				fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                color = Color.White.copy(alpha = 0.95f)
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "Secure exam browser for your school platform",
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
                color = Color.White.copy(alpha = 0.65f)
            )
            Spacer(Modifier.height(32.dp))

            Card(
                modifier = Modifier.widthIn(max = 440.dp).fillMaxWidth(),
                shape = RoundedCornerShape(28.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                elevation = CardDefaults.cardElevation(defaultElevation = 12.dp)
            ) {
                Column(Modifier.padding(24.dp)) {
                    Text(
                        "Mulai Ujian",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Masukkan alamat ujian dari sekolah Anda",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(20.dp))
                    OutlinedTextField(
                        value = url,
                        onValueChange = onUrlChange,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        label = { Text("Alamat ujian") },
                        placeholder = { Text("https://ujian.sekolah.sch.id") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Uri,
                            imeAction = ImeAction.Go
                        ),
                        keyboardActions = KeyboardActions(onGo = { if (url.isNotBlank()) onConnect() }),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Blue,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                            focusedContainerColor = Color(0xFFF8FAFC),
                            unfocusedContainerColor = Color(0xFFF8FAFC)
                        )
                    )
                    Spacer(Modifier.height(20.dp))
                    Button(
                        onClick = onConnect,
                        enabled = url.isNotBlank(),
                        modifier = Modifier.fillMaxWidth().height(54.dp),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Text("MULAI UJIAN", fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
                    }
                }
            }

            Spacer(Modifier.height(24.dp))
            Text(
                "Berani Jujur • Berani Bertanggung Jawab",
                style = MaterialTheme.typography.labelMedium,
                color = Color.White.copy(alpha = 0.7f)
            )
			Spacer(Modifier.height(6.dp))
			Text(
    			"Regrets",
    			style = MaterialTheme.typography.labelSmall,
    			color = Color.White.copy(alpha = 0.7f)
			)
        }
    }
}

@Composable
private fun FinishedScreen(onClose: () -> Unit) {
    GradientBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            LogoBadge(96)
            Spacer(Modifier.height(24.dp))
            Text(
                "Ujian selesai",
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
            Spacer(Modifier.height(10.dp))
            Text(
                "Terima kasih. Anda sudah bisa menutup aplikasi.",
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                color = Color.White.copy(alpha = 0.8f)
            )
            Spacer(Modifier.height(28.dp))
            Button(
                onClick = onClose,
                modifier = Modifier.widthIn(max = 320.dp).fillMaxWidth().height(54.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = DeepBlue)
            ) {
                Text("TUTUP APLIKASI", fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
            }
        }
    }
}

@Composable
private fun LockOverlay(onRequestPin: () -> Unit) {
    GradientBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) { }
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            LogoBadge(88)
            Spacer(Modifier.height(24.dp))
            Text(
                "Penguncian layar diperlukan",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                color = Color.White
            )
            Spacer(Modifier.height(10.dp))
            Text(
                "Ketuk AKTIFKAN, lalu pilih Mulai pada kotak konfirmasi Android agar tombol Home terkunci selama ujian.",
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                color = Color.White.copy(alpha = 0.8f)
            )
            Spacer(Modifier.height(28.dp))
            Button(
                onClick = onRequestPin,
                modifier = Modifier.widthIn(max = 320.dp).fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = DeepBlue)
            ) {
                Text("AKTIFKAN", fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun ExamBrowserScreen(
    startUrl: String,
    pinned: Boolean,
    onPageUrl: (String?) -> Unit,
    onExit: () -> Unit,
    onRequestPin: () -> Unit,
    onWebViewCreated: (WebView) -> Unit,
    onWebViewDestroyed: (WebView) -> Unit,
    isHostAllowed: (String) -> Boolean,
) {
    val context = LocalContext.current
    var progress by remember { mutableIntStateOf(0) }
    var currentUrl by remember { mutableStateOf(startUrl) }
    var blockedMessage by remember { mutableStateOf("") }
    var webView by remember { mutableStateOf<WebView?>(null) }
    var tapCount by remember { mutableIntStateOf(0) }
    var lastTap by remember { mutableStateOf(0L) }

    Column(Modifier.fillMaxSize().background(BarColor).systemBarsPadding()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ShieldLogo(Modifier.size(24.dp), shieldColor = Color.White, checkColor = BarColor)
            Spacer(Modifier.width(10.dp))
            Column(
                Modifier
                    .weight(1f)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        val now = System.currentTimeMillis()
                        tapCount = if (now - lastTap < 1500) tapCount + 1 else 1
                        lastTap = now
                        if (tapCount >= 7) {
                            tapCount = 0
                            onExit()
                        }
                    }
            ) {
                Text(
                    "EXAM CBT",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.5.sp,
                    color = Color.White
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF22C55E))
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        Uri.parse(currentUrl).host ?: "",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFF94A3B8),
                        maxLines = 1
                    )
                }
            }
        }

        Box(Modifier.fillMaxWidth().height(4.dp).background(BarColor)) {
            if (progress in 1..99) {
                LinearProgressIndicator(
                    progress = { progress / 100f },
                    modifier = Modifier.fillMaxWidth(),
                    color = Color(0xFF60A5FA),
                    trackColor = Color(0xFF1E293B)
                )
            }
        }

        if (blockedMessage.isNotBlank()) {
            Text(
                blockedMessage,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF7F1D1D))
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                color = Color.White,
                style = MaterialTheme.typography.labelSmall
            )
        }

        Box(Modifier.weight(1f).fillMaxWidth()) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    WebView(ctx).apply {
                        webView = this
                        onWebViewCreated(this)
                        settings.javaScriptEnabled = true // Dibutuhkan oleh platform ujian berbasis web.
                        settings.domStorageEnabled = true
                        settings.databaseEnabled = true
                        settings.loadsImagesAutomatically = true
                        settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                        settings.allowFileAccess = false
                        settings.allowContentAccess = false
                        settings.javaScriptCanOpenWindowsAutomatically = false
                        settings.setSupportMultipleWindows(false)
                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                            settings.safeBrowsingEnabled = true
                        }
                        settings.cacheMode = WebSettings.LOAD_DEFAULT
                        CookieManager.getInstance().setAcceptCookie(true)
                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, false)
                        isLongClickable = false
                        setOnLongClickListener { true }

                        webChromeClient = object : WebChromeClient() {
                            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                progress = newProgress
                            }

                            override fun onCreateWindow(
                                view: WebView?,
                                isDialog: Boolean,
                                isUserGesture: Boolean,
                                resultMsg: android.os.Message?
                            ): Boolean = false
                        }
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                                val uri = request.url
                                val allowed = (uri.scheme.equals("https", true) || uri.scheme.equals("http", true)) &&
                                    !uri.host.isNullOrBlank() && isHostAllowed(uri.host!!)
                                if (!allowed) {
                                    blockedMessage = "Halaman di luar ujian diblokir"
                                    Toast.makeText(context, blockedMessage, Toast.LENGTH_SHORT).show()
                                    return true
                                }
                                blockedMessage = ""
                                return false
                            }

                            @Deprecated("Deprecated in Android API")
                            override fun shouldOverrideUrlLoading(view: WebView, url: String): Boolean {
                                val uri = Uri.parse(url)
                                val allowed = (uri.scheme.equals("https", true) || uri.scheme.equals("http", true)) &&
                                    !uri.host.isNullOrBlank() && isHostAllowed(uri.host!!)
                                if (!allowed) {
                                    blockedMessage = "Halaman di luar ujian diblokir"
                                    return true
                                }
                                return false
                            }

                            override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                                super.doUpdateVisitedHistory(view, url, isReload)
                                onPageUrl(url)
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                super.onPageFinished(view, url)
                                onPageUrl(url)
                            }

                            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                super.onPageStarted(view, url, favicon)
                                if (url != null) currentUrl = url
                            }

                            override fun onReceivedSslError(view: WebView?, handler: SslErrorHandler?, error: SslError?) {
                                handler?.cancel() // Jangan pernah melewati sertifikat HTTPS yang tidak valid.
                                blockedMessage = "Sertifikat HTTPS tidak valid"
                            }
                        }
                        loadUrl(startUrl)
                    }
                },
                update = { view ->
                    // Sembunyikan ujian jika penguncian layar terlepas.
                    view.visibility = if (pinned) View.VISIBLE else View.INVISIBLE
                }
            )

            if (!pinned) {
                LockOverlay(onRequestPin = onRequestPin)
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            webView?.let {
                onWebViewDestroyed(it)
                it.stopLoading()
                it.loadUrl("about:blank")
                it.removeAllViews()
                it.destroy()
            }
        }
    }
}
