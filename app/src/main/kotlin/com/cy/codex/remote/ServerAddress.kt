package com.cy.codex.remote

import android.content.Context
import android.net.ConnectivityManager
import android.net.DnsResolver
import android.net.NetworkCapabilities
import android.os.CancellationSignal
import com.cy.codex.R
import kotlinx.coroutines.suspendCancellableCoroutine
import java.net.InetAddress
import java.net.UnknownHostException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal suspend fun resolveServerAddresses(
    context: Context,
    host: String,
): List<InetAddress> =
    try {
        InetAddress.getAllByName(host).asList()
    } catch (failure: UnknownHostException) {
        // Some Android networks suppress AAAA in getaddrinfo even with a working IPv6 route.
        suspendCancellableCoroutine { continuation ->
            val cancel = CancellationSignal()
            continuation.invokeOnCancellation { cancel.cancel() }
            DnsResolver(context, null).query(
                null,
                host,
                DnsResolver.TYPE_AAAA,
                DnsResolver.FLAG_EMPTY,
                Runnable::run,
                cancel,
                object : DnsResolver.Callback<List<InetAddress>> {
                    override fun onAnswer(
                        answer: List<InetAddress>,
                        rcode: Int,
                    ) {
                        if (answer.isEmpty()) continuation.resumeWithException(failure) else continuation.resume(answer)
                    }

                    override fun onError(error: DnsResolver.DnsException) {
                        continuation.resumeWithException(failure)
                    }
                },
            )
        }
    }

internal fun Context.serverDnsFailure(host: String): String {
    val networks = getSystemService(ConnectivityManager::class.java)
    val network = networks.activeNetwork
    val vpn = networks.getNetworkCapabilities(network)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
    val message = if (vpn) R.string.server_vpn_dns_failure else R.string.server_dns_failure
    return getString(message, host)
}
