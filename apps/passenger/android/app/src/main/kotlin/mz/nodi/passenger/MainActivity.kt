package mz.nodi.passenger

import io.flutter.embedding.android.FlutterActivity

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodChannel

class MainActivity : FlutterActivity() {
    private var waiting: MethodChannel.Result? = null

    override fun configureFlutterEngine(engine: FlutterEngine) {
        super.configureFlutterEngine(engine)
        MethodChannel(engine.dartExecutor.binaryMessenger, "nodi/push").setMethodCallHandler { call, result ->
            when {
                FirebaseApp.getApps(this).isEmpty() -> result.success(null)
                call.method == "current" -> token(result)
                call.method != "enable" -> result.notImplemented()
                waiting != null -> result.success(null)
                Build.VERSION.SDK_INT >= 33 &&
                    checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED -> {
                    waiting = result
                    requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 505)
                }
                else -> token(result)
            }
        }
    }

    private fun token(result: MethodChannel.Result) {
        FirebaseMessaging.getInstance().token.addOnCompleteListener {
            result.success(if (it.isSuccessful) it.result else null)
        }
    }

    override fun onRequestPermissionsResult(code: Int, permissions: Array<out String>, grants: IntArray) {
        super.onRequestPermissionsResult(code, permissions, grants)
        if (code == 505) {
            val result = waiting ?: return
            waiting = null
            if (grants.firstOrNull() == PackageManager.PERMISSION_GRANTED) token(result)
            else result.success(null)
        }
    }
}
