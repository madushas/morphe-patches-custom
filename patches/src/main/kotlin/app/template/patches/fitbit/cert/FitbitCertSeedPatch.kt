package app.template.patches.fitbit.cert

import app.morphe.patcher.patch.bytecodePatch
import app.template.patches.shared.Constants.FITBIT_COMPATIBILITY
import app.template.patches.shared.cert.seedCert

/**
 * Seeds Fitbit / Google Health's **original signing certificate** (the certificate Google
 * Play uses for this app) so other patches can present it.
 *
 * ## Why this is needed
 * Fitbit's Play signing key has been **rotated**: the APK carries two signers — the current
 * key in **APK Signature Scheme v3.1** (API 33+) and the legacy key in **v2** (API 24-32).
 * The Morphe framework's `packageMetadata.signingCertificates` currently surfaces only the
 * **v2** signer, i.e. the *legacy* certificate (`29A4514C…`), while everything that must
 * present the app's **current** identity needs v3.1's signer (`80637B39…`).
 * MicroG's `SPOOFED_PACKAGE_SIGNATURE` (used by the GmsCore support / Google sign-in
 * patch) is exactly such a case: with the legacy digest, MicroG's signature check against
 * the app as installed on modern Android does not match, and sign-in still fails.
 *
 * The seeded certificate is the **v3.1 (current) signer**, extracted from the original
 * Play-signed APK (`com.fitbit.FitbitMobile` 5.11.1, APK versionCode 1104134730):
 *   SHA-1   `80637B399756FE72817966FA4DA2977A8E3EFAD6`
 *   SHA-256 `2CC914DA5A849426C1B591E12F0A8ADB042FA2FEADE3A4762845CE6BFADCF313`
 *
 * A preseed (priority 30) always wins over auto-extraction (priority 5), so it is applied
 * regardless of execution order. Keep it version-pinned: if Fitbit rotates its key again
 * or publishes a new signing identity, this constant must be updated.
 */
@Suppress("unused")
val fitbitCertSeedPatch = bytecodePatch(
    name = "Provide original certificate (Fitbit, rotated key)",
    description = "Seeds Fitbit's current (v3.1) Play signing certificate — 80637B39… — so " +
        "patches that must present the app's real identity (GmsCore/MicroG Google sign-in) " +
        "use the correct digest. The framework's own extraction returns the legacy rotated " +
        "certificate, which breaks MicroG's signature spoof.",
    default = false,
) {
    compatibleWith(FITBIT_COMPATIBILITY)
    execute {
        seedCert(FITBIT_CERT_B64)
    }
}

/** Base64 (DER) of Fitbit/Google Health 5.11.1's current Play signing certificate. */
private const val FITBIT_CERT_B64 =
    "MIIFyDCCA7CgAwIBAgIUEbWrXRXGVM/syV7pdwcfG+6VctQwDQYJKoZIhvcNAQELBQAwdDELMAkGA1UEBhMCVVMxEzARBgNVBAgTCkNhbGlmb3JuaWExFjAUBgNVBAcTDU1vdW50YWluIFZpZXcxFDASBgNVBAoTC0dvb2dsZSBJbmMuMRAwDgYDVQQLEwdBbmRyb2lkMRAwDgYDVQQDEwdBbmRyb2lkMCAXDTI0MDkwNjE1NDYyOVoYDzIwNTQwOTA2MTU0NjI5WjB0MQswCQYDVQQGEwJVUzETMBEGA1UECBMKQ2FsaWZvcm5pYTEWMBQGA1UEBxMNTW91bnRhaW4gVmlldzEUMBIGA1UEChMLR29vZ2xlIEluYy4xEDAOBgNVBAsTB0FuZHJvaWQxEDAOBgNVBAMTB0FuZHJvaWQwggIiMA0GCSqGSIb3DQEBAQUAA4ICDwAwggIKAoICAQDVF7crtMtqItXREqmvkwmdHiZvH6THUxTMa0hbCRfKZxPcpPTXHHfurOvT/X9zChFodHteIZVp2OeclmVIg5iAW8l4Yf7zyFHYLhfgI0rvYZC4c5a2Gqr2dhqIMU/Au2AoJiJyetQjzd5mHLKzPBWdkAL5Fgc6ibYCCIAkXQTKIeP1+S3LH818Ik7hYZ+s997McrN42QJigTDjfZC0kbWo4GpDn9dr7XZe/u+xEDWNhxRc/t4XCjFMhchZFNdRYS9KBnFFzdjE8qIT5AbzMtucHjztkfoHm2jU84XLMeLwk4Jvv1R3NSFO0VGknvsX/SalTUgztQhZZd31eU+q9vYRpLKlr6/yi0YT3fKvOESq7ulxBdBI6mtCwch5ms/+MdVNMF47apW/TfapVEbV/M5XHmfFv/AxqfVIqbNYCU4bWGSbb50D8zqndK+fSrKbg+Cwjb4qQ5RpbrC6OetdRDPqADUWv6Pp4W+vn72HgUJ8gu1NfOURZuaBNO2jgmfUa7k4menguVdCVy1baosPairPMcMx1rdVts2CcWNfYrF7fb4d5Latt02UOmxVDegt0i2MjbilugmRCBmT/G2r3dh/lsq9r3/aG9EX3qaqq7QsoR9HTg2T1rkpmLVtmN5Yi2k45JF9XNbUivoU42ctxDk/QCYYgN4QJdTMwBDXy5iZSwIDAQABo1AwTjAMBgNVHRMEBTADAQH/MB0GA1UdDgQWBBROPt7+24nVQc9it/ukxeMQPAzR0DAfBgNVHSMEGDAWgBROPt7+24nVQc9it/ukxeMQPAzR0DANBgkqhkiG9w0BAQsFAAOCAgEAw7+VuJe+uYqKKKDXZItG9UAOEU6HdKRaBvX8tALgdnQq2G0YOOcNwQRa+S2B+N1HSMYa/x6zk3MA2TxeVuxt8glxTA+KL+cs7ttjbbl7CxviXSAoOssF3gpCZBH6KlKC8ZJsH+KwkTgR7VUBQLGKPudv6fbU0rCgS+i8HckoPCHubny6R/s38hcza/XICpbhamfZGkYiv4b77x8KdSLmk/DCoal8RGT39I5Z0QnXkE1kO7Yc7oVWJPPuXKd7E4pzP8WhVqjamMkFJQ/RKrJXJr0UmTuya8I71cbMbTepaKD1onKOhWIYcCjAV6DuZG43oAFbHXmqgJ7wdOZXlWWUiZQo+9Oep1iKtHe6OCnRmJ+21waGgWDYwZddsTwC0LFS6BmsvxBvsNVA4A07I50s2lm/QaFnrvfYX7GNQnauoQiK950cB5WrCoDzs0IJLZSzQpWXfupDoQau+kXW1Yk5FQnxkV1ABTgwNpsnbDjLIke9eq7EYcrlYfhOxaTwfjejEOibeWAT6JZF4zUw0i4RmAoOmEFTr/lsu8qllQKNeb595JkVddZCT/YYlTAqIt1WA3ic9+88abMbvfKSL5fLvI8iz/zyqSo368WO4JQI7iPDFunvPu3g3tWXzNVnfAA8KGPWXLKirNn6tVw7JWMJrfO94igc2ALL1UTIu5C4NtQ="
