// SPDX-License-Identifier: GPL-3.0-or-later
package org.schabi.newpipe.local.history

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.LinearLayout.LayoutParams
import android.widget.ScrollView
import android.widget.TextView
import androidx.lifecycle.lifecycleScope
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.schabi.newpipe.BaseFragment
import org.schabi.newpipe.NewPipeDatabase
import org.schabi.newpipe.R
import org.schabi.newpipe.util.ThemeHelper

/** A local snapshot. The screen never requests channel images or data from a service. */
class ListeningStatsFragment : BaseFragment() {
    private val ranges = intArrayOf(7, 30, 90, 0)
    private val labels = intArrayOf(R.string.mix_week, R.string.mix_month, R.string.mix_quarter, R.string.mix_all)
    private var selected = 1
    private var content: LinearLayout? = null
    private var refresh: Job? = null
    private var request: Job? = null
    private val number = NumberFormat.getIntegerInstance()
    private val dark get() = !ThemeHelper.isLightThemeSelected(requireContext())
    private val ink get() = color(if (dark) "#F5F7FA" else "#192339")
    private val muted get() = color(if (dark) "#B3BDD0" else "#54627A")
    private val panel get() = color(if (dark) "#212630" else "#FFFFFF")
    private val accent get() = color(if (dark) "#62DFCB" else "#00796F")
    private val mint = color("#6CF0D2")
    private val pale = color("#C1D1E4")
    private val full = ViewGroup.LayoutParams.MATCH_PARENT
    private val wrap = ViewGroup.LayoutParams.WRAP_CONTENT

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View {
        selected = state?.getInt("range", 1) ?: 1
        return ScrollView(requireContext()).apply {
            isFillViewport = true
            setBackgroundColor(color(if (dark) "#14171E" else "#F1F4F8"))
            val mainPanel = column()
            mainPanel.setPadding(dp(16), dp(14), dp(16), dp(72))
            addView(mainPanel, FrameLayout.LayoutParams(full, wrap))
            val tabs = row()
            tabs.background = round(panel, 15)
            tabs.setPadding(dp(4), dp(4), dp(4), dp(4))
            mainPanel.addView(tabs, LayoutParams(full, wrap))
            labels.forEachIndexed { index, title ->
                val tab = label(getString(title), 13, ink, true)
                tab.gravity = Gravity.CENTER
                tab.minHeight = dp(42)
                tab.setOnClickListener {
                    selected = index
                    styleTabs(tabs)
                    load()
                }
                tabs.addView(tab, LayoutParams(0, wrap, 1f))
            }
            styleTabs(tabs)
            content = column().also { mainPanel.addView(it, params(14)) }
        }
    }

    private fun styleTabs(tabs: LinearLayout) {
        repeat(tabs.childCount) { index ->
            val tab = tabs.getChildAt(index) as TextView
            tab.isSelected = selected == index
            tab.background = if (tab.isSelected) round(if (dark) mint else ink, 12) else null
            tab.setTextColor(if (!tab.isSelected) muted else if (dark) color("#10283A") else Color.WHITE)
        }
    }

    override fun onResume() {
        super.onResume()
        setTitle(getString(R.string.mix_stats))
        refresh = viewLifecycleOwner.lifecycleScope.launch {
            while (isActive) {
                load()
                delay(15000)
            }
        }
    }

    override fun onPause() {
        refresh?.cancel()
        request?.cancel()
        super.onPause()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("range", selected)
    }

    override fun onDestroyView() {
        content = null
        super.onDestroyView()
    }

    private fun load() {
        val root = content ?: return
        val range = ranges[selected]
        val db = NewPipeDatabase.getInstance(requireContext())
        val today = LocalDate.now().toEpochDay()
        request?.cancel()
        request = viewLifecycleOwner.lifecycleScope.launch {
            val result = try {
                withContext(Dispatchers.IO) {
                    val since = if (range == 0) -1L else today - range + 1
                    ListeningSummary(StatisticsStore.read(db, since), range, today)
                }
            } catch (cancel: kotlinx.coroutines.CancellationException) {
                throw cancel
            } catch (error: Exception) {
                android.util.Log.e("ListeningStats", "Could not load playback statistics", error)
                root.removeAllViews()
                root.addView(label(getString(R.string.mix_error), 15, muted))
                return@launch
            }
            root.removeAllViews()
            render(root, result, today)
        }
    }

