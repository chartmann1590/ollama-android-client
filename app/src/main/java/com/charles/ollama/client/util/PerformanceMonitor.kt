package com.charles.ollama.client.util

import android.os.SystemClock
import android.util.Log

/**
 * Lightweight local performance tracing.
 *
 * This used to be backed by Firebase Performance Monitoring. That SDK was
 * removed because its background transport thread crashes any build whose
 * google-services.json is the committed CI placeholder
 * (`IllegalArgumentException: Please set a valid API key` from
 * FirebaseInstallations, ~3 s after launch, killing the app). Performance
 * monitoring is not core functionality, so traces are now measured locally
 * with [SystemClock] and logged — the public API is unchanged so call sites
 * did not need to change, and no Firebase config (real or placeholder) can
 * crash the app through this path again.
 */
class Trace internal constructor(val name: String) {
    private var startMs: Long = 0L
    private var running = false
    private val attributes = mutableMapOf<String, String>()
    private val metrics = mutableMapOf<String, Long>()

    fun start() {
        startMs = SystemClock.elapsedRealtime()
        running = true
    }

    fun stop() {
        if (!running) return
        running = false
        val elapsed = SystemClock.elapsedRealtime() - startMs
        Log.d(
            "PerformanceMonitor",
            "Trace $name: ${elapsed}ms attributes=$attributes metrics=$metrics"
        )
    }

    fun putAttribute(attributeName: String, attributeValue: String) {
        attributes[attributeName] = attributeValue
    }

    fun incrementMetric(metricName: String, value: Long) {
        metrics[metricName] = (metrics[metricName] ?: 0L) + value
    }
}

object PerformanceMonitor {

    private const val TAG = "PerformanceMonitor"

    fun startTrace(traceName: String): Trace {
        val trace = Trace(traceName)
        trace.start()
        Log.d(TAG, "Started trace: $traceName")
        return trace
    }

    inline fun <T> measure(traceName: String, block: () -> T): T {
        val trace = startTrace(traceName)
        return try {
            block()
        } finally {
            trace.stop()
            Log.d("PerformanceMonitor", "Stopped trace: $traceName")
        }
    }

    suspend inline fun <T> measureSuspend(traceName: String, crossinline block: suspend () -> T): T {
        val trace = startTrace(traceName)
        return try {
            block()
        } finally {
            trace.stop()
            Log.d("PerformanceMonitor", "Stopped trace: $traceName")
        }
    }

    fun addAttribute(trace: Trace, attributeName: String, attributeValue: String) {
        try {
            trace.putAttribute(attributeName, attributeValue)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to add attribute $attributeName: ${e.message}")
        }
    }

    fun addMetric(trace: Trace, metricName: String, value: Long) {
        try {
            trace.incrementMetric(metricName, value)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to add metric $metricName: ${e.message}")
        }
    }

    fun incrementMetric(trace: Trace, metricName: String) {
        addMetric(trace, metricName, 1)
    }

    fun startScreenTrace(screenName: String): Trace = startTrace("screen_$screenName")

    fun startNetworkTrace(endpoint: String): Trace = startTrace("network_$endpoint")

    fun startDatabaseTrace(operation: String): Trace = startTrace("database_$operation")

    fun startViewModelTrace(operation: String): Trace = startTrace("viewmodel_$operation")

    fun startAdTrace(operation: String): Trace = startTrace("ad_$operation")

    fun startImageTrace(operation: String): Trace = startTrace("image_$operation")

    fun stopTrace(trace: Trace?) {
        trace?.let {
            try {
                it.stop()
                Log.d(TAG, "Stopped trace: ${it.name}")
            } catch (e: Exception) {
                Log.w(TAG, "Failed to stop trace: ${e.message}")
            }
        }
    }
}
