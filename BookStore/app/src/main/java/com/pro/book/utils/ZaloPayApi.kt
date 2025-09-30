package com.pro.book.utils

import com.pro.book.BuildConfig
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

object ZaloPayApi {

    data class CreateOrderRequest(
        val appUser: String,
        val amount: Long,
        val appTransId: String,
        val description: String,
        val embedData: String = "{}",
        val item: String = "[]"
    )

    data class CreateOrderResponse(
        val returnCode: Int,
        val returnMessage: String,
        val orderUrl: String?,
        val zpTransToken: String?
    )

    // NOTE: You must provide your own app key from ZaloPay dashboard
    private const val HMAC_ALG = "HmacSHA256"

    fun createOrder(appKey: String, req: CreateOrderRequest): CreateOrderResponse {
        val url = URL(BuildConfig.ZP_CREATE_ORDER_URL)
        val params = LinkedHashMap<String, String>()
        params["app_id"] = BuildConfig.ZP_APP_ID.toString()
        params["app_user"] = req.appUser
        params["app_time"] = System.currentTimeMillis().toString()
        params["amount"] = req.amount.toString()
        params["app_trans_id"] = req.appTransId
        params["embed_data"] = req.embedData
        params["item"] = req.item
        params["description"] = req.description
        params["bank_code"] = "zalopayapp"
        // Must match Manifest and payOrder scheme exactly
        params["callback_url"] = "zp553://app"

        val data = StringBuilder()
            .append(params["app_id"]).append("|")
            .append(params["app_trans_id"]).append("|")
            .append(params["app_user"]).append("|")
            .append(params["amount"]).append("|")
            .append(params["app_time"]).append("|")
            .append(params["embed_data"]).append("|")
            .append(params["item"]).toString()

        val mac = hmacSha256(appKey, data)
        params["mac"] = mac
        
        // Debug log
        android.util.Log.d("ZP_CB", "ZaloPayApi - Data to hash: $data")
        android.util.Log.d("ZP_CB", "ZaloPayApi - Generated MAC: $mac")
        android.util.Log.d("ZP_CB", "ZaloPayApi - APP_KEY used: $appKey")

        val conn = (url.openConnection() as HttpURLConnection)
        conn.requestMethod = "POST"
        conn.doOutput = true
        conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")

        val body = buildFormBody(params)
        conn.outputStream.use { os: OutputStream ->
            os.write(body.toByteArray())
        }

        val code = conn.responseCode
        val reader = if (code in 200..299) BufferedReader(InputStreamReader(conn.inputStream))
        else BufferedReader(InputStreamReader(conn.errorStream))
        val sb = StringBuilder()
        reader.useLines { lines -> lines.forEach { sb.append(it) } }

        val resp = JSONObject(sb.toString())
        return CreateOrderResponse(
            returnCode = resp.optInt("return_code", -1),
            returnMessage = resp.optString("return_message"),
            orderUrl = resp.optString("order_url", null),
            zpTransToken = resp.optString("zp_trans_token", null)
        )
    }

    private fun hmacSha256(key: String, data: String): String {
        val mac = Mac.getInstance(HMAC_ALG)
        mac.init(SecretKeySpec(key.toByteArray(), HMAC_ALG))
        val raw = mac.doFinal(data.toByteArray())
        return byteArrayToHex(raw)
    }

    private fun byteArrayToHex(bytes: ByteArray): String {
        val hexArray = "0123456789abcdef".toCharArray()
        val hexChars = CharArray(bytes.size * 2)
        for (i in bytes.indices) {
            val v = bytes[i].toInt() and 0xFF
            hexChars[i * 2] = hexArray[v ushr 4]
            hexChars[i * 2 + 1] = hexArray[v and 0x0F]
        }
        return String(hexChars)
    }

    private fun buildFormBody(params: Map<String, String>): String {
        val sb = StringBuilder()
        var first = true
        for ((k, v) in params) {
            if (!first) sb.append('&')
            sb.append(java.net.URLEncoder.encode(k, "UTF-8"))
            sb.append('=')
            sb.append(java.net.URLEncoder.encode(v, "UTF-8"))
            first = false
        }
        return sb.toString()
    }
}


