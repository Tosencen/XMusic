package com.xmgo.music.data.lx

import android.content.Context
import android.os.Handler
import android.os.HandlerThread
import android.util.Base64
import android.util.Log
import com.whl.quickjs.android.QuickJSLoader
import com.whl.quickjs.wrapper.JSCallFunction
import com.whl.quickjs.wrapper.QuickJSContext
import com.xmgo.music.plugin.model.Song
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.net.URLDecoder
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.spec.X509EncodedKeySpec
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * 落雪自定义音源脚本引擎：一个脚本一个 QuickJS 实例。
 *
 * 协议来自落雪生态的公开约定（上游 lx-music-mobile，Apache-2.0）：
 * - 宿主先注入 `__lx_native_call__` 等原生桥，再评估 `user-api-preload.js` 胶水层，
 *   胶水层暴露 `globalThis.lx`（脚本用它注册 request 事件、发 inited 事件、发起 HTTP）；
 * - 脚本本体随后被评估，调用 `lx.on('request', handler)` 注册取流处理；
 * - 取流时宿主经 `__lx_native__` 通道把 `{source, action, info}` 派给脚本，
 *   脚本回 `{status, result:{data:{url}}}`。
 *
 * **为什么用 QuickJS 而不是插件运行时那套 Rhino**：洛雪音源脚本普遍使用
 * async/await，Rhino 1.8.1 的解析器不支持该语法（实测 `async()=>1` 直接解析报错），
 * 而 QuickJS 是完整 ES2020 实现，脚本生态兼容性更好。
 *
 * **线程模型**：QuickJS 运行时不是线程安全的，所有 JS 调用（含脚本的 setTimeout 回调）
 * 必须落在同一条线程上。因此这里用一条专属 HandlerThread 承担全部 JS 交互，
 * 宿主侧只通过 Handler 投递任务、通过 CompletableDeferred 拿结果。
 */
