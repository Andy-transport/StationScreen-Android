package com.andy.stationscreen

import java.io.IOException
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLEncoder
import java.net.UnknownHostException

class ApiException(message: String) : Exception(message)

/// 访问车站信息屏服务器的轻量 JSON 客户端。
/// 仅请求 `http://39.106.52.177:4310` 的 `/api/stations` 与 `/api/screen/trains`。
class ApiClient {

    companion object {
        const val BASE_URL = "http://39.106.52.177:4310"
    }

    fun fetchStations(): StationsResponse {
        val body = get("$BASE_URL/api/stations")
        return try {
            StationsResponse.parse(body)
        } catch (e: Exception) {
            throw ApiException("接口返回格式异常：${e.message ?: "解析失败"}")
        }
    }

    fun fetchTrains(stationId: String): TrainsResponse {
        val stamp = System.currentTimeMillis()
        val encoded = URLEncoder.encode(stationId, "UTF-8")
        val body = get("$BASE_URL/api/screen/trains?station=$encoded&_=$stamp")
        return try {
            TrainsResponse.parse(body)
        } catch (e: Exception) {
            throw ApiException("接口返回格式异常：${e.message ?: "解析失败"}")
        }
    }

    private fun get(urlString: String): String {
        val connection: HttpURLConnection
        try {
            connection = URL(urlString).openConnection() as HttpURLConnection
        } catch (e: Exception) {
            throw ApiException("服务器地址无效")
        }
        try {
            connection.requestMethod = "GET"
            connection.connectTimeout = 15_000
            connection.readTimeout = 15_000
            connection.useCaches = false
            connection.instanceFollowRedirects = true
            connection.setRequestProperty("Accept", "application/json")
            connection.setRequestProperty("Cache-Control", "no-cache")

            val code = try {
                connection.responseCode
            } catch (e: SocketTimeoutException) {
                throw ApiException("请求超时，请检查网络或稍后重试")
            } catch (e: UnknownHostException) {
                throw ApiException("无法连接车站数据服务器")
            } catch (e: ConnectException) {
                throw ApiException("无法连接车站数据服务器")
            } catch (e: IOException) {
                throw ApiException("网络不可用，请检查网络连接")
            }

            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""

            if (code !in 200..299) {
                val snippet = body.take(160)
                throw ApiException(if (snippet.isEmpty()) "接口返回 HTTP $code" else "$snippet（HTTP $code）")
            }
            return body
        } finally {
            connection.disconnect()
        }
    }
}
