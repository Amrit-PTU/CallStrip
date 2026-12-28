package com.callstrip

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = Prefs(this)
        val pad = (20 * resources.displayMetrics.density).toInt()
        status = text("")
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
            addView(status)
            addView(button("1. Allow phone state") {
                requestPermissions(arrayOf(Manifest.permission.READ_PHONE_STATE), 1)
            })
            addView(button("2. Turn on the CallStrip service") {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            })
            addView(button("3. Preview banner") {
                CallerService.instance?.preview()
                    ?: Toast.makeText(context, "Turn on the service first", Toast.LENGTH_SHORT).show()
            })
            addView(Switch(context).apply {
                text = "Close Truecaller's large popup"
                isChecked = prefs.closePopup
                setPadding(0, pad, 0, pad)
                setOnCheckedChangeListener { _, checked -> prefs.closePopup = checked }
            })
            addView(Switch(context).apply {
                text = "Close Truecaller's after-call screen"
                isChecked = prefs.closeAfterCall
                setPadding(0, 0, 0, pad)
                setOnCheckedChangeListener { _, checked -> prefs.closeAfterCall = checked }
            })
            addView(text("In Truecaller's settings, set the caller ID style to the classic popup, not full screen.\n\nDrag the banner to move it. Tap it to dismiss it."))
        }
        setContentView(ScrollView(this).apply {
            fitsSystemWindows = true
            addView(column)
        })
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray) {
        refresh()
    }

    private fun refresh() {
        val phone = checkSelfPermission(Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED
        val service = CallerService.instance
        service?.listenForCalls()
        status.text = "Phone state: ${if (phone) "allowed" else "needed"}\nService: ${if (service != null) "on" else "off"}\n"
    }

    private fun text(value: String) = TextView(this).apply {
        text = value
        textSize = 16f
    }

    private fun button(label: String, action: () -> Unit) = Button(this).apply {
        text = label
        isAllCaps = false
        setOnClickListener { action() }
    }
}
