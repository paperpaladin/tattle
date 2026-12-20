// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import android.net.TrafficStats
import android.os.Process
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Access
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability

/**
 * TrafficStats counters since boot. No permission. The total and mobile figures cover the whole device, the
 * UID figures are this app's own. TrafficStats.UNSUPPORTED (-1) is shown as unavailable. The per-interface figures are API 31 for bytes and 30 for packets; they include
 * loopback traffic ("lo") that the device totals leave out. Counters reset at boot, so they are per boot.
 * Interface names other than lo vary by device; wlan0 is the usual Wi-Fi name and may read as 0 elsewhere.
 */
internal fun netTrafficFields(context: Context): List<Field> {
    val g = NetRows(context, "net.traffic", access = Access.None)
    val uid = Process.myUid()
    fun counter(v: Long, unit: String): Any =
        if (v == TrafficStats.UNSUPPORTED.toLong()) FieldValue.Unavailable(context.getString(R.string.net_traffic_unsupported)) else FieldValue.Ok(v.toString(), unit)
    val per = Stability.PER_BOOT
    val rows = mutableListOf<Field>()
    rows += g.row("explain", R.string.net_traffic_explain_label, "TrafficStats") { context.getString(R.string.explain_net_traffic) }
    rows += g.row("total_rx_bytes", R.string.net_traffic_total_rx_bytes, "TrafficStats.getTotalRxBytes()", stability = per) { counter(TrafficStats.getTotalRxBytes(), "bytes") }
    rows += g.row("total_tx_bytes", R.string.net_traffic_total_tx_bytes, "TrafficStats.getTotalTxBytes()", stability = per) { counter(TrafficStats.getTotalTxBytes(), "bytes") }
    rows += g.row("total_rx_packets", R.string.net_traffic_total_rx_packets, "TrafficStats.getTotalRxPackets()", stability = per) { counter(TrafficStats.getTotalRxPackets(), "packets") }
    rows += g.row("total_tx_packets", R.string.net_traffic_total_tx_packets, "TrafficStats.getTotalTxPackets()", stability = per) { counter(TrafficStats.getTotalTxPackets(), "packets") }
    rows += g.row("mobile_rx_bytes", R.string.net_traffic_mobile_rx_bytes, "TrafficStats.getMobileRxBytes()", stability = per) { counter(TrafficStats.getMobileRxBytes(), "bytes") }
    rows += g.row("mobile_tx_bytes", R.string.net_traffic_mobile_tx_bytes, "TrafficStats.getMobileTxBytes()", stability = per) { counter(TrafficStats.getMobileTxBytes(), "bytes") }
    rows += g.row("mobile_rx_packets", R.string.net_traffic_mobile_rx_packets, "TrafficStats.getMobileRxPackets()", stability = per) { counter(TrafficStats.getMobileRxPackets(), "packets") }
    rows += g.row("mobile_tx_packets", R.string.net_traffic_mobile_tx_packets, "TrafficStats.getMobileTxPackets()", stability = per) { counter(TrafficStats.getMobileTxPackets(), "packets") }
    rows += g.row("uid_rx_bytes", R.string.net_traffic_uid_rx_bytes, "TrafficStats.getUidRxBytes(int)", stability = per) { counter(TrafficStats.getUidRxBytes(uid), "bytes") }
    rows += g.row("uid_tx_bytes", R.string.net_traffic_uid_tx_bytes, "TrafficStats.getUidTxBytes(int)", stability = per) { counter(TrafficStats.getUidTxBytes(uid), "bytes") }
    rows += g.row("uid_rx_packets", R.string.net_traffic_uid_rx_packets, "TrafficStats.getUidRxPackets(int)", stability = per) { counter(TrafficStats.getUidRxPackets(uid), "packets") }
    rows += g.row("uid_tx_packets", R.string.net_traffic_uid_tx_packets, "TrafficStats.getUidTxPackets(int)", stability = per) { counter(TrafficStats.getUidTxPackets(uid), "packets") }
    for (iface in listOf("lo", "wlan0")) {
        val key = "iface_$iface"
        val tag = NetRows(context, "net.traffic", tag = iface, access = Access.None)
        rows += tag.row("${key}_rx_bytes", R.string.net_traffic_total_rx_bytes, "TrafficStats.getRxBytes(String)", minSdk = 31, stability = per) { counter(TrafficStats.getRxBytes(iface), "bytes") }
        rows += tag.row("${key}_tx_bytes", R.string.net_traffic_total_tx_bytes, "TrafficStats.getTxBytes(String)", minSdk = 31, stability = per) { counter(TrafficStats.getTxBytes(iface), "bytes") }
        rows += tag.row("${key}_rx_packets", R.string.net_traffic_total_rx_packets, "TrafficStats.getRxPackets(String)", minSdk = 30, stability = per) { counter(TrafficStats.getRxPackets(iface), "packets") }
        rows += tag.row("${key}_tx_packets", R.string.net_traffic_total_tx_packets, "TrafficStats.getTxPackets(String)", minSdk = 30, stability = per) { counter(TrafficStats.getTxPackets(iface), "packets") }
    }
    return rows
}
