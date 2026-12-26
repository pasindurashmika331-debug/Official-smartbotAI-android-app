package com.example.webview

import android.content.Context
import android.webkit.JavascriptInterface
import com.example.AppConfig
import com.example.network.NetworkMonitor
import com.example.notifications.NotificationHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class SmartBotWebBridge(
    private val context: Context,
    private val networkMonitor: NetworkMonitor,
    private val scope: CoroutineScope,
    private val getCurrentUrl: () -> String?,
    private val isWebAlertsEnabled: () -> Boolean
) {
    @JavascriptInterface
    fun showNotification(title: String?, body: String?) {
        val originUrl = getCurrentUrl()
        if (!AppConfig.isTrustedBridgeOrigin(originUrl)) return
        if (!isWebAlertsEnabled()) return

        val safeTitle = title?.take(120).orEmpty()
        val safeBody = body?.take(500).orEmpty()
        scope.launch(Dispatchers.IO) {
            NotificationHelper.showAndLog(
                context = context,
                title = safeTitle,
                body = safeBody,
                channelId = AppConfig.CHANNEL_ALERTS,
                source = AppConfig.SOURCE_WEB_BRIDGE,
                targetUrl = originUrl ?: AppConfig.APP_URL
            )
        }
    }

    @JavascriptInterface
    fun isOnline(): Boolean = networkMonitor.isOnline.value

    @JavascriptInterface
    fun getNotificationPermission(): String {
        return if (NotificationHelper.hasNotificationPermission(context)) "granted" else "denied"
    }

    companion object {
        val NOTIFICATION_POLYFILL_JS = """
            (function() {
              if (window.__smartbotNotifPatched) return;
              window.__smartbotNotifPatched = true;
              const bridge = window.${AppConfig.BRIDGE_NAME};
              if (!bridge) return;

              function NativeNotification(title, options) {
                try {
                  const opts = options || {};
                  bridge.showNotification(String(title || 'SmartBot AI'), String(opts.body || ''));
                } catch (e) {}
                this.title = title;
                this.body = (options && options.body) || '';
                this.close = function() {};
              }
              Object.defineProperty(NativeNotification, 'permission', {
                get: function() {
                  try { return bridge.getNotificationPermission(); } catch (e) { return 'default'; }
                }
              });
              NativeNotification.requestPermission = function(cb) {
                const perm = NativeNotification.permission;
                if (typeof cb === 'function') { try { cb(perm); } catch (e) {} }
                return Promise.resolve(perm);
              };
              try { window.Notification = NativeNotification; } catch (e) {}

              if (window.ServiceWorkerRegistration && ServiceWorkerRegistration.prototype) {
                const origShow = ServiceWorkerRegistration.prototype.showNotification;
                ServiceWorkerRegistration.prototype.showNotification = function(title, options) {
                  try {
                    const opts = options || {};
                    bridge.showNotification(String(title || 'SmartBot AI'), String(opts.body || ''));
                    return Promise.resolve();
                  } catch (e) {
                    if (origShow) return origShow.apply(this, arguments);
                    return Promise.resolve();
                  }
                };
              }
            })();
        """.trimIndent()
    }
}
