package com.folio.reader

import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import eu.kanade.tachiyomi.network.TlsHelper
import java.security.KeyStore
import java.security.Security
import java.security.cert.CertificateFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PlatformTlsTest {
    @Test fun modernAndroidKeepsPlatformCertificateTypesForWebViewAndSourceNetworking() {
        assumeTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
        // Runs after FolioApplication.onCreate, where the global override used to occur.
        assertNull(Security.getProvider("Conscrypt"))
        assertFalse(SSLContext.getInstance("TLS").provider.name == "Conscrypt")
        val factory = CertificateFactory.getInstance("X.509")
        assertFalse(factory.provider.name == "Conscrypt")
        val managers = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
        managers.init(null as KeyStore?)
        val systemTrust = managers.trustManagers.filterIsInstance<X509TrustManager>().single()
        assertTrue(systemTrust.acceptedIssuers.isNotEmpty())
        // Exercise parsing and native certificate printing, including the source
        // trust manager's certificates; WebView uses the same default factory.
        for (root in systemTrust.acceptedIssuers.take(8) + TlsHelper.trustManager.acceptedIssuers.take(8)) {
            val parsed = factory.generateCertificate(root.encoded.inputStream())
            assertFalse(parsed.javaClass.name.startsWith("org.conscrypt."))
            assertArrayEquals(root.encoded, parsed.encoded)
            assertTrue(parsed.toString().isNotBlank())
        }
    }
}