    private fun render(root: LinearLayout, summary: ListeningSummary, today: Long) {
        val hero = column()
        hero.background = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(color("#17223A"), color("#183D4C"))
        ).apply { cornerRadius = dp(22).toFloat() }
        hero.setPadding(dp(19), dp(16), dp(19), dp(16))
        hero.addView(label(getString(R.string.mix_play_time), 14, pale, true))
        val measured = if (summary.time == 0L && summary.plays > 0) "—" else duration(summary.time)
        hero.addView(label(measured, 34, Color.WHITE, true))
        val scale = summary.bars.maxOrNull()?.coerceAtLeast(1) ?: 1L
        val chart = row()
        chart.gravity = Gravity.BOTTOM
        val padding = if (summary.bars.size > 15) 1 else 3
        summary.bars.forEachIndexed { index, amount ->
            val slot = FrameLayout(requireContext())
            val bar = View(requireContext())
            val barHeight = if (amount > 0) 5 + (55.0 * amount / scale).toInt() else 3
            bar.background = round(if (amount == 0L) color("#476075") else mint, 5)
            slot.addView(bar, FrameLayout.LayoutParams(dp(20), dp(barHeight), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
                .apply { width = if (summary.bars.size >= 7) full else dp(24) })
            chart.addView(slot, LayoutParams(0, full, 1f).apply { setMargins(dp(padding), 0, dp(padding), 0) })
            val span = today - summary.firstDay + 1
            val start = summary.firstDay + (span * index + summary.bars.size - 1) / summary.bars.size
            val end = summary.firstDay + (span * (index + 1) + summary.bars.size - 1) / summary.bars.size - 1
            val dates = if (end == start) date(start) else date(start) + " – " + date(end)
            val value = if (summary.time > 0) duration(amount) else getString(R.string.mix_play_count, number.format(amount))
            slot.contentDescription = "$dates, $value"
            slot.setOnClickListener {
                android.widget.Toast.makeText(it.context, "$dates · $value", android.widget.Toast.LENGTH_SHORT).show()
            }
        }
        hero.addView(chart, LayoutParams(full, dp(68)))
        val axis = row()
        if (summary.firstDay == today) {
            val text = if (summary.time > 0) date(today) else getString(R.string.mix_plays)
            axis.addView(label(text, 12, pale).apply { gravity = Gravity.CENTER }, params(0))
        } else {
            axis.addView(label(date(summary.firstDay), 12, pale), LayoutParams(0, wrap, 1f))
            if (summary.time == 0L) {
                axis.addView(label(getString(R.string.mix_plays), 12, pale))
            } else if (summary.bars.size > 6) {
                axis.addView(label(date((summary.firstDay + today) / 2), 12, pale))
            }
            axis.addView(label(getString(R.string.mix_today), 12, pale).apply {
                gravity = Gravity.END
            }, LayoutParams(0, wrap, 1f))
        }
        hero.addView(axis, params(7))
        root.addView(hero, params(0))
        val totals = row()
        totals.background = round(panel, 17)
        totals.setPadding(0, dp(12), 0, dp(12))
        listOf(
            R.string.mix_plays to summary.plays,
            R.string.mix_channels to summary.channels.size,
            R.string.mix_days to summary.activeDays
        ).forEach { (title, value) ->
            val cell = column()
            cell.gravity = Gravity.CENTER
            cell.addView(label(number.format(value), 21, ink, true).apply { gravity = Gravity.CENTER })
            cell.addView(label(getString(title), 12, muted).apply { gravity = Gravity.CENTER })
            totals.addView(cell, LayoutParams(0, wrap, 1f))
        }
        root.addView(totals, params(12))
        if (summary.channels.isEmpty()) {
            root.addView(label(getString(R.string.mix_empty), 15, muted), params(22))
        } else {
            ranking(root, R.string.mix_top_channels, summary.channels, true)
            ranking(root, R.string.mix_top_tracks, summary.tracks, false)
        }
        root.addView(label(getString(R.string.mix_scope), 13, muted), params(18))
    }

