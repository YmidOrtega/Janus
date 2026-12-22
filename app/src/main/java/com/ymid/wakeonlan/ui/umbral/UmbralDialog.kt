package com.ymid.wakeonlan.ui.umbral

import android.os.Bundle
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.View
import android.view.ViewGroup
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.DialogFragment
import com.ymid.wakeonlan.R
import com.ymid.wakeonlan.databinding.DialogUmbralBinding
import com.ymid.wakeonlan.ui.MainActivity

class UmbralDialog : DialogFragment(R.layout.dialog_umbral) {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setStyle(STYLE_NO_TITLE, R.style.Theme_WakeOnLan_Umbral)
    }

    override fun onStart() {
        super.onStart()
        dialog?.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val ui = DialogUmbralBinding.bind(view)
        ViewCompat.setOnApplyWindowInsetsListener(view) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        ui.sky.expand()
        ui.sky.onMotionChanged = { enabled ->
            ui.controls.visibility = if (enabled) View.VISIBLE else View.GONE
            ui.sky.isClickable = enabled
        }
        ui.close.setOnClickListener { dismiss() }
        ui.birth.setOnClickListener { ui.sky.restart() }
        ui.launch.setOnClickListener { ui.sky.launch() }
        ui.split.setOnClickListener { ui.sky.openGate() }
        ui.slow.setOnClickListener {
            ui.slow.setText(if (ui.sky.toggleSlow()) R.string.umbral_normal else R.string.umbral_slow)
        }
        val feed = (requireActivity() as MainActivity).umbralFeed
        feed.transitions.observe(viewLifecycleOwner, ui.sky::react)
        feed.observe(viewLifecycleOwner) { signals ->
            ui.renderSignals(signals)
        }
    }
}

internal fun DialogUmbralBinding.renderSignals(signals: List<Signal>) {
    sky.showSignals(signals)
    val context = root.context
    if (signals.isEmpty()) {
        summary.setText(R.string.umbral_empty)
        return
    }
    val legend = SpannableStringBuilder()
    fun item(state: Signal, label: Int, color: Int) {
        val start = legend.length
        legend.append(context.getString(label, signals.count { it == state }))
        legend.setSpan(ForegroundColorSpan(color), start, legend.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }
    item(Signal.ONLINE, R.string.umbral_online, 0xFF58F7C0.toInt())
    legend.append("   ")
    item(Signal.OFFLINE, R.string.umbral_offline, 0xFFFF8BA1.toInt())
    legend.append("\n")
    item(Signal.WAKING, R.string.umbral_waking, 0xFFFFCD73.toInt())
    legend.append("   ")
    item(Signal.UNKNOWN, R.string.umbral_unknown, 0xFFACB9CC.toInt())
    if (Signal.STOPPING in signals) {
        legend.append("\n")
        item(Signal.STOPPING, R.string.console_stopping_count, 0xFFFF8BA1.toInt())
    }
    summary.text = legend
}
