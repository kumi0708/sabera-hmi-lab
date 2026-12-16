package dev.saberahmilab.comm

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.TimeUnit

/**
 * OkHttp による WsFactory。ループバック（adb reverse）前提で ws:// を使う。
 * LAN 公開（wss + 証明書ピン留め）は未実装のため、ループバック以外の URL は拒否する。
 */
class OkHttpWsFactory(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(3, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .build(),
) : WsFactory {

    override fun open(url: String, listener: WsListener): WsConnection {
        require(isLoopback(url)) { "ループバック以外への接続は未対応です: $url" }
        val ws = client.newWebSocket(
            Request.Builder().url(url).build(),
            object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) = listener.onOpen()
                override fun onMessage(webSocket: WebSocket, text: String) = listener.onText(text)
                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    webSocket.close(1000, null)
                    listener.onClosed("closing $code $reason")
                }
                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) = listener.onClosed("closed $code $reason")
                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) =
                    listener.onClosed("failure ${t.javaClass.simpleName}: ${t.message}")
            },
        )
        return object : WsConnection {
            override fun send(text: String) = ws.send(text)
            override fun close(code: Int, reason: String) {
                ws.close(code, reason)
            }
        }
    }

    companion object {
        fun isLoopback(url: String): Boolean {
            val host = runCatching { java.net.URI(url).host }.getOrNull() ?: return false
            return host == "127.0.0.1" || host == "localhost" || host == "[::1]" || host == "::1"
        }
    }
}
