package com.ymid.wakeonlan.ui.list

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import com.ymid.wakeonlan.R
import com.ymid.wakeonlan.databinding.ConsoleHeaderBinding
import com.ymid.wakeonlan.databinding.ConsoleTabsBinding
import com.ymid.wakeonlan.databinding.FragmentListDevicesBinding
import com.ymid.wakeonlan.persistence.models.Device
import com.ymid.wakeonlan.persistence.models.DeviceStatus
import com.ymid.wakeonlan.ui.list.status.DeviceStatusBoard
import com.ymid.wakeonlan.ui.list.status.DeviceStatusSnapshot
import com.ymid.wakeonlan.ui.list.status.pool.StatusTesterPool
import com.ymid.wakeonlan.ui.list.viewholder.DeviceItemViewHolder
import com.ymid.wakeonlan.ui.umbral.Signal
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.mock
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "es-rES-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ConsoleTest {
    private fun device(index: Int, title: String) = Device().apply {
        id = index
        name = title
        statusIp = "10.0.2." + (index + 1)
        groupName = if (index <= 3) "Casa" else "Laboratorio"
        macAddress = "02:00:00:00:00:4D"
        if (index == 1) {
            remoteShutdownEnabled = true
            sshAddress = statusIp
            sshPort = 22
            sshUsername = "test"
            sshPassword = "fixture"
            sshAuthType = "password"
            sshCommand = "example"
        }
    }

    @Test fun consoleKeepsActionsAndHistoryWithTheirOwnDevices() {
        val context = ContextThemeWrapper(RuntimeEnvironment.getApplication(), R.style.Theme_WakeOnLan)
        val inflater = LayoutInflater.from(context)
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(context.getColor(R.color.backgroundColor))
        }
        val header = ConsoleHeaderBinding.inflate(inflater, root, true)
        val body = FragmentListDevicesBinding.inflate(inflater, root, true)
        body.root.layoutParams = LinearLayout.LayoutParams(-1, 0, 1f)
        val tabs = ConsoleTabsBinding.inflate(inflater, root, true)
        tabs.tabDevices.isSelected = true
        header.headerTitle.text = context.getString(R.string.app_name)
        header.headerSubtitle.text = DeviceListFragment.formatSummary(context, 2, 4, "red 10.0.2.0/24")
        header.headerSubtitle.visibility = View.VISIBLE
        header.umbral.showSignals(listOf(Signal.ONLINE, Signal.ONLINE, Signal.OFFLINE, Signal.OFFLINE))
        body.commandInput.hint = "encender media-server"
        val board = DeviceStatusBoard.getInstance()
        for (i in 1..4) {
            repeat(20) { j ->
                board.record(i, DeviceStatusSnapshot(if (i <= 2) DeviceStatus.ONLINE else DeviceStatus.OFFLINE,
                    if (i <= 2) (1 + ((j * i) % 3) + (if (j == 6 * i) 6 else 0)).toLong() else null))
            }
        }
        val devices = listOf(device(1,"workstation"), device(2,"nas"), device(3,"media-server"), device(4,"lab-node"))
        val adapter = DeviceListAdapter(devices, { fail("no real commands") }, mock(StatusTesterPool::class.java))
        val list = body.machineList
        list.layoutManager = LinearLayoutManager(context)
        list.adapter = adapter
        fun draw(name: String, w: Int = 720) {
            root.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1440, View.MeasureSpec.EXACTLY))
            root.layout(0, 0, w, 1440)
            System.getenv("CAOS_CAPTURAS")?.let {
                val image = Bitmap.createBitmap(w, 1440, Bitmap.Config.ARGB_8888)
                root.draw(Canvas(image))
                File(it, "$name.png").outputStream().use { stream ->
                    image.compress(Bitmap.CompressFormat.PNG, 100, stream)
                }
            }
        }
        draw("janus-consola")
        fun row(i: Int) = list.findViewHolderForAdapterPosition(i)!!.itemView
        assertEquals("3", row(0).findViewById<TextView>(R.id.group_header_count).text.toString())
        assertEquals("1", row(4).findViewById<TextView>(R.id.group_header_count).text.toString())
        val online = row(1)
        assertEquals(View.VISIBLE, online.findViewById<View>(R.id.latency_group).visibility)
        assertEquals(View.GONE, online.findViewById<View>(R.id.send_wol).visibility)
        assertEquals(View.GONE, online.findViewById<View>(R.id.device_details).visibility)
        val offline = row(3)
        assertEquals(View.VISIBLE, offline.findViewById<View>(R.id.send_wol).visibility)
        assertEquals(View.GONE, offline.findViewById<View>(R.id.latency_group).visibility)
        online.findViewById<View>(R.id.device_summary).performClick()
        draw("janus-detalle")
        assertEquals(View.VISIBLE, online.findViewById<View>(R.id.device_details).visibility)
        assertEquals(View.VISIBLE, online.findViewById<View>(R.id.shutdown).visibility)
        assertFalse(online.findViewById<TextView>(R.id.device_mac).text.contains("02:00"))
        board.markShutdownSent(1)
        val holder = list.getChildViewHolder(online) as DeviceItemViewHolder
        holder.refreshFromBoard()
        assertEquals(View.GONE, online.findViewById<View>(R.id.shutdown).visibility)
        assertEquals(View.VISIBLE, online.findViewById<View>(R.id.device_wake_log).visibility)
        draw("janus-apagando", 640)
        holder.fromDevice(devices[2], false)
        assertEquals(View.GONE, online.findViewById<View>(R.id.device_details).visibility)
        assertEquals(View.GONE, online.findViewById<View>(R.id.device_wake_log).visibility)
    }
}
