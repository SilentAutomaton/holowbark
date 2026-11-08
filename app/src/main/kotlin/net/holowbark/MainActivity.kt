package net.holowbark

import android.Manifest
import android.app.Activity
import android.content.ContentResolver
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import net.holowbark.ui.AppNavHost
import net.holowbark.ui.HolowbarkTheme
import net.holowbark.ui.TunnelViewModel
import net.holowbark.ui.screens.MAX_CONF_BYTES
import net.holowbark.ui.screens.OfferedConfDialog
import net.holowbark.ui.screens.confName
import net.holowbark.ui.screens.readConf

class MainActivity : ComponentActivity() {
    // Not set from setContent: an activity result can arrive before the first composition.
    private val vm: TunnelViewModel by viewModels()

    private val vpnPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) vm.connect()
    }

    private val notifPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* best effort — the tunnel runs either way, just without a visible notification */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestNotificationPermissionIfNeeded()
        // A recreated activity would import the same file a second time.
        if (savedInstanceState == null) importFrom(intent)
        setContent {
            val oled by vm.oledTheme.collectAsState()
            HolowbarkTheme(oled = oled) {
                AppNavHost(vm = vm, onRequestVpnPermission = ::requestVpnPermission)
                OfferedConfDialog(vm)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        importFrom(intent)
    }

    /** A .conf another app opened with this one or shared to it, as a file or as text. */
    private fun importFrom(intent: Intent) {
        val uri = when (intent.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND -> IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
            else -> return
        }
        val text = when {
            uri == null -> intent.getStringExtra(Intent.EXTRA_TEXT)?.takeIf { it.length <= MAX_CONF_BYTES }
            // A file: URI would let the sender point this at the app's own files.
            uri.scheme == ContentResolver.SCHEME_CONTENT -> readConf(this, uri)
            else -> null
        }
        val error = if (text == null) getString(R.string.import_unreadable)
            else vm.offerConf(text, uri?.let { confName(this, it) })
        if (error != null) vm.showError(getString(R.string.import_failed, error))
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
        ) {
            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun requestVpnPermission() {
        val intent = VpnService.prepare(this)
        if (intent != null) vpnPermissionLauncher.launch(intent) else vm.connect()
    }
}
