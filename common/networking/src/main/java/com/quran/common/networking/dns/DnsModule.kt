package com.quran.common.networking.dns

import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.Provides
import okhttp3.Cache
import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.dnsoverhttps.DnsOverHttps
import java.io.File
import java.net.InetAddress
import java.util.concurrent.TimeUnit

@BindingContainer
class DnsModule {

  @Provides
  fun providesDns(servers: List<@JvmSuppressWildcards Dns>): Dns {
    return MultiDns(servers)
  }

  @Provides
  fun provideDnsCache(cacheDirectory: File): Cache {
    return Cache(cacheDirectory, 5 * 1024 * 1024L)
  }

  @Provides
  fun provideServers(dnsCache: Cache): List<Dns> {
    val bootstrapClient = OkHttpClient.Builder()
      .cache(dnsCache)
      .callTimeout(6, TimeUnit.SECONDS)
      .build()

    // Keep the hostname for TLS, but reach Google even when system DNS is unavailable.
    val google = DnsOverHttps.Builder()
      .client(bootstrapClient)
      .url("https://dns.google/dns-query".toHttpUrl())
      .bootstrapDnsHosts(
        InetAddress.getByAddress(byteArrayOf(8, 8, 8, 8)),
        InetAddress.getByAddress(byteArrayOf(8, 8, 4, 4))
      )
      .build()
    val cloudflare = DnsOverHttps.Builder()
      .client(bootstrapClient)
      .url("https://1.1.1.1/dns-query".toHttpUrl())
      .build()

    return listOf(Dns.SYSTEM, google, cloudflare)
  }
}
