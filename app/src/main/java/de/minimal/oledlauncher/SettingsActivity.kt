package de.minimal.oledlauncher

import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity

class SettingsActivity : AppCompatActivity() {

    private lateinit var prefs: LauncherPrefs
    private lateinit var repository: AppRepository
    private lateinit var hiddenAppsRow: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = LauncherPrefs(this)
        repository = AppRepository(this, prefs)

        setContentView(buildUi())
        refreshHiddenCount()
    }

    private fun buildUi(): View {
        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.BLACK)
            fitsSystemWindows = true
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
            setPadding(dp(20), dp(16), dp(20), dp(32))
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        // Kopfzeile
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(4), 0, dp(20))
        }

        val backBtn = TextView(this).apply {
            text = "←"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f)
            setPadding(0, dp(4), dp(16), dp(4))
            setOnClickListener { finish() }
        }

        val title = TextView(this).apply {
            text = "Einstellungen"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
        }

        header.addView(backBtn)
        header.addView(title)
        container.addView(header)

        // Schalter
        container.addView(
            createToggleRow("Uhr & Datum anzeigen", prefs.showClock) { checked ->
                prefs.showClock = checked
            }
        )
        container.addView(createDivider())

        container.addView(
            createToggleRow("Haptisches Feedback (A–Z)", prefs.hapticFeedback) { checked ->
                prefs.hapticFeedback = checked
            }
        )
        container.addView(createDivider())

        container.addView(
            createToggleRow("Einzeltreffer sofort starten", prefs.autoLaunchSingleResult) { checked ->
                prefs.autoLaunchSingleResult = checked
            }
        )
        container.addView(createDivider())

        // Schriftgröße (14sp - 30sp)
        val sizeLabel = TextView(this).apply {
            text = "Schriftgröße: ${prefs.textSizeSp.toInt()} sp"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setPadding(0, dp(16), 0, dp(8))
        }

        val sizeSlider = SeekBar(this).apply {
            max = 16 // 14..30
            progress = (prefs.textSizeSp.toInt() - 14).coerceIn(0, 16)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    val sp = 14 + progress
                    sizeLabel.text = "Schriftgröße: $sp sp"
                    prefs.textSizeSp = sp.toFloat()
                }

                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
        }

        container.addView(sizeLabel)
        container.addView(sizeSlider)
        container.addView(createDivider())

        // Ausgeblendete Apps
        hiddenAppsRow = createActionRow("Ausgeblendete Apps") {
            showHiddenAppsDialog()
        }
        container.addView(hiddenAppsRow)
        container.addView(createDivider())

        // Standard-Launcher setzen
        container.addView(
            createActionRow("Als Standard-Launcher festlegen") {
                try {
                    startActivity(Intent(Settings.ACTION_HOME_SETTINGS))
                } catch (_: Exception) {
                    startActivity(Intent(Settings.ACTION_SETTINGS))
                }
            }
        )

        scroll.addView(container)
        return scroll
    }

    @Suppress("UseSwitchCompatOrMaterialCode")
    private fun createToggleRow(
        label: String,
        initialValue: Boolean,
        onChanged: (Boolean) -> Unit
    ): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(14), 0, dp(14))
        }

        val tv = TextView(this).apply {
            text = label
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }

        val sw = Switch(this).apply {
            isChecked = initialValue
            setOnCheckedChangeListener { _, isChecked -> onChanged(isChecked) }
        }

        row.addView(tv)
        row.addView(sw)
        return row
    }

    private fun createActionRow(label: String, onClick: () -> Unit): TextView =
        TextView(this).apply {
            text = label
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setPadding(0, dp(16), 0, dp(16))
            setOnClickListener { onClick() }
        }

    private fun createDivider(): View =
        View(this).apply {
            setBackgroundColor(Color.parseColor("#1A1A1A"))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(1)
            )
        }

    private fun refreshHiddenCount() {
        val count = prefs.getHiddenApps().size
        hiddenAppsRow.text = "Ausgeblendete Apps ($count)"
    }

    private fun showHiddenAppsDialog() {
        val hiddenKeys = prefs.getHiddenApps()
        if (hiddenKeys.isEmpty()) {
            Toast.makeText(this, "Keine ausgeblendeten Apps", Toast.LENGTH_SHORT).show()
            return
        }

        val allApps = repository.loadAllApps(includeHidden = true)
        val hiddenEntries = allApps.filter { hiddenKeys.contains(it.componentKey) }
        if (hiddenEntries.isEmpty()) {
            Toast.makeText(this, "Keine ausgeblendeten Apps gefunden", Toast.LENGTH_SHORT).show()
            return
        }

        val labels = hiddenEntries.map { it.label }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Antippen zum Einblenden")
            .setItems(labels) { _, which ->
                val chosen = hiddenEntries[which]
                prefs.unhideApp(chosen.componentKey)
                refreshHiddenCount()
                Toast.makeText(this, "${chosen.label} wieder sichtbar", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Schließen", null)
            .show()
    }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            resources.displayMetrics
        ).toInt()
}