    private fun ranking(root: LinearLayout, heading: Int, items: List<RankedItem>, channels: Boolean) {
        root.addView(label(getString(heading), 19, ink, true), params(21))
        val card = column()
        card.background = round(panel, 17)
        card.setPadding(dp(14), dp(5), dp(14), dp(5))
        val max = items.first().plays.coerceAtLeast(1)
        items.take(5).forEachIndexed { index, item ->
            val line = row()
            line.gravity = Gravity.CENTER_VERTICAL
            line.setPadding(0, dp(11), 0, dp(11))
            val rank = label(number.format(index + 1), 14, accent, true)
            rank.gravity = Gravity.CENTER
            rank.background = round(if (dark) color("#173F40") else color("#DDF6F0"), 10)
            line.addView(rank, LayoutParams(dp(31), dp(31)))
            val middle = column()
            val name = label(item.name.ifBlank { getString(R.string.unknown_content) }, 15, ink, true)
            name.maxLines = 2
            name.ellipsize = TextUtils.TruncateAt.END
            middle.addView(name)
            if (channels) {
                val bar = row()
                bar.background = round(if (dark) color("#38414C") else color("#E5EDF3"), 3)
                val fraction = (item.plays.toFloat() / max).coerceIn(0.02f, 1f)
                bar.weightSum = 1f
                bar.addView(View(requireContext()).apply { background = round(accent, 3) }, LayoutParams(0, full, fraction))
                middle.addView(bar, LayoutParams(full, dp(5)).apply { topMargin = dp(7) })
            } else {
                middle.addView(label(item.detail, 13, muted).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END })
            }
            line.addView(middle, LayoutParams(0, wrap, 1f).apply { setMargins(dp(12), 0, dp(10), 0) })
            val values = column()
            values.gravity = Gravity.END
            values.minimumWidth = dp(44)
            values.addView(label(number.format(item.plays) + "×", 15, ink, true).apply { gravity = Gravity.END })
            if (item.millis > 0) {
                values.addView(label(duration(item.millis), 12, muted).apply { gravity = Gravity.END })
            }
            line.addView(values, LayoutParams(wrap, wrap))
            card.addView(line, params(0))
        }
        root.addView(card, params(10))
    }

    private fun date(day: Long): String {
        val format = if (LocalDate.ofEpochDay(day).year == LocalDate.now().year) "d MMM" else "d MMM yy"
        return LocalDate.ofEpochDay(day).format(DateTimeFormatter.ofPattern(format))
    }

    private fun duration(ms: Long): String = when {
        ms < 60000 -> getString(R.string.mix_seconds, ms / 1000)
        ms < 3600000 -> getString(R.string.mix_minutes, ms / 60000)
        else -> getString(R.string.mix_hours, ms / 3600000, ms / 60000 % 60)
    }

    private fun column() = LinearLayout(requireContext()).apply { orientation = LinearLayout.VERTICAL }
    private fun row() = LinearLayout(requireContext()).apply { orientation = LinearLayout.HORIZONTAL }
    private fun params(top: Int) = LayoutParams(full, wrap).apply { topMargin = dp(top) }
    private fun dp(n: Int) = (n * resources.displayMetrics.density + 0.5f).toInt()
    private fun color(hex: String) = Color.parseColor(hex)
    private fun round(fill: Int, radius: Int) = GradientDrawable().apply {
        setColor(fill)
        cornerRadius = dp(radius).toFloat()
    }

    private fun label(value: String, size: Int, tint: Int, bold: Boolean = false) =
        TextView(requireContext()).apply {
            text = value
            textSize = size.toFloat()
            setTextColor(tint)
            if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }
}
