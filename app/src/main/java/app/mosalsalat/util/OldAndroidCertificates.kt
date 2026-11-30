package app.mosalsalat.util

import android.content.Context
import android.os.Build
import android.util.Log
import app.mosalsalat.R
import okhttp3.OkHttpClient
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.decodeCertificatePem

/**
 * Android 5 to 7.0 don't know some of today's root certificates (e.g. Let's Encrypt's
 * ISRG Root X1), so downloads from sites using them would fail there. On those versions
 * the app also trusts a few current roots bundled in res/raw/extra_roots.pem, next to the
 * system's own. Newer Android versions are left unchanged.
 */
object OldAndroidCertificates {
    fun apply(context: Context, builder: OkHttpClient.Builder) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N_MR1) return
        runCatching {
            val pem = context.resources.openRawResource(R.raw.extra_roots).bufferedReader().use { it.readText() }
            val certs = Regex("-----BEGIN CERTIFICATE-----.*?-----END CERTIFICATE-----", RegexOption.DOT_MATCHES_ALL)
                .findAll(pem).mapNotNull { m -> runCatching { m.value.decodeCertificatePem() }.getOrNull() }.toList()
            val handshake = HandshakeCertificates.Builder()
                .addPlatformTrustedCertificates()
                .apply { certs.forEach { addTrustedCertificate(it) } }
                .build()
            builder.sslSocketFactory(handshake.sslSocketFactory(), handshake.trustManager)
        }.onFailure { Log.w("Certificates", "could not add the bundled root certificates", it) }
    }
}
