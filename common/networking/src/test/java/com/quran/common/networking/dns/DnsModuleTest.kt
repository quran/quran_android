package com.quran.common.networking.dns

import com.google.common.truth.Truth.assertThat
import okhttp3.Dns
import okhttp3.dnsoverhttps.DnsOverHttps
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.net.InetAddress
import java.net.UnknownHostException
import javax.net.ssl.SSLHandshakeException

class DnsModuleTest {
  @get:Rule val temp = TemporaryFolder()

  @Test
  fun googleCanBootstrapWithoutSystemDns() {
    val module = DnsModule()
    module.provideDnsCache(temp.root).use { cache ->
      val servers = module.provideServers(cache)
      assertThat(servers).contains(Dns.SYSTEM)
      val providers = servers.filterIsInstance<DnsOverHttps>()
      assertThat(providers.map { it.url.toString() }).containsExactly(
        "https://dns.google/dns-query",
        "https://1.1.1.1/dns-query"
      )

      val google = providers.single { it.url.host == "dns.google" }
      val bootstrap = google.client.dns
      assertThat(bootstrap).isNotSameInstanceAs(Dns.SYSTEM)
      assertThat(bootstrap.lookup(google.url.host).map { it.hostAddress })
        .containsExactly("8.8.8.8", "8.8.4.4")
    }
  }

  @Test
  fun oneSuccessfulProviderIsEnoughWhenSystemDnsAndTlsFail() {
    val address = InetAddress.getByName("192.0.2.1")
    val dns = DnsModule().providesDns(listOf(
      Dns { throw UnknownHostException(it) },
      Dns { listOf(address) },
      Dns { throw SSLHandshakeException("Handshake failed") }
    ))

    assertThat(dns.lookup("example.com")).containsExactly(address)
  }
}
