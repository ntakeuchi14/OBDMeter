package com.obdmeter.data

import com.obdmeter.util.DateFmt

/** 記録した値 1 つ (時刻はミリ秒) */
class Sample(val t: Long, val v: Float)

/**
 * 折れ線グラフの記録の CSV (key,datetime,value) の読み書きと、記録の区間の計算 (データベースは使わない)
 */
object HistoryCsv {
    const val HEADER = "key,datetime,value"

    /** CSV の時刻の書式 (端末のタイムゾーン) */
    fun dateFormat() = DateFmt("yyyy-MM-dd HH:mm:ss")

    /** 読み込みで受け付ける時刻の書式 (書き出しの形、スラッシュ区切り、ISO 風) */
    fun importFormats(): List<DateFmt> = listOf(
        dateFormat(),
        DateFmt("yyyy/MM/dd HH:mm:ss"),
        DateFmt("yyyy-MM-dd'T'HH:mm:ss"),
    )

    /** 見出し行か */
    fun isHeader(line: String): Boolean = line.lowercase().startsWith("key")

    /** 横並びの形 (縦 = 時刻、横 = 項目) の見出しの 1 列目 */
    const val WIDE_TIME = "datetime"

    /**
     * 横並びの形で書き出す: 見出し `datetime,項目1,項目2,...`、1 行 = 1 秒。
     * その秒に記録の無い項目は空欄。[add] は時刻の古い順に呼ぶ (同じ秒に同じ項目が 2 回あれば後の値)
     */
    class WideWriter(keys: List<String>, private val write: (String) -> Unit, private val fmt: DateFmt = dateFormat()) {
        private val cols = keys.distinct()
        private val index = cols.withIndex().associate { it.value to it.index }
        private val row = arrayOfNulls<Double>(cols.size)
        private var sec = Long.MIN_VALUE
        /** 書き出した行数 (見出しを除く) */
        var rows = 0
            private set

        init { write(WIDE_TIME + cols.joinToString("") { ",$it" } + "\n") }

        fun add(key: String, time: Long, value: Double) {
            val i = index[key] ?: return
            val s = time / 1000 * 1000
            if (s != sec) { flush(); sec = s }
            row[i] = value
        }

        fun finish() = flush()

        private fun flush() {
            if (sec == Long.MIN_VALUE || row.all { it == null }) return
            val sb = StringBuilder(fmt.format(sec))
            for (i in row.indices) { sb.append(','); row[i]?.let { sb.append(formatValue(it)) }; row[i] = null }
            write(sb.append('\n').toString())
            rows++
        }
    }

    /**
     * CSV を読む。横並びの形 (見出しが datetime,...) と、前の形 (key,datetime,value) のどちらも読める。
     * 読めた値ごとに [onRow] (キー, 時刻ミリ秒, 値) を呼び、読めなかった行数を返す
     */
    fun read(lines: Sequence<String>, onRow: (Triple<String, Long, Double>) -> Unit): Int {
        val formats = importFormats()
        var bad = 0
        var wideKeys: List<String>? = null
        for ((i, raw) in lines.withIndex()) {
            val line = raw.removePrefix("\uFEFF").trim()
            if (line.isEmpty()) continue
            if (i == 0) {
                val head = line.split(',').map { it.trim().trim('"') }
                if (head.first().equals(WIDE_TIME, ignoreCase = true)) { wideKeys = head.drop(1); continue }
                if (isHeader(line)) continue
            }
            val keys = wideKeys
            if (keys == null) {
                val row = parseLine(line, formats)
                if (row == null) bad++ else onRow(row)
                continue
            }
            val cols = line.split(',').map { it.trim().trim('"') }
            val t = formats.firstNotNullOfOrNull { f -> f.parse(cols[0]) }
            if (t == null) { bad++; continue }
            for (j in keys.indices) {
                val k = keys[j].takeIf { it.isNotEmpty() } ?: continue
                val v = cols.getOrNull(j + 1)?.toDoubleOrNull()?.takeIf { !it.isNaN() && !it.isInfinite() } ?: continue
                onRow(Triple(k, t, v))
            }
        }
        return bad
    }

    /** CSV 1 行を (キー, 時刻ミリ秒, 値) にする。読めなければ null */
    fun parseLine(line: String, formats: List<DateFmt> = importFormats()): Triple<String, Long, Double>? {
        val cols = line.split(',').map { it.trim().trim('"') }
        if (cols.size < 3) return null
        val key = cols[0].takeIf { it.isNotEmpty() } ?: return null
        val t = formats.firstNotNullOfOrNull { f -> f.parse(cols[1]) } ?: return null
        val v = cols[2].toDoubleOrNull()?.takeIf { !it.isNaN() && !it.isInfinite() } ?: return null
        return Triple(key, t, v)
    }

    /** 書き出す 1 行 (改行なし) */
    fun line(key: String, time: Long, value: Double, fmt: DateFmt = dateFormat()): String =
        key + "," + fmt.format(time) + "," + formatValue(value)

    /** 値の書き方 (整数はそのまま、それ以外は小数) */
    fun formatValue(v: Double): String =
        if (v == kotlin.math.round(v) && kotlin.math.abs(v) < 1e15) v.toLong().toString() else v.toString()

    /**
     * 記録のある短い区間 (古い順の 開始・終了) を、間が [gapMs] 以下ならつないで、記録のある時間帯にまとめる
     */
    fun mergeSegments(buckets: List<Pair<Long, Long>>, gapMs: Long): List<Pair<Long, Long>> {
        val out = ArrayList<Pair<Long, Long>>()
        var a = -1L
        var b = -1L
        for ((lo, hi) in buckets) {
            if (a < 0) { a = lo; b = hi }
            else if (lo - b <= gapMs) b = maxOf(b, hi)
            else { out += a to b; a = lo; b = hi }
        }
        if (a >= 0) out += a to b
        return out
    }
}