internal class LxScriptEngine(
    private val appContext: Context,
    private val sourceId: String,
    private val metadata: LxScriptMetadata,
    private val rawScript: String,
    private val client: OkHttpClient,
    private val onUpdateNotice: (LxUpdateNotice) -> Unit,
    private val initTimeoutMs: Long = 30_000,
    private val requestTimeoutMs: Long = 25_000,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val key = UUID.randomUUID().toString()
    private val initialized = CompletableDeferred<Map<String, LxCapability>>()
    private val scriptRequests = ConcurrentHashMap<String, CompletableDeferred<String>>()
    private val httpRequests = ConcurrentHashMap<String, Call>()
    private val closing = AtomicBoolean(false)

    /** 专属 JS 线程：QuickJS 的所有调用都必须在这里。 */
    private val thread = HandlerThread("lx-${metadata.name.take(16)}").apply {
        isDaemon = true
        start()
    }
    private val handler = Handler(thread.looper)

    @Volatile
    private var context: QuickJSContext? = null

    val isClosed: Boolean get() = closing.get()

    /** 启动引擎并等待脚本上报能力表。 */
    suspend fun start(): Map<String, LxCapability> {
        handler.post {
            if (closing.get()) return@post
            runCatching { createEnvironment() }.onFailure { error ->
                initialized.completeExceptionally(IllegalStateException(error.readableMessage()))
            }
        }
        return try {
            withTimeoutOrNull(initTimeoutMs) { initialized.await() }
                ?: throw IllegalStateException("初始化超时")
        } catch (error: Throwable) {
            close()
            if (error is CancellationException) throw error
            throw IllegalStateException("初始化失败：${error.readableMessage()}")
        }
    }

    /**
     * 取流：按脚本声明的档位依次尝试，第一个成功即返回。
     *
     * 档位降级链（偏好链 → 自动链 → 脚本声明的全部档位）由 [LxProtocol] 计算，
     * 宁可降档也要让这首歌响起来。
     */
    suspend fun musicUrl(source: String, quality: String?, song: Song, capability: LxCapability): String {
        check(initialized.isCompleted && !closing.get()) { "音源脚本尚未就绪" }
        val tiers = LxProtocol.attemptQualities(capability, quality.orEmpty())
        var lastError: Throwable? = null
        for (tier in tiers) {
            val result = runCatching { requestOnce(source, tier, song) }
            val url = result.getOrNull()
            if (!url.isNullOrBlank()) return url
            lastError = result.exceptionOrNull()
            // 档位本身不支持（脚本抛「无此音质」）→ 换下一档；网络错误也值得换档重试
            Log.d(TAG, "[${metadata.name}] 取流失败（档位 $tier）：${lastError?.message}")
        }
        throw IllegalStateException("脚本取流失败：${lastError?.message ?: "未返回播放地址"}")
    }

    private suspend fun requestOnce(source: String, quality: String?, song: Song): String {
        val requestKey = "my_${UUID.randomUUID()}"
        val result = CompletableDeferred<String>()
        scriptRequests[requestKey] = result
        val payload = buildJsonObject {
            put("requestKey", requestKey)
            put("data", LxProtocol.requestPayload(source, quality, song))
        }.toString()
        val dispatched = CompletableDeferred<Unit>()
        handler.post {
            if (closing.get()) {
                dispatched.completeExceptionally(IllegalStateException("脚本已关闭"))
                return@post
            }
            runCatching {
                val js = context ?: throw IllegalStateException("脚本环境已关闭")
                val fn = js.globalObject.getJSFunction("__lx_native__")
                try {
                    fn.call(key, "request", payload)
                } finally {
                    fn.release()
                }
            }.fold(
                onSuccess = { dispatched.complete(Unit) },
                onFailure = { dispatched.completeExceptionally(it) }
            )
        }
        dispatched.await()
        return try {
            withTimeoutOrNull(requestTimeoutMs) { result.await() }
                ?: run {
                    close()
                    throw IllegalStateException("脚本取流超时")
                }
        } finally {
            scriptRequests.remove(requestKey)
        }
    }

    fun close() {
        if (!closing.compareAndSet(false, true)) return
        httpRequests.values.forEach { it.cancel() }
        httpRequests.clear()
        scriptRequests.values.forEach { it.completeExceptionally(IllegalStateException("脚本已关闭")) }
        scriptRequests.clear()
        handler.post {
            runCatching { context?.destroy() }
            context = null
        }
        thread.quitSafely()
    }

    private fun createEnvironment() {
        loadQuickJs()
        val js = QuickJSContext.create()
        context = js
        js.setMemoryLimit(MEMORY_LIMIT_BYTES)
        js.setMaxStackSize(512 * 1024)
        js.setConsole(object : QuickJSContext.Console {
            override fun log(info: String) { Log.d(TAG, "[${metadata.name}] $info") }
            override fun info(info: String) { Log.i(TAG, "[${metadata.name}] $info") }
            override fun warn(info: String) { Log.w(TAG, "[${metadata.name}] $info") }
            override fun error(info: String) { Log.e(TAG, "[${metadata.name}] $info") }
        })
        val global = js.globalObject
        global.setProperty("__lx_native_call__", JSCallFunction { args ->
            if (args.firstOrNull() == key) {
                val action = args.getOrNull(1) as? String
                val data = args.getOrNull(2) as? String
                if (action != null && data != null) handleNativeAction(action, data)
            }
            null
        })
        global.setProperty("__lx_native_call__set_timeout", JSCallFunction { args ->
            // 落雪脚本用 setTimeout 做重试/延迟；QuickJS 无定时器，转成宿主侧 Handler。
            // 回调必须回到 JS 线程（QuickJS 非线程安全），所以这里 post 而不是直接调。
            val id = (args.getOrNull(0) as? Number)?.toInt() ?: return@JSCallFunction null
            val delay = (args.getOrNull(1) as? Number)?.toLong()?.coerceIn(0, 86_400_000L) ?: 0L
            handler.postDelayed({
                if (!closing.get()) callJs("__set_timeout__", id.toString())
            }, delay)
            null
        })
        global.setProperty("__lx_native_call__utils_str2b64", JSCallFunction { args ->
            runCatching {
                Base64.encodeToString((args[0] as String).toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
            }.getOrDefault("")
        })
        global.setProperty("__lx_native_call__utils_b642buf", JSCallFunction { args ->
            runCatching {
                Base64.decode(args[0] as String, Base64.DEFAULT).joinToString(",", "[", "]") { it.toString() }
            }.getOrDefault("[]")
        })
        global.setProperty("__lx_native_call__utils_str2md5", JSCallFunction { args ->
            runCatching {
                val decoded = URLDecoder.decode(args[0] as String, "UTF-8")
                MessageDigest.getInstance("MD5").digest(decoded.toByteArray(Charsets.UTF_8))
                    .joinToString("") { "%02x".format(it) }
            }.getOrDefault("")
        })
        global.setProperty("__lx_native_call__utils_aes_encrypt", JSCallFunction { args ->
            runCatching {
                aesEncrypt(args[0] as String, args[1] as String, args[2] as String, args[3] as String)
            }.getOrDefault("")
        })
        global.setProperty("__lx_native_call__utils_rsa_encrypt", JSCallFunction { args ->
            runCatching {
                rsaEncrypt(args[0] as String, args[1] as String)
            }.getOrDefault("")
        })
        val preload = appContext.assets.open("lx/user-api-preload.js")
            .bufferedReader(Charsets.UTF_8).use { it.readText() }
        js.evaluate(preload, "lx-user-api-preload.js")
        val setup = global.getJSFunction("lx_setup")
        try {
            setup.call(
                key,
                sourceId,
                metadata.name,
                metadata.description,
                metadata.version,
                metadata.author,
                metadata.homepage,
                rawScript
            )
        } finally {
            setup.release()
        }
        js.evaluate(rawScript, "${metadata.name}.js")
    }

    /** 派发一个动作给脚本（只在 JS 线程调用）。 */
    private fun callJs(action: String, data: String?) {
        if (closing.get()) return
        val js = context ?: return
        runCatching {
            val fn = js.globalObject.getJSFunction("__lx_native__")
            try {
                fn.call(key, action, data)
            } finally {
                fn.release()
            }
        }.onFailure {
            Log.w(TAG, "callJs $action failed: ${it.message}")
        }
    }

    /** 宿主动作分发：init / request / cancelRequest / response / showUpdateAlert。 */
    private fun handleNativeAction(action: String, data: String) {
        if (closing.get()) return
        when (action) {
            "init" -> {
                runCatching { LxProtocol.parseInit(data) }.fold(
                    onSuccess = { if (!initialized.isCompleted) initialized.complete(it) },
                    onFailure = { if (!initialized.isCompleted) initialized.completeExceptionally(it) }
                )
            }
            "request" -> startHttpRequest(data)
            "cancelRequest" -> {
                val requestKey = runCatching {
                    json.parseToJsonElement(data).jsonPrimitive.content
                }.getOrNull()
                if (requestKey != null) httpRequests.remove(requestKey)?.cancel()
            }
            "response" -> handleScriptResponse(data)
            "showUpdateAlert" -> {
                val root = runCatching { json.parseToJsonElement(data).jsonObject }.getOrNull() ?: return
                onUpdateNotice(
                    LxUpdateNotice(
                        sourceId = sourceId,
                        name = root["name"]?.jsonPrimitive?.contentOrNull ?: metadata.name,
                        log = root["log"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                        updateUrl = root["updateUrl"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    )
                )
            }
        }
    }

    private fun handleScriptResponse(data: String) {
        val root = runCatching { json.parseToJsonElement(data).jsonObject }.getOrNull() ?: return
        val requestKey = root["requestKey"]?.jsonPrimitive?.contentOrNull ?: return
        val pending = scriptRequests.remove(requestKey) ?: return
        val success = root["status"]?.jsonPrimitive?.contentOrNull == "true"
        if (!success) {
            pending.completeExceptionally(
                IllegalStateException(root["errorMessage"]?.jsonPrimitive?.contentOrNull ?: "脚本取流失败")
            )
            return
        }
        val result = root["result"] as? JsonObject
        val url = (result?.get("data") as? JsonObject)?.get("url")?.jsonPrimitive?.contentOrNull
        if (url.isNullOrBlank()) {
            pending.completeExceptionally(IllegalStateException("脚本没有返回播放地址"))
        } else {
            pending.complete(url)
        }
    }

    /**
     * 脚本发起的 HTTP 请求：由宿主代发（脚本不能直接碰网络）。
     *
     * 响应体默认按 JSON 解析，解析失败就当纯文本 —— 脚本大多读 `resp.body` 里的字段。
     */
    private fun startHttpRequest(data: String) {
        val root = runCatching { json.parseToJsonElement(data).jsonObject }.getOrNull() ?: return
        val requestKey = root["requestKey"]?.jsonPrimitive?.contentOrNull ?: return
        val url = root["url"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val options = root["options"] as? JsonObject ?: JsonObject(emptyMap())
        val request = try {
            buildLxRequest(url, options)
        } catch (error: Throwable) {
            postHttpResponse(requestKey, null, error.readableMessage())
            return
        }
        val timeout = options["timeout"]?.jsonPrimitive?.doubleOrNull?.toLong()?.coerceIn(1_000, 60_000) ?: 20_000L
        val requestClient = client.newBuilder().callTimeout(timeout, TimeUnit.MILLISECONDS).build()
        val call = requestClient.newCall(request)
        httpRequests[requestKey] = call
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                httpRequests.remove(requestKey)
                postHttpResponse(requestKey, null, if (call.isCanceled()) "请求已取消" else e.message.orEmpty())
            }

            override fun onResponse(call: Call, response: Response) {
                httpRequests.remove(requestKey)
                response.use {
                    try {
                        val bytes = it.body.byteStream().readLimited(MAX_RESPONSE_BYTES + 1)
                        if (bytes.size > MAX_RESPONSE_BYTES) throw IOException("响应超过 4 MB 限制")
                        val binary = options["binary"]?.jsonPrimitive?.contentOrNull == "true"
                        val body = if (binary) {
                            buildJsonArray { bytes.forEach { byte -> add(byte.toInt()) } }
                        } else {
                            val text = bytes.toString(Charsets.UTF_8)
                            runCatching { json.parseToJsonElement(text) }.getOrElse { JsonPrimitive(text) }
                        }
                        val result = buildJsonObject {
                            put("statusCode", it.code)
                            put("statusMessage", it.message)
                            put("url", it.request.url.toString())
                            put("headers", buildJsonObject {
                                it.headers.toMultimap().forEach { (name, values) -> put(name, values.joinToString(",")) }
                            })
                            put("body", body)
                        }
                        postHttpResponse(requestKey, result, null)
                    } catch (error: Throwable) {
                        postHttpResponse(requestKey, null, error.readableMessage())
                    }
                }
            }
        })
    }

    /** HTTP 响应回脚本：走 JS 线程（QuickJS 非线程安全）。 */
    private fun postHttpResponse(requestKey: String, result: JsonObject?, error: String?) {
        if (closing.get()) return
        val payload = buildJsonObject {
            put("requestKey", requestKey)
            if (error != null) {
                put("error", error)
            } else {
                put("response", result ?: JsonObject(emptyMap()))
            }
        }
        handler.post { callJs("response", payload.toString()) }
    }

    private fun buildLxRequest(url: String, options: JsonObject): Request {
        val builder = Request.Builder().url(url)
        (options["headers"] as? JsonObject)?.forEach { (name, value) ->
            (value as? JsonPrimitive)?.contentOrNull?.let { builder.header(name, it) }
        }
        if (options["headers"]?.jsonObject?.keys?.none { it.equals("User-Agent", true) } != false) {
            builder.header("User-Agent", DEFAULT_UA)
        }
        val method = options["method"]?.jsonPrimitive?.contentOrNull.orEmpty().uppercase().ifBlank { "GET" }
        val body = when (val raw = options["body"]) {
            null -> null
            is JsonPrimitive -> raw.content
            else -> raw.toString()
        }
        when {
            body != null -> builder.method(method, body.toRequestBody("application/json; charset=utf-8".toMediaType()))
            method == "GET" || method == "HEAD" -> builder.method(method, null)
            else -> builder.method(method, ByteArray(0).toRequestBody(null))
        }
        return builder.build()
    }

    private fun aesEncrypt(data: String, key: String, iv: String, mode: String): String {
        val cipher = if (mode.contains("NoPadding")) {
            Cipher.getInstance("AES/ECB/NoPadding")
        } else {
            Cipher.getInstance("AES/CBC/PKCS7Padding")
        }
        val secret = SecretKeySpec(Base64.decode(key, Base64.DEFAULT), "AES")
        if (mode.contains("NoPadding")) {
            cipher.init(Cipher.ENCRYPT_MODE, secret)
        } else {
            cipher.init(Cipher.ENCRYPT_MODE, secret, IvParameterSpec(Base64.decode(iv, Base64.DEFAULT)))
        }
        val out = cipher.doFinal(Base64.decode(data, Base64.DEFAULT))
        return Base64.encodeToString(out, Base64.NO_WRAP)
    }

    private fun rsaEncrypt(data: String, key: String): String {
        val publicKey = key
            .replace("-----BEGIN PUBLIC KEY-----", "")
            .replace("-----END PUBLIC KEY-----", "")
            .replace("\\s".toRegex(), "")
        val spec = X509EncodedKeySpec(Base64.decode(publicKey, Base64.DEFAULT))
        val cipher = Cipher.getInstance("RSA/ECB/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, KeyFactory.getInstance("RSA").generatePublic(spec))
        val out = cipher.doFinal(Base64.decode(data, Base64.DEFAULT))
        return Base64.encodeToString(out, Base64.NO_WRAP)
    }

    private fun loadQuickJs() {
        runCatching { QuickJSLoader.init() }
            .onFailure { Log.w(TAG, "QuickJSLoader.init failed: ${it.message}") }
    }

    companion object {
        private const val TAG = "LxScriptEngine"
        private const val MEMORY_LIMIT_BYTES = 64 * 1024 * 1024
        private const val MAX_RESPONSE_BYTES = 4 * 1024 * 1024
        private const val DEFAULT_UA =
            "Mozilla/5.0 (Linux; Android 12) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120 Mobile Safari/537.36"
    }
}

/** 读取至多 limit 字节，防止脚本请求把大响应全塞进内存。 */
private fun java.io.InputStream.readLimited(limit: Int): ByteArray {
    val buffer = java.io.ByteArrayOutputStream()
    val chunk = ByteArray(16 * 1024)
    var total = 0
    while (true) {
        val n = read(chunk)
        if (n < 0) break
        total += n
        if (total > limit) throw IOException("response too large")
        buffer.write(chunk, 0, n)
    }
    return buffer.toByteArray()
}

private fun Throwable.readableMessage(): String = message?.takeIf { it.isNotBlank() } ?: javaClass.simpleName
