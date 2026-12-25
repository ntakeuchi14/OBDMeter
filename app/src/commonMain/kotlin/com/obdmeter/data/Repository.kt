package com.obdmeter.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/** 設定とダッシュボード構成の保存先 (Android は DataStore、Web はブラウザーの保存領域) */
interface Repository {
    val settings: Flow<AppSettings>
    val dashboards: Flow<List<Dashboard>>
    val customPids: Flow<List<CustomPid>>
    /** 取り込んだフォントの一覧 */
    val fonts: Flow<List<FontEntry>>

    suspend fun saveFonts(list: List<FontEntry>)
    suspend fun saveCustomPids(list: List<CustomPid>)
    suspend fun updateSettings(transform: (AppSettings) -> AppSettings)
    suspend fun saveDashboards(list: List<Dashboard>)
}

/**
 * ページ (ダッシュボード) の保存を待たずに画面へ反映する [Repository]。
 * 保存 (ファイルへの書き込み) はページが多いほど時間がかかり、終わるまで画面が変わらなかった
 * (発光の ON / OFF ボタンなどの反応が遅い)。保存した内容をすぐ手元の値にして流し、ファイルへは裏で順に書く。
 * ページの保存はすべてここを通るので、一度保存したあとは手元の値が一番新しい
 */
class FastDashboardsRepository(
    private val base: Repository,
    scope: kotlinx.coroutines.CoroutineScope,
) : Repository by base {
    private val latest = kotlinx.coroutines.flow.MutableStateFlow<List<Dashboard>?>(null)
    private val writes = kotlinx.coroutines.channels.Channel<List<Dashboard>>(kotlinx.coroutines.channels.Channel.CONFLATED)

    init {
        // 書き込みは 1 つずつ、最新のものだけ (続けて変えたら途中のは飛ばす)
        scope.launch {
            for (list in writes) runCatching { base.saveDashboards(list) }.onFailure { println("saveDashboards: $it") }
        }
    }

    override val dashboards: kotlinx.coroutines.flow.Flow<List<Dashboard>> =
        kotlinx.coroutines.flow.combine(base.dashboards, latest) { saved, mem -> mem ?: saved }
            .distinctUntilChanged()

    override suspend fun saveDashboards(list: List<Dashboard>) {
        latest.value = list
        writes.send(list)
    }
}
